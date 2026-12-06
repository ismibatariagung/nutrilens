package com.nutrilens.app.ondevice

import android.content.Context
import android.graphics.Bitmap
import com.nutrilens.app.data.model.GglSummary
import com.nutrilens.app.data.model.NutrientDetailDto
import com.nutrilens.app.data.model.NutrientsDetail
import com.nutrilens.app.data.model.PackagedScanResponse

/**
 * OnDevicePackagedScanner.kt - orkestrator jalur on-device untuk makanan
 * KEMASAN, setara packaged-scan.php di server tapi TANPA panggilan
 * jaringan sama sekali untuk bagian ekstraksinya: gabungkan OcrEngine
 * (ML Kit, baca teks) + NutrientParser + ServingSize jadi satu hasil
 * dengan BENTUK RESPONS YANG SAMA PERSIS seperti dari server
 * (PackagedScanResponse) - supaya kode tampilan di ScanResultActivity
 * TIDAK perlu tahu/peduli sumbernya on-device atau server. Pola ini
 * identik dengan OnDeviceNonPackagedScanner untuk makanan non-kemasan.
 *
 * PERUBAHAN PENTING: TableDetectModel (model TFLite deteksi lokasi tabel)
 * SUDAH TIDAK DIPAKAI LAGI - digantikan alur manual (TableBoxOverlayView +
 * TableBoxConfirmActivity) di mana USER sendiri yang menggeser/resize
 * kotak ke posisi tabel gizi sebelum scan, lalu foto DI-CROP OTOMATIS
 * sesuai kotak itu SEBELUM sampai ke sini. Jadi `photo` yang diterima
 * fungsi scan() di bawah ini SUDAH BERUPA HASIL CROP tabel gizi -
 * langsung diproses OcrEngine, TIDAK ADA lagi tahap deteksi/crop di sini.
 *
 * CATATAN: grade Nutri-Level (A/B/C/D) TETAP dihitung lewat panggilan
 * jaringan ke api/nutri-level.php (lib/nutrilevel.php) - SAMA seperti
 * jalur non-kemasan on-device (lihat ScanResultActivity.fetchNutriLevelAndShow,
 * TIDAK disentuh sama sekali). Ini bukan oversight: perhitungan itu murni
 * & ringan (bukan model AI, cuma perbandingan angka ke threshold Kepmenkes),
 * jadi sengaja dipusatkan di satu tempat (server) sebagai single source of
 * truth kepatuhan Kepmenkes 301/2026, bukan diduplikasi ke Kotlin. Kalau
 * nanti benar-benar butuh 100% offline (termasuk saat tidak ada koneksi
 * internet sama sekali), lib/nutrilevel.php tinggal di-port juga - beri
 * tahu saya kalau itu diperlukan.
 */
object OnDevicePackagedScanner {

    /**
     * scan() - jalankan pipeline on-device: OCR (ML Kit) + parsing nutrisi.
     * `photo` HARUS SUDAH berupa hasil crop tabel gizi (lihat catatan di
     * atas) - fungsi ini TIDAK melakukan deteksi/crop apa pun lagi.
     * Fungsi BLOCKING (ML Kit OCR) - panggil dari coroutine dengan
     * Dispatchers.Default/IO, JANGAN di main thread.
     */
    fun scan(context: Context, photo: Bitmap): PackagedScanResponse {
        val lines = OcrEngine.extractLines(photo)
        if (OnDeviceConfig.DEBUG_LOG_PACKAGED_OCR) {
            android.util.Log.d("NutriLensOCR", "Baris hasil OCR (${lines.size} baris):")
            lines.forEachIndexed { i, l -> android.util.Log.d("NutriLensOCR", "  [$i] \"$l\"") }
        }
        if (lines.isEmpty()) return emptyResult("ocr_empty")

        val parsed = NutrientParser.parseNutritionLabel(lines)
        if (parsed.sugar == null && parsed.salt == null && parsed.fatSaturated == null && parsed.fatTotal == null) {
            return emptyResult("ocr_empty")
        }

        val nutrients = NutrientsDetail(
            sugar = toDto(parsed.sugar),
            salt = toDto(parsed.salt),
            fat_saturated = toDto(parsed.fatSaturated),
            fat_total = toDto(parsed.fatTotal)
        )
        val gglPerServing = buildGglSummary(nutrients)

        val servingResult = ServingSize.extractServingSize(lines)
        val servingAmount = servingResult.value
        val servingUnit = servingResult.unit

        val gglPer100ml = if (servingAmount != null) {
            GglSummary(
                Gula = gglPerServing.Gula?.let { ServingSize.normalizeToPer100(it, servingAmount) },
                Garam = gglPerServing.Garam?.let { ServingSize.normalizeToPer100(it, servingAmount) },
                LemakJenuh = gglPerServing.LemakJenuh?.let { ServingSize.normalizeToPer100(it, servingAmount) },
                LemakTotal = gglPerServing.LemakTotal?.let { ServingSize.normalizeToPer100(it, servingAmount) }
            )
        } else {
            gglPerServing
        }

        val servingsPerPackage = ServingSize.extractServingsPerPackage(lines)
        val consumptionMultiplier = servingsPerPackage ?: 1.0
        val gglConsumptionEstimate = GglSummary(
            Gula = gglPerServing.Gula?.let { round3(it * consumptionMultiplier) },
            Garam = gglPerServing.Garam?.let { round3(it * consumptionMultiplier) },
            LemakJenuh = gglPerServing.LemakJenuh?.let { round3(it * consumptionMultiplier) },
            LemakTotal = gglPerServing.LemakTotal?.let { round3(it * consumptionMultiplier) }
        )

        return PackagedScanResponse(
            status = "ok",
            detection = null, // TableDetectModel sudah tidak dipakai - lihat catatan di kepala file
            nutrients = nutrients,
            ggl_summary = gglPerServing,
            ggl_summary_per_100ml = gglPer100ml,
            serving_size = servingAmount,
            serving_unit = servingUnit,
            is_normalized_100ml = servingAmount != null,
            servings_per_package = servingsPerPackage,
            ggl_consumption_estimate = gglConsumptionEstimate,
            ocr_lines = lines,
            visualization_base64 = null,
            preprocessed_crop_base64 = null
        )
    }

    private fun toDto(nv: NutrientParser.NutrientValue?): NutrientDetailDto? {
        if (nv == null) return null
        return NutrientDetailDto(
            value_g = round3(nv.value),
            matched_keyword = nv.matchedKeyword,
            raw_text = nv.rawText,
            original_value = nv.originalValue,
            original_unit = nv.originalUnit,
            converted_from_sodium = nv.isConvertedFromSodium,
            is_saturated_fat = nv.isSaturatedFat,
            is_estimated = nv.isEstimated
        )
    }

    // LemakJenuh -> basis Nutri-Level A-D. LemakTotal -> basis pengurangan
    // batas harian 67g. JANGAN dipertukarkan (lihat catatan sama di
    // NutrientParser.kt & packaged-scan.php).
    private fun buildGglSummary(n: NutrientsDetail): GglSummary = GglSummary(
        Gula = n.sugar?.value_g,
        Garam = n.salt?.value_g,
        LemakJenuh = n.fat_saturated?.value_g,
        LemakTotal = n.fat_total?.value_g
    )

    private fun round3(value: Double): Double = Math.round(value * 1000.0) / 1000.0

    private fun emptyGglSummary() = GglSummary(null, null, null, null)

    private fun emptyResult(status: String): PackagedScanResponse = PackagedScanResponse(
        status = status,
        detection = null,
        nutrients = NutrientsDetail(null, null, null, null),
        ggl_summary = emptyGglSummary(),
        ggl_summary_per_100ml = emptyGglSummary(),
        serving_size = null,
        serving_unit = null,
        is_normalized_100ml = false,
        servings_per_package = null,
        ggl_consumption_estimate = emptyGglSummary(),
        ocr_lines = emptyList(),
        visualization_base64 = null,
        preprocessed_crop_base64 = null
    )

}
