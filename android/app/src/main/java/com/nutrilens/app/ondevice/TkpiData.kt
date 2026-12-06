package com.nutrilens.app.ondevice

/**
 * TkpiData.kt - port dari tkpi_data.php, KHUSUS 12 kelas model on-device
 * (berbeda dari 25 kelas yang dipakai jalur Gemini - lihat catatan di
 * OnDeviceConfig.kt soal kenapa dua daftar ini boleh beda).
 *
 * Riwayat versi kelas:
 * - v1 (13 kelas): ayam_bakar, ayam_goreng, bayam, ikan_goreng, ikan_gulai,
 *   kangkung, nasi_putih, rendang, tahu_bacem, tahu_goreng, telur_dadar,
 *   telur_rebus, tempe_goreng
 * - v2 (12 kelas, SEKARANG): bayam/rendang/tahu_bacem DIHAPUS dari
 *   training, selada & timun DITAMBAH. 10 kelas lain tetap sama.
 *
 * SEMUA NILAI MASIH DUMMY/PERKIRAAN KASAR (sama seperti tkpi_data.php) -
 * GANTI dengan data TKPI resmi sebelum dipakai produksi sungguhan.
 *
 * satFatRate (lemak JENUH) adalah field BARU (revisi dual-source BPOM/
 * Kepmenkes) - diisi backfill kasar 40% dari fatRate, GANTI juga dengan
 * data TKPI resmi begitu sempat.
 */
data class TkpiEntry(
    val sugarRate: Double,   // gram gula per 100g massa makanan
    val saltRate: Double,    // gram garam per 100g massa makanan
    val fatRate: Double,     // gram lemak TOTAL per 100g massa makanan
    val satFatRate: Double,  // gram lemak JENUH per 100g massa - dipakai KHUSUS grading Nutri-Level nonkemasan (Kepmenkes 301/2026)
    val thicknessCm: Double, // asumsi tebal porsi di piring (cm)
    val densityGCm3: Double, // asumsi densitas massa jenis (g/cm^3)
    val packingFactor: Double, // 0-1, seberapa padat porsi mengisi luasnya (rongga udara dll)
    val known: Boolean = true
)

object TkpiData {
    // Urutan index (0-11) HARUS SAMA PERSIS dengan data.yaml training - ini
    // yang menentukan pemetaan class_id dari output model ke nama kelas.
    val CLASS_NAMES = arrayOf(
        "ayam_bakar",     // 0
        "ayam_goreng",    // 1
        "ikan_goreng",    // 2
        "ikan_gulai",     // 3
        "kangkung",       // 4
        "nasi_putih",     // 5
        "selada",         // 6
        "tahu_goreng",    // 7
        "telur_dadar",    // 8
        "telur_rebus",    // 9
        "tempe_goreng",   // 10
        "timun"           // 11
    )

    private val TABLE: Map<String, TkpiEntry> = mapOf(
        "ayam_bakar" to TkpiEntry(sugarRate = 1.2, saltRate = 1.0, fatRate = 12.0, satFatRate = 4.8, thicknessCm = 2.3, densityGCm3 = 0.85, packingFactor = 0.88),
        "ayam_goreng" to TkpiEntry(sugarRate = 0.5, saltRate = 0.9, fatRate = 18.0, satFatRate = 7.2, thicknessCm = 2.5, densityGCm3 = 0.85, packingFactor = 0.9),
        "ikan_goreng" to TkpiEntry(sugarRate = 0.2, saltRate = 1.1, fatRate = 12.0, satFatRate = 4.8, thicknessCm = 2.0, densityGCm3 = 0.9, packingFactor = 0.9),
        // Gulai = kuah santan - lemak lebih tinggi dari ikan_goreng/kukus
        "ikan_gulai" to TkpiEntry(sugarRate = 1.0, saltRate = 1.1, fatRate = 10.0, satFatRate = 4.0, thicknessCm = 2.2, densityGCm3 = 0.9, packingFactor = 0.85),
        "kangkung" to TkpiEntry(sugarRate = 0.3, saltRate = 0.5, fatRate = 4.0, satFatRate = 1.6, thicknessCm = 1.5, densityGCm3 = 0.3, packingFactor = 0.5),
        "nasi_putih" to TkpiEntry(sugarRate = 0.1, saltRate = 0.05, fatRate = 0.3, satFatRate = 0.12, thicknessCm = 3.0, densityGCm3 = 0.75, packingFactor = 0.7),
        // Selada - daun mentah (lalapan/garnish), TIDAK digoreng/ditumis
        // seperti bayam/kangkung, jadi lemak dibuat lebih rendah lagi.
        // Sangat ringan & berongga (daun lepas, banyak celah udara).
        "selada" to TkpiEntry(sugarRate = 0.2, saltRate = 0.05, fatRate = 0.1, satFatRate = 0.04, thicknessCm = 1.2, densityGCm3 = 0.22, packingFactor = 0.45),
        "tahu_goreng" to TkpiEntry(sugarRate = 0.2, saltRate = 0.5, fatRate = 12.0, satFatRate = 4.8, thicknessCm = 1.5, densityGCm3 = 0.55, packingFactor = 0.85),
        "telur_dadar" to TkpiEntry(sugarRate = 0.4, saltRate = 0.7, fatRate = 10.0, satFatRate = 4.0, thicknessCm = 1.5, densityGCm3 = 0.95, packingFactor = 0.95),
        "telur_rebus" to TkpiEntry(sugarRate = 0.1, saltRate = 0.4, fatRate = 9.5, satFatRate = 3.8, thicknessCm = 4.0, densityGCm3 = 1.03, packingFactor = 0.98),
        "tempe_goreng" to TkpiEntry(sugarRate = 0.3, saltRate = 0.6, fatRate = 15.0, satFatRate = 6.0, thicknessCm = 1.2, densityGCm3 = 0.6, packingFactor = 0.85),
        // Timun - irisan mentah, kadar air tinggi tapi daging buahnya padat
        // (bukan berongga seperti daun), jadi densitas mendekati air &
        // packing factor sedang (antar irisan bulat tetap ada celah).
        "timun" to TkpiEntry(sugarRate = 0.3, saltRate = 0.05, fatRate = 0.1, satFatRate = 0.04, thicknessCm = 1.0, densityGCm3 = 0.95, packingFactor = 0.6),
    )

    private val FALLBACK = TkpiEntry(0.0, 0.0, 0.0, 0.0, 2.0, 0.8, 0.8, known = false)

    fun get(className: String): TkpiEntry = TABLE[className] ?: FALLBACK

    /** classNameFor() - class_id (0-11, dari output model) -> nama kelas. Null kalau di luar rentang (index tidak valid). */
    fun classNameFor(classId: Int): String? = CLASS_NAMES.getOrNull(classId)
}