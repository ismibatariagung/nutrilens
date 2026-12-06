package com.nutrilens.app.ondevice

import com.nutrilens.app.data.model.FoodItemDto
import com.nutrilens.app.data.model.GglNonPackaged
import kotlin.math.round

/**
 * NutritionCalc.kt - port PERSIS dari nutrition_calc.php (yang sudah diuji
 * & dipakai di server PHP). Rumus "Metode Estimasi GGL Berbasis Segmentasi":
 *
 * 1. Ai          = luas mask makanan (piksel^2) - dari NonPackagedSegModel
 * 2. Ri          = Ai / Aplate
 * 3. Aplate_real = pi * (d/2)^2
 * 4. Ai_real     = Ri * Aplate_real
 * 5. Vi          = Ai_real * Ti
 * 6. Wi          = Vi * Di * Pi
 * 7-9. Sugar/Salt/Fat(total)/Fat(jenuh)_i = Wi * rate_i / 100
 *
 * CATATAN (revisi dual-source BPOM/Kepmenkes): fatRate = lemak TOTAL
 * (Sisa Harian/Food Diary), satFatRate = lemak JENUH (KHUSUS grading
 * Nutri-Level nonkemasan, Kepmenkes 301/2026) - lihat TkpiData.kt.
 */
object NutritionCalc {

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
    private fun round1(v: Double): Double = round(v * 10.0) / 10.0

    data class RawFoodItem(val className: String, val confidence: Double, val areaPx: Double)

    /**
     * computeGgl() - SHAPE-AGNOSTIC: terima `plateAreaRealCm2` yang SUDAH
     * DIHITUNG oleh pemanggil (lihat OnDeviceNonPackagedScanner) - BUKAN
     * lagi asumsi diameter lingkaran (dulu dihitung `PI * (d/2)^2` di sini,
     * jadi cuma bisa lingkaran). Sekarang bisa lingkaran ATAU persegi
     * panjang, fungsi ini tidak perlu tahu bedanya - cuma butuh angka luas
     * (cm^2) final. `plateDiameterCmForDisplay` HANYA untuk field laporan
     * `plate_diameter_cm_assumed` (0.0 kalau bentuknya bukan lingkaran,
     * tidak relevan lagi ditampilkan).
     */
    fun computeGgl(
        items: List<RawFoodItem>,
        plateAreaPx: Double,
        plateAreaRealCm2: Double,
        plateDiameterCmForDisplay: Double = 0.0
    ): GglNonPackaged {

        // Gabung instance dengan className SAMA jadi SATU baris (mis. 4x
        // "Ayam Goreng" dari 4 potongan terpisah di piring -> 1 baris
        // "Ayam Goreng" dengan nutrisi terjumlah). Digabung di level
        // areaPx (SEBELUM masuk rumus) - matematisnya identik dengan
        // "hitung per-instance lalu jumlahkan hasilnya" karena seluruh
        // rumus di bawah (ratio -> area_real -> volume -> massa -> GGL)
        // linear terhadap areaPx dengan konstanta yang SAMA per kelas
        // (thickness/density/packing/rate dari TkpiData sama untuk semua
        // instance kelas yang sama) - jadi menjumlah areaPx dulu itu sah,
        // bukan aproksimasi.
        val mergedItems = items.groupBy { it.className }.map { (className, group) ->
            RawFoodItem(
                className = className,
                confidence = group.maxOf { it.confidence }, // confidence terbaik antar instance sekelas
                areaPx = group.sumOf { it.areaPx }
            )
        }

        var totalSugar = 0.0
        var totalSalt = 0.0
        var totalFat = 0.0
        var totalSatFat = 0.0
        var totalMass = 0.0
        val results = mutableListOf<FoodItemDto>()

        for (item in mergedItems) {
            val params = TkpiData.get(item.className)

            val ratio = if (plateAreaPx > 0) item.areaPx / plateAreaPx else 0.0
            val areaRealCm2 = ratio * plateAreaRealCm2

            val volumeCm3 = areaRealCm2 * params.thicknessCm
            val massG = volumeCm3 * params.densityGCm3 * params.packingFactor

            val sugarG = massG * params.sugarRate / 100.0
            val saltG = massG * params.saltRate / 100.0
            val fatG = massG * params.fatRate / 100.0
            val satFatG = massG * params.satFatRate / 100.0

            totalSugar += sugarG
            totalSalt += saltG
            totalFat += fatG
            totalSatFat += satFatG
            totalMass += massG

            results.add(
                FoodItemDto(
                    class_name = item.className,
                    confidence = round2(item.confidence),
                    area_px = round1(item.areaPx),
                    ratio_to_plate = round(ratio * 10000.0) / 10000.0,
                    area_real_cm2 = round2(areaRealCm2),
                    volume_cm3 = round2(volumeCm3),
                    mass_g = round1(massG),
                    sugar_g = round2(sugarG),
                    salt_g = round2(saltG),
                    fat_g = round2(fatG),
                    sat_fat_g = round2(satFatG),
                    tkpi_known = params.known
                )
            )
        }

        return GglNonPackaged(
            items = results,
            total_mass_g = round1(totalMass),
            total_sugar_g = round2(totalSugar),
            total_salt_g = round2(totalSalt),
            total_fat_g = round2(totalFat),
            total_sat_fat_g = round2(totalSatFat),
            plate_area_real_cm2 = round2(plateAreaRealCm2),
            plate_diameter_cm_assumed = plateDiameterCmForDisplay
        )
    }
}