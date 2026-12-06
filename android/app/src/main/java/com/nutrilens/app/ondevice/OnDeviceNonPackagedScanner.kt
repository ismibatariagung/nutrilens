package com.nutrilens.app.ondevice

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import com.nutrilens.app.data.model.NonPackagedScanResponse
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * OnDeviceNonPackagedScanner.kt - orkestrator jalur on-device, setara
 * nonpackaged-scan.php di server: gabungkan model TFLite (deteksi+mask) +
 * PlateGeometry + NutritionCalc + FoodVisualization jadi satu hasil dengan
 * BENTUK RESPONS YANG SAMA PERSIS seperti dari server (NonPackagedScanResponse) -
 * supaya kode tampilan di ScanResultActivity tidak perlu tahu/peduli
 * sumbernya on-device atau server.
 */
object OnDeviceNonPackagedScanner {

    // Model di-load SEKALI saja & dipakai ulang (bukan setiap scan) - load
    // dari file 11MB itu berat kalau dilakukan berulang.
    @Volatile private var modelInstance: NonPackagedSegModel? = null

    private fun getModel(context: Context): NonPackagedSegModel {
        return modelInstance ?: synchronized(this) {
            modelInstance ?: NonPackagedSegModel(context.applicationContext).also { modelInstance = it }
        }
    }

    data class ScanResult(
        val response: NonPackagedScanResponse,
        val visualizationBitmap: Bitmap?, // dipakai buat ditampilkan di layar & disimpan ke Food Diary
        // Sinyal buat ScanResultActivity: hasil on-device ini KEMUNGKINAN
        // kurang lengkap (piring belum sepenuhnya ke-cover ATAU ada
        // kandidat "nyaris lolos") - layak diverifikasi ulang ke Gemini
        // untuk foto ini. TIDAK otomatis memanggil Gemini di sini (scanner
        // ini sengaja tetap murni offline/tanpa network) - keputusan &
        // pemanggilan aktualnya ada di ScanResultActivity.
        val needsCloudFallback: Boolean,
        val fallbackReason: String?
    )

    // Rasio luas ke-cover minimum yang dianggap "wajar". Awalnya 0.45,
    // TAPI kasus nyata (foto nasi+ayam+selada+timun, SEMUA terdeteksi
    // benar) cuma dapat cakupan 42% - karena ada item di piring yang
    // BUKAN kelas terlatih (tomat, sambal) sehingga TIDAK AKAN PERNAH
    // ke-cover walau model sempurna, plus piring biasa juga selalu
    // nyisain area kosong (bukan padat 100% makanan). Diturunkan ke 0.30
    // supaya tidak false-trigger di kasus normal seperti itu.
    private const val MIN_PLATE_COVERAGE_RATIO = 0.30

    /**
     * scan() - jalankan pipeline lengkap on-device. `photo` HARUS SUDAH
     * berupa hasil crop sesuai wadah (lihat ScanCameraActivity/
     * PlateConfirmActivity) - fungsi ini TIDAK butuh rasio posisi/ukuran
     * apa pun lagi, cukup `containerShape` untuk tahu cara hitung luasnya
     * (lihat PlateGeometry.fromCroppedPhoto()). Ini fungsi BLOCKING
     * (inferensi TFLite + drawing) - panggil dari coroutine dengan
     * Dispatchers.Default/IO, JANGAN di main thread.
     */
    fun scan(
        context: Context,
        photo: Bitmap,
        containerShape: com.nutrilens.app.ui.scan.ContainerShape
    ): ScanResult {
        val model = getModel(context)

        val plateInfoRaw = PlateGeometry.fromCroppedPhoto(containerShape, photo.width, photo.height)
        val (plateInfo, plateAreaRealCm2, diameterForDisplay) = when (containerShape) {
            com.nutrilens.app.ui.scan.ContainerShape.ROUND -> {
                val d = OnDeviceConfig.PLATE_DIAMETER_CM
                val areaCm2 = kotlin.math.PI * (d / 2.0) * (d / 2.0)
                Triple(plateInfoRaw.copy(diameter_cm_assumed = d), areaCm2, d)
            }
            com.nutrilens.app.ui.scan.ContainerShape.RECTANGULAR -> {
                val areaCm2 = OnDeviceConfig.CONTAINER_RECT_WIDTH_CM * OnDeviceConfig.CONTAINER_RECT_HEIGHT_CM
                Triple(plateInfoRaw, areaCm2, 0.0)
            }
        }

        val detectResult = model.detect(photo, includeMaskBitmap = true)
        val detections = detectResult.detections

        val rawItems = detections.map {
            NutritionCalc.RawFoodItem(className = it.className, confidence = it.confidence.toDouble(), areaPx = it.areaPx)
        }
        val ggl = NutritionCalc.computeGgl(rawItems, plateInfo.area_px, plateAreaRealCm2, diameterForDisplay)

        val visualizationBitmap = if (detections.isNotEmpty()) FoodVisualization.draw(photo, detections) else null

        val response = NonPackagedScanResponse(
            detections_count = detections.size,
            ggl = ggl,
            plate = plateInfo,
            visualization_base64 = null // diisi terpisah lewat bitmapToBase64() supaya scan() tetap murni/cepat diuji
        )

        // Keputusan hybrid fallback - OR (bukan AND), karena ada 2 jenis
        // "item kelewatan" yang beda sifatnya, masing-masing cuma bisa
        // ditangkap oleh SATU sinyal:
        // 1. Borderline (skor 0.15-0.3, model "agak lihat" tapi ragu) ->
        //    borderlineNewClassNames. Sudah disaring dari duplikat kelas
        //    yang sudah terdeteksi (lihat komentar borderlineNewClassNames
        //    di bawah) - inilah yang kemarin bikin fallback ke-trigger
        //    salah untuk kasus timun/selada duplikat.
        // 2. Invisible total (skor <0.1, model SAMA SEKALI tidak "melihat")
        //    -> TIDAK ADA sinyal borderline sama sekali (di bawah
        //    DEBUG_LOG_MIN_SCORE bahkan), satu-satunya jejak yang tersisa
        //    HANYA cakupan piring yang rendah. Kalau dipaksa AND dengan
        //    borderline (versi kemarin), kasus ini TIDAK PERNAH ke-trigger
        //    sama sekali - padahal ini justru kasus paling penting untuk
        //    ditangkap Gemini (item benar-benar tidak dikenali model).
        //
        // Trade-off yang disadari: OR lebih rawan false-trigger (extra
        // panggilan Gemini di kasus piring yang sebenarnya sudah lengkap,
        // mis. ada tomat/sambal yang bukan kelas terlatih - kasus kemarin).
        // Tapi antara "boros panggil Gemini" vs "user dapat data nutrisi
        // yang diam-diam kurang lengkap tanpa tahu", risiko kedua jauh
        // lebih parah - jadi condong ke sisi lebih sering trigger.
        val acceptedClassNames = detections.map { it.className }.toSet()
        val borderlineNewClassNames = detectResult.borderlineClassNames - acceptedClassNames
        val coverageRatio = if (plateInfo.area_px > 0) detectResult.totalDetectedAreaPx / plateInfo.area_px else 1.0
        val coverageTooLow = coverageRatio < MIN_PLATE_COVERAGE_RATIO
        val hasNewClassBorderline = borderlineNewClassNames.isNotEmpty()
        val needsCloudFallback = coverageTooLow || hasNewClassBorderline
        val fallbackReason = when {
            coverageTooLow && hasNewClassBorderline ->
                "cakupan piring rendah (${(coverageRatio * 100).roundToInt()}%) + kandidat jenis baru: $borderlineNewClassNames"
            coverageTooLow -> "cakupan piring rendah (${(coverageRatio * 100).roundToInt()}%) - kemungkinan ada item yang sama sekali tidak dikenali model"
            hasNewClassBorderline -> "ada kandidat jenis baru yang nyaris lolos: $borderlineNewClassNames"
            else -> null
        }

        // DEBUG - SELALU dicetak (bukan cuma pas trigger) supaya kalau ada
        // kasus false-trigger/tidak-trigger yang meleset lagi, datanya
        // sudah lengkap tanpa perlu nebak-nebak seperti kemarin.
        if (NonPackagedSegModel.DEBUG_LOG_DETECTIONS) {
            android.util.Log.d(
                "NutriLensDetect",
                "Cek fallback: cakupan=${(coverageRatio * 100).roundToInt()}% (batas ${(MIN_PLATE_COVERAGE_RATIO * 100).roundToInt()}%), " +
                    "kelas diterima=$acceptedClassNames, borderline mentah=${detectResult.borderlineClassNames}, " +
                    "borderline jenis baru=$borderlineNewClassNames -> fallback=$needsCloudFallback"
            )
        }

        return ScanResult(response, visualizationBitmap, needsCloudFallback, fallbackReason)
    }

    fun bitmapToBase64(bitmap: Bitmap, quality: Int = 88): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    /** release() - panggil kalau perlu bebaskan memori model (mis. app di-background lama). Model akan otomatis di-load ulang saat scan() berikutnya. */
    fun release() {
        synchronized(this) {
            modelInstance?.close()
            modelInstance = null
        }
    }
}
