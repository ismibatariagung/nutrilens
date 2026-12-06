package com.nutrilens.app.ondevice

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs
import kotlin.math.atan2

/**
 * OcrEngine.kt - baca teks dari bitmap crop tabel gizi pakai ML Kit Text
 * Recognition (bawaan Google Play Services, TIDAK perlu file model
 * terpisah/manual convert - beda dari TableDetectModel yang butuh
 * best_tabelgizi.tflite). Menggantikan tahap ocr_extract.py (PaddleOCR) di
 * pipeline Python lama.
 *
 * PaddleOCR SENGAJA TIDAK di-on-device-kan langsung - itu jalan di atas
 * PaddleLite (framework mobile Baidu, beda total dari TensorFlow Lite yang
 * sudah dipakai project ini), dukungan Androidnya jauh lebih ribet & kurang
 * terdokumentasi dibanding TFLite/ML Kit. ML Kit "bundled" (dipilih di
 * build.gradle.kts, lihat catatan di sana) sudah cukup baca teks Latin
 * (termasuk Bahasa Indonesia, angka, satuan mg/g) di label kemasan tanpa
 * perlu internet - tidak perlu recognizer bahasa spesifik.
 *
 * PENTING - DESKEW (LURUSKAN) FOTO MIRING SEBELUM REKONSTRUKSI BARIS:
 * dikonfirmasi langsung dari Logcat kasus nyata (foto Maestro yang agak
 * miring) - nilai "7 g" milik baris "Gula" malah ke-cluster jadi milik
 * baris "Garam (Natrium)" di bawahnya, gara-gara rotasi bikin koordinat Y
 * kata "7 g" (yang posisinya jauh ke kanan dari label "Gula") bergeser
 * turun cukup jauh dibanding label "Gula" sendiri (semakin jauh dari titik
 * rotasi/tengah foto, semakin besar pergeseran Y akibat rotasi kecil
 * sekalipun) - masuk ke rentang toleransi baris tetangga, bukan baris
 * "Gula" yang sebenarnya.
 *
 * Solusi: jalankan ML Kit 2 tahap.
 *   1) Pass PERTAMA di bitmap crop asli - HANYA untuk ESTIMASI sudut
 *      kemiringan dari cornerPoints tiap baris yang dikenali (median antar
 *      baris, tahan outlier).
 *   2) Kalau sudutnya cukup besar (>1 derajat), ROTASI bitmap sebesar
 *      -sudut itu (Matrix.postRotate) supaya semua baris tabel jadi rata
 *      horizontal, lalu jalankan ML Kit LAGI (pass KEDUA) di atas bitmap
 *      yang sudah lurus - hasil pass kedua inilah yang dipakai untuk
 *      rekonstruksi baris (clustering Y + urutan X) seperti biasa.
 * Kalau sudutnya kecil (<=1 derajat, foto sudah cukup lurus), pass kedua
 * DILEWATI (hemat waktu inferensi - tidak semua foto perlu diluruskan).
 *
 * PENTING - REKONSTRUKSI BARIS TABEL DARI BOUNDING BOX: tabel gizi adalah
 * tabel 2-3 KOLOM (nama nutrisi | nilai | %AKG). ML Kit MENGELOMPOKKAN teks
 * per KOLOM sebagai block/paragraph TERPISAH (karena ada jarak horizontal
 * lebar antar kolom), lalu mengeluarkan hasil BLOCK DEMI BLOCK - artinya
 * kalau block.lines diambil apa adanya, SEMUA baris kolom kiri (nama
 * nutrisi) keluar dulu, BARU SEMUA baris kolom kanan (angka) menyusul -
 * BUKAN per-baris tabel aslinya. Solusi: kumpulkan SEMUA elemen kata dari
 * SEMUA block (lepas dari pengelompokan block ML Kit), lalu rekonstruksi
 * baris tabel MANUAL dari koordinat bounding box tiap kata (cluster kata
 * dengan Y center berdekatan jadi satu "baris", urutkan tiap cluster dari
 * kiri ke kanan). Ini persis fungsi "preprocess.py" (pairing bbox) di
 * pipeline Python lama yang pakai PaddleOCR.
 *
 * extractLines() BLOCKING (Tasks.await() dari Play Services) - WAJIB
 * dipanggil dari coroutine dengan Dispatchers.Default/IO, JANGAN di main
 * thread. Pola ini konsisten dengan NonPackagedSegModel.detect() yang
 * juga blocking.
 */
object OcrEngine {

    private const val SKEW_CORRECTION_THRESHOLD_DEGREES = 1.0
    // Kata yang posisi X-nya melewati batas ini (persentase lebar crop)
    // DIBUANG sebelum direkonstruksi jadi baris. Kolom %AKG (paling kanan
    // tabel) & kemungkinan "bocoran" teks dari kolom/objek lain di sisi
    // kanan foto (mis. kolom resep/bahan di sebelah tabel gizi - kasus
    // nyata dari Logcat: "8---8--888g8, 50 50" ikut ke-crop & ke-cluster)
    // SELALU ada di area ini. AMAN dibuang karena NutrientParser TIDAK
    // PERNAH butuh angka %AKG sama sekali (cuma cari angka+satuan mg/g).
    private const val MAX_X_RATIO = 0.90
    // Baris hasil rekonstruksi yang keliru gabung banyak baris fisik
    // sekaligus (kata-nya kebanyakan) atau mengandung pola karakter
    // berulang aneh (indikasi noise OCR, mis. "8---8--888g8") dibuang -
    // lebih baik NutrientParser tidak menemukan apa-apa di baris itu
    // (lanjut cari di baris lain) daripada salah tangkap dari baris kacau.
    private const val MAX_WORDS_PER_ROW = 12
    private val GARBLED_REPEAT_REGEX = Regex("""(.)\1{3,}""")

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private data class WordBox(val text: String, val box: Rect)

    /**
     * extractLines() - baca semua teks dari bitmap crop tabel gizi (dengan
     * deskew otomatis kalau perlu - lihat catatan di atas), kembalikan per
     * BARIS TABEL (hasil rekonstruksi dari bounding box, BUKAN block/line
     * mentah ML Kit) supaya bentuknya identik dengan `lines` yang
     * dikonsumsi NutrientParser/ServingSize (sama seperti baris teks dari
     * Gemini di jalur server).
     */
    fun extractLines(croppedBitmap: Bitmap): List<String> {
        val firstPassText = runOcr(croppedBitmap)
        val skewAngle = estimateSkewAngleDegrees(firstPassText)

        val visionText = if (skewAngle != null && abs(skewAngle) > SKEW_CORRECTION_THRESHOLD_DEGREES) {
            val straightened = rotateBitmap(croppedBitmap, -skewAngle)
            runOcr(straightened)
        } else {
            firstPassText
        }

        return reconstructRows(visionText, croppedBitmap.width)
    }

    private fun runOcr(bitmap: Bitmap): Text {
        val image = InputImage.fromBitmap(bitmap, 0)
        return Tasks.await(recognizer.process(image))
    }

    /**
     * estimateSkewAngleDegrees() - estimasi sudut kemiringan dari
     * cornerPoints tiap baris yang dikenali ML Kit (sudut vektor
     * top-left -> top-right tiap baris), diambil MEDIAN antar semua baris
     * (bukan rata-rata) supaya tahan terhadap satu-dua baris yang salah
     * dikenali sudutnya (outlier).
     *
     * @return null kalau tidak ada baris dengan cornerPoints yang valid
     *   sama sekali (mis. tidak ada teks terbaca di pass pertama).
     */
    private fun estimateSkewAngleDegrees(visionText: Text): Double? {
        val angles = mutableListOf<Double>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val corners = line.cornerPoints ?: continue
                if (corners.size < 2) continue
                val topLeft = corners[0]
                val topRight = corners[1]
                val dx = (topRight.x - topLeft.x).toDouble()
                val dy = (topRight.y - topLeft.y).toDouble()
                if (dx == 0.0 && dy == 0.0) continue
                angles.add(Math.toDegrees(atan2(dy, dx)))
            }
        }
        if (angles.isEmpty()) return null
        angles.sort()
        return angles[angles.size / 2]
    }

    /** rotateBitmap() - putar bitmap di sekitar titik tengahnya sebesar `degrees`. */
    private fun rotateBitmap(bitmap: Bitmap, degrees: Double): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun reconstructRows(visionText: Text, cropWidth: Int): List<String> {
        // Ambil di level ELEMENT (kata), bukan Line - supaya kata dari
        // kolom kiri & kanan yang kebetulan berada di block ML Kit yang
        // sama pun tetap bisa disortir ulang manual berdasar posisi asli.
        val maxX = cropWidth * MAX_X_RATIO
        val words = mutableListOf<WordBox>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                for (element in line.elements) {
                    val box = element.boundingBox ?: continue
                    if (box.left > maxX) continue // lihat catatan MAX_X_RATIO
                    val text = element.text.trim()
                    if (text.isNotEmpty()) words.add(WordBox(text, box))
                }
            }
        }
        if (words.isEmpty()) return emptyList()

        // Urutkan dulu top-to-bottom (Y) supaya clustering baris di bawah
        // berjalan sesuai urutan tabel aslinya, dari atas ke bawah.
        words.sortBy { it.box.top }

        // Cluster kata jadi baris tabel: kata masuk baris yang SEDANG
        // dibangun kalau pusat vertikalnya (Y center) cukup dekat dengan
        // rata-rata Y center baris itu (toleransi = 60% tinggi rata-rata
        // kata di baris itu). Setelah deskew di atas, ini jauh lebih akurat
        // karena semua kata di baris yang sama secara fisik SEHARUSNYA
        // benar-benar rata Y-nya sekarang.
        val rows = mutableListOf<MutableList<WordBox>>()
        for (word in words) {
            val wordCenterY = word.box.centerY()
            val targetRow = rows.lastOrNull { row ->
                val rowCenterY = row.map { it.box.centerY() }.average()
                val avgHeight = row.map { it.box.height() }.average()
                abs(wordCenterY - rowCenterY) <= avgHeight * 0.6
            }
            if (targetRow != null) targetRow.add(word) else rows.add(mutableListOf(word))
        }

        // Tiap cluster baris: urutkan kata dari kiri ke kanan (X), gabung
        // jadi satu string - hasil akhirnya baris "Gula 7 g 2 %" dst,
        // persis baris tabel aslinya, siap dikonsumsi NutrientParser.
        // Baris yang KETERLALUAN panjang (kebanyakan kata tergabung) atau
        // mengandung pola noise (karakter berulang) DIBUANG - lihat catatan
        // MAX_WORDS_PER_ROW/GARBLED_REPEAT_REGEX di atas.
        return rows.mapNotNull { row ->
            if (row.size > MAX_WORDS_PER_ROW) return@mapNotNull null
            val joined = row.sortedBy { it.box.left }.joinToString(" ") { it.text }
            if (GARBLED_REPEAT_REGEX.containsMatchIn(joined)) null else joined
        }
    }
}


