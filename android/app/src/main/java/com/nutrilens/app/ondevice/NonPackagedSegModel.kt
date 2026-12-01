package com.nutrilens.app.ondevice

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import org.tensorflow.lite.Interpreter
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class NonPackagedSegModel(context: Context) {

    companion object {
        const val MODEL_FILE = "nonpackaged_seg.tflite"
        const val INPUT_SIZE = 640
        const val PROTO_SIZE = 160       // resolusi mask prototype
        const val PROTO_CHANNELS = 32
        const val MAX_DETECTIONS = 300

        const val CONFIDENCE_THRESHOLD = 0.3f

        val CONFIDENCE_THRESHOLD_PER_CLASS: Map<String, Float> = mapOf(

        )
        const val BORDERLINE_MIN_SCORE = 0.15f
        const val MASK_THRESHOLD = 0.5f
        const val DEBUG_LOG_DETECTIONS = true
        const val DEBUG_LOG_MIN_SCORE = 0.1f
    }

    data class Detection(
        val classId: Int,
        val className: String,
        val confidence: Float,
        val areaPx: Double,
        val bboxOriginal: Rect,
        val maskBitmapOriginal: android.graphics.Bitmap?
    )

    data class DetectResult(
        val detections: List<Detection>,
        val totalDetectedAreaPx: Double,
        val borderlineClassNames: Set<String>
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

    private fun sigmoid(x: Float): Float = (1.0 / (1.0 + exp(-x.toDouble()))).toFloat()

    fun detect(originalBitmap: Bitmap, includeMaskBitmap: Boolean = true): DetectResult {
        val (letterboxed, info) = letterboxResize(originalBitmap)
        val inputArray = bitmapToInputArray(letterboxed)

        val output0 = Array(1) { Array(MAX_DETECTIONS) { FloatArray(38) } }
        val output1 = Array(1) { Array(PROTO_CHANNELS) { Array(PROTO_SIZE) { FloatArray(PROTO_SIZE) } } }

        val outputs = mapOf<Int, Any>(0 to output0, 1 to output1)
        interpreter.runForMultipleInputsOutputs(arrayOf<Any>(inputArray), outputs)

        val detections = mutableListOf<Detection>()
        val debugAllCandidates = mutableListOf<String>()
        val borderlineClassNames = mutableSetOf<String>()

        for (i in 0 until MAX_DETECTIONS) {
            val row = output0[0][i]
            val score = row[4]
            val classId = row[5].roundToInt()
            val className = TkpiData.classNameFor(classId)
            val effectiveThreshold = className?.let { CONFIDENCE_THRESHOLD_PER_CLASS[it] } ?: CONFIDENCE_THRESHOLD

            if (DEBUG_LOG_DETECTIONS && score >= DEBUG_LOG_MIN_SCORE) {
                val nameForLog = className ?: "?(id=$classId, DI LUAR RENTANG KELAS)"
                val lolos = if (score >= effectiveThreshold) "LOLOS" else "ditolak (di bawah threshold ${effectiveThreshold})"
                debugAllCandidates.add("  slot[$i] $nameForLog score=$score -> $lolos")
            }

            if (className != null && score >= BORDERLINE_MIN_SCORE && score < effectiveThreshold) {
                borderlineClassNames.add(className)
            }

            if (score < effectiveThreshold) continue
            if (className == null) continue // index di luar 0-11 - lewati, jangan crash

            val x1_640 = row[0]; val y1_640 = row[1]; val x2_640 = row[2]; val y2_640 = row[3]

            var mx1 = (x1_640 / 4f).roundToInt().coerceIn(0, PROTO_SIZE - 1)
            var my1 = (y1_640 / 4f).roundToInt().coerceIn(0, PROTO_SIZE - 1)
            var mx2 = (x2_640 / 4f).roundToInt().coerceIn(0, PROTO_SIZE - 1)
            var my2 = (y2_640 / 4f).roundToInt().coerceIn(0, PROTO_SIZE - 1)
            if (mx2 <= mx1) mx2 = min(mx1 + 1, PROTO_SIZE - 1)
            if (my2 <= my1) my2 = min(my1 + 1, PROTO_SIZE - 1)

            val maskCoeffs = row.copyOfRange(6, 38)

            var maskPixelCount = 0
            val maskW = mx2 - mx1 + 1
            val maskH = my2 - my1 + 1
            val binaryMask = Array(maskH) { BooleanArray(maskW) }

            for (my in my1..my2) {
                for (mx in mx1..mx2) {
                    var sum = 0f
                    for (c in 0 until PROTO_CHANNELS) {
                        sum += maskCoeffs[c] * output1[0][c][my][mx]
                    }
                    val activated = sigmoid(sum) > MASK_THRESHOLD
                    if (activated) {
                        maskPixelCount++
                        binaryMask[my - my1][mx - mx1] = true
                    }
                }
            }
            val areaPxOriginal = maskPixelCount.toDouble() * (4.0 / info.scale) * (4.0 / info.scale)

            val origX1 = ((x1_640 - info.padX) / info.scale).roundToInt().coerceIn(0, info.origWidth)
            val origY1 = ((y1_640 - info.padY) / info.scale).roundToInt().coerceIn(0, info.origHeight)
            val origX2 = ((x2_640 - info.padX) / info.scale).roundToInt().coerceIn(0, info.origWidth)
            val origY2 = ((y2_640 - info.padY) / info.scale).roundToInt().coerceIn(0, info.origHeight)
            val bboxOriginal = Rect(origX1, origY1, max(origX2, origX1 + 1), max(origY2, origY1 + 1))

            var maskBitmap: Bitmap? = null
            if (includeMaskBitmap && maskPixelCount > 0) {
                maskBitmap = Bitmap.createBitmap(maskW, maskH, Bitmap.Config.ARGB_8888)
                val pixels = IntArray(maskW * maskH)
                for (yy in 0 until maskH) {
                    for (xx in 0 until maskW) {
                        pixels[yy * maskW + xx] = if (binaryMask[yy][xx]) -1 else 0
                    }
                }
                maskBitmap.setPixels(pixels, 0, maskW, 0, 0, maskW, maskH)
            }

            detections.add(
                Detection(
                    classId = classId,
                    className = className,
                    confidence = score,
                    areaPx = areaPxOriginal,
                    bboxOriginal = bboxOriginal,
                    maskBitmapOriginal = maskBitmap
                )
            )
        }

        if (DEBUG_LOG_DETECTIONS) {
            android.util.Log.d("NutriLensDetect", "Kandidat deteksi dgn score >= $DEBUG_LOG_MIN_SCORE (dari $MAX_DETECTIONS slot):")
            if (debugAllCandidates.isEmpty()) {
                android.util.Log.d("NutriLensDetect", "  (tidak ada sama sekali - semua slot di bawah $DEBUG_LOG_MIN_SCORE)")
            } else {
                debugAllCandidates.forEach { android.util.Log.d("NutriLensDetect", it) }
            }
        }

        val totalDetectedAreaPx = detections.sumOf { it.areaPx }
        return DetectResult(
            detections = detections,
            totalDetectedAreaPx = totalDetectedAreaPx,
            borderlineClassNames = borderlineClassNames
        )
    }

    fun close() {
        interpreter.close()
    }
}
