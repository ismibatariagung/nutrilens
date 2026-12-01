package com.nutrilens.app.ondevice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import org.tensorflow.lite.Interpreter
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * TableDetectModel.kt - inferensi model deteksi tabel "Informasi Nilai
 * Gizi" (best.pt -> TFLite) di HP langsung, gantikan tahap YOLO deteksi
 * tabel yang dulu ada di detect_table.py (pipeline Python lama). Ini model
 * DETEKSI BIASA (1 kelas, bounding box saja) - BUKAN segmentasi seperti
 * NonPackagedSegModel, jadi tidak ada proses decode mask sama sekali.
 *
 * Arsitektur model (dikonfirmasi lewat inspeksi tensor langsung, versi
 * yolov26n - GANTI dari yolov8m sebelumnya, model jauh lebih ringan ~9MB):
 * - Input : [1,3,640,640] float32, NCHW, ternormalisasi 0-1 (SAMA PERSIS
 *   preprocessing dengan NonPackagedSegModel - letterbox + isi RGB 0-1)
 * - Output: [1,300,6] float32 - NMS SUDAH DIBAKAR ke model (BEDA dari
 *   versi yolov8m sebelumnya yang outputnya [1,5,8400] mentah tanpa NMS -
 *   catatan lama soal "auto-deteksi skala cx,cy,w,h" SUDAH TIDAK RELEVAN,
 *   dibuang). Formatnya SAMA PERSIS dengan output0 di NonPackagedSegModel,
 *   cuma tanpa 32 koefisien mask: per baris (dari 300 slot deteksi) =
 *   [x1, y1, x2, y2, confidence, class_id] - box SUDAH dalam koordinat
 *   PIKSEL ruang letterbox 640x640 langsung (x1,y1 = pojok kiri-atas,
 *   x2,y2 = pojok kanan-bawah), TIDAK perlu konversi cx,cy,w,h lagi.
 *
 * Karena cuma ada 1 kelas & tujuannya cuma "cari SATU tabel gizi paling
 * yakin di foto", cukup ambil 1 slot dengan confidence tertinggi di atas
 * threshold (top-1) dari 300 slot yang ada - tidak perlu proses semuanya.
 */
class TableDetectModel(context: Context) {

    companion object {
        const val MODEL_FILE = "table_detect.tflite"
        const val INPUT_SIZE = 640
        const val MAX_DETECTIONS = 300
        const val CONFIDENCE_THRESHOLD = 0.4f
        // Tambahan padding di sekeliling bbox hasil deteksi (persentase dari
        // lebar/tinggi box) supaya OCR tidak memotong tepi angka yang mepet
        // garis kotak tabel - garis tabel biasanya persis di tepi deteksi.
        const val CROP_PADDING_RATIO = 0.04f
    }

    data class Detection(
        val confidence: Float,
        val bboxOriginal: Rect // koordinat di foto ASLI, sudah + padding, siap langsung di-crop
    )

    private val interpreter: Interpreter

    init {
        val model = loadModelFile(context, MODEL_FILE)
        val options = Interpreter.Options().apply {
            numThreads = 4
        }
        interpreter = Interpreter(model, options)
    }

    private fun loadModelFile(context: Context, fileName: String): MappedByteBuffer {
        val afd = context.assets.openFd(fileName)
        val inputStream = afd.createInputStream()
        val fileChannel = inputStream.channel
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
    }

    private data class LetterboxInfo(val scale: Float, val padX: Int, val padY: Int, val origWidth: Int, val origHeight: Int)

    /** letterboxResize() - SAMA PERSIS dengan NonPackagedSegModel (isi bantalan abu-abu 114,114,114, pertahankan aspect ratio). */
    private fun letterboxResize(bitmap: Bitmap): Pair<Bitmap, LetterboxInfo> {
        val w = bitmap.width
        val h = bitmap.height
        val scale = min(INPUT_SIZE.toFloat() / w, INPUT_SIZE.toFloat() / h)
        val newW = (w * scale).roundToInt()
        val newH = (h * scale).roundToInt()
        val padX = (INPUT_SIZE - newW) / 2
        val padY = (INPUT_SIZE - newH) / 2

        val canvasBitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        canvas.drawColor(Color.rgb(114, 114, 114))
        val resized = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        canvas.drawBitmap(resized, padX.toFloat(), padY.toFloat(), null)

        return canvasBitmap to LetterboxInfo(scale, padX, padY, w, h)
    }

    /** bitmapToInputArray() - SAMA PERSIS dengan NonPackagedSegModel. */
    private fun bitmapToInputArray(bitmap: Bitmap): Array<Array<Array<FloatArray>>> {
        val input = Array(1) { Array(3) { Array(INPUT_SIZE) { FloatArray(INPUT_SIZE) } } }
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        bitmap.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        for (y in 0 until INPUT_SIZE) {
            for (x in 0 until INPUT_SIZE) {
                val px = pixels[y * INPUT_SIZE + x]
                input[0][0][y][x] = ((px shr 16) and 0xFF) / 255f // R
                input[0][1][y][x] = ((px shr 8) and 0xFF) / 255f  // G
                input[0][2][y][x] = (px and 0xFF) / 255f          // B
            }
        }
        return input
    }

    /**
     * detectTable() - jalankan inferensi penuh: preprocessing -> inferensi ->
     * ambil 1 slot confidence tertinggi -> konversi ke koordinat foto ASLI + padding.
     *
     * @return null kalau tidak ada slot yang lolos CONFIDENCE_THRESHOLD
     *   (tabel gizi tidak terdeteksi sama sekali di foto).
     */
    fun detectTable(originalBitmap: Bitmap): Detection? {
        val (letterboxed, info) = letterboxResize(originalBitmap)
        val inputArray = bitmapToInputArray(letterboxed)

        val output = Array(1) { Array(MAX_DETECTIONS) { FloatArray(6) } }
        interpreter.run(inputArray, output)

        // Cari slot dengan confidence tertinggi (top-1) - cukup untuk kasus
        // "cari satu tabel gizi paling yakin", tidak scan semua 300 slot
        // untuk dipakai semua (beda dari NonPackagedSegModel yang memang
        // butuh banyak objek sekaligus).
        var bestIdx = -1
        var bestConf = CONFIDENCE_THRESHOLD
        for (i in 0 until MAX_DETECTIONS) {
            val conf = output[0][i][4]
            if (conf > bestConf) {
                bestConf = conf
                bestIdx = i
            }
        }
        if (bestIdx == -1) return null

        val row = output[0][bestIdx]
        val x1_640 = row[0]
        val y1_640 = row[1]
        val x2_640 = row[2]
        val y2_640 = row[3]

        // ke koordinat foto ASLI (buang letterbox padding, bagi scale)
        val origX1 = ((x1_640 - info.padX) / info.scale).roundToInt().coerceIn(0, info.origWidth)
        val origY1 = ((y1_640 - info.padY) / info.scale).roundToInt().coerceIn(0, info.origHeight)
        val origX2 = ((x2_640 - info.padX) / info.scale).roundToInt().coerceIn(0, info.origWidth)
        val origY2 = ((y2_640 - info.padY) / info.scale).roundToInt().coerceIn(0, info.origHeight)

        val boxW = max(origX2 - origX1, 1)
        val boxH = max(origY2 - origY1, 1)
        val padW = (boxW * CROP_PADDING_RATIO).roundToInt()
        val padH = (boxH * CROP_PADDING_RATIO).roundToInt()

        val finalX1 = (origX1 - padW).coerceIn(0, info.origWidth)
        val finalY1 = (origY1 - padH).coerceIn(0, info.origHeight)
        val finalX2 = (origX2 + padW).coerceIn(0, info.origWidth)
        val finalY2 = (origY2 + padH).coerceIn(0, info.origHeight)

        return Detection(
            confidence = bestConf,
            bboxOriginal = Rect(finalX1, finalY1, max(finalX2, finalX1 + 1), max(finalY2, finalY1 + 1))
        )
    }

    /** cropTable() - potong foto asli ke area bbox hasil deteksi, siap dikirim ke ML Kit OCR. */
    fun cropTable(originalBitmap: Bitmap, detection: Detection): Bitmap {
        val r = detection.bboxOriginal
        return Bitmap.createBitmap(originalBitmap, r.left, r.top, r.width(), r.height())
    }

    fun close() {
        interpreter.close()
    }
}

