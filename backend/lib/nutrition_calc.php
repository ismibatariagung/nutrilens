<?php
require_once __DIR__ . '/tkpi_data.php';

/**
 * nutrition_calc.php - port PERSIS dari nutrition_calc.py. Rumus "Metode
 * Estimasi GGL Berbasis Segmentasi pada NutriLens":
 *
 * 1. Ai         = luas mask makanan (piksel^2) - dari Gemini (poligon), dulu dari YOLO-Seg
 * 2. Ri         = Ai / Aplate                         (rasio thd luas piring)
 * 3. Aplate_real= pi * (d/2)^2                         (d = diameter piring, cm)
 * 4. Ai_real    = Ri * Aplate_real                     (luas asli makanan, cm^2)
 * 5. Vi         = Ai_real * Ti                         (volume, cm^3)
 * 6. Wi         = Vi * Di * Pi                         (massa, gram)
 * 7-10. Sugar/Salt/Fat(total)/Fat(jenuh)_i = Wi * rate_i / 100
 * 11. Total     = sum semua item
 *
 * CATATAN (revisi mengikuti Peraturan BPOM No. 10/2026 & Kepmenkes
 * 301/2026): fat_rate = LEMAK TOTAL (dipakai untuk Sisa Harian/Food
 * Diary), sat_fat_rate = LEMAK JENUH (dipakai KHUSUS untuk grading
 * Nutri-Level non-kemasan sesuai Kepmenkes - lihat api/nutri-level.php).
 * Keduanya per 100 g berat matang, dari get_tkpi().
 *
 * @param array $food_items setiap elemen: ['class_name'=>string, 'area_px'=>float, 'confidence'=>float]
 */
function compute_ggl(array $food_items, float $plate_area_px, float $plate_diameter_cm): array {
    $plate_area_real_cm2 = M_PI * ($plate_diameter_cm / 2) ** 2;

    // Gabung instance dengan class_name SAMA jadi SATU baris (mis. 2x
    // "ayam_goreng" dari 2 potongan terpisah di piring -> 1 baris
    // "ayam_goreng" dengan nutrisi terjumlah), PORT PERSIS dari
    // NutritionCalc.kt (versi on-device sudah lebih dulu begini - lihat
    // komentar merged/mergedItems di sana). Digabung di level area_px
    // (SEBELUM masuk rumus) - matematisnya identik dengan "hitung
    // per-instance lalu jumlahkan hasilnya" karena seluruh rumus di bawah
    // (ratio -> area_real -> volume -> massa -> GGL) linear terhadap
    // area_px dengan konstanta yang SAMA per kelas (thickness/density/
    // packing/rate dari TkpiData sama untuk semua instance kelas yang
    // sama) - jadi menjumlah area_px dulu itu sah, bukan aproksimasi.
    // Gambar visualisasi TIDAK terpengaruh - itu masih menggambar
    // poligon per-instance apa adanya (lihat food_visualization.php),
    // ini cuma menyatukan baris di daftar/detail nutrisi.
    $merged = [];
    foreach ($food_items as $item) {
        $cls = $item['class_name'];
        if (!isset($merged[$cls])) {
            $merged[$cls] = [
                'class_name' => $cls,
                'confidence' => $item['confidence'] ?? 0.0,
                'area_px' => $item['area_px'],
            ];
        } else {
            // confidence terbaik antar instance sekelas
            $merged[$cls]['confidence'] = max($merged[$cls]['confidence'], $item['confidence'] ?? 0.0);
            $merged[$cls]['area_px'] += $item['area_px'];
        }
    }

    $results = [];
    $total_sugar = 0.0;
    $total_salt = 0.0;
    $total_fat = 0.0;
    $total_sat_fat = 0.0;
    $total_mass = 0.0;

    foreach ($merged as $item) {
        $cls = $item['class_name'];
        $area_px = $item['area_px'];
        $params = get_tkpi($cls);

        $ratio = $plate_area_px > 0 ? ($area_px / $plate_area_px) : 0.0;
        $area_real_cm2 = $ratio * $plate_area_real_cm2;

        $volume_cm3 = $area_real_cm2 * $params['thickness_cm'];
        $mass_g = $volume_cm3 * $params['density_g_cm3'] * $params['packing_factor'];

        $sugar_g = $mass_g * $params['sugar_rate'] / 100;
        $salt_g = $mass_g * $params['salt_rate'] / 100;
        $fat_g = $mass_g * $params['fat_rate'] / 100;
        $sat_fat_g = $mass_g * $params['sat_fat_rate'] / 100;

        $total_sugar += $sugar_g;
        $total_salt += $salt_g;
        $total_fat += $fat_g;
        $total_sat_fat += $sat_fat_g;
        $total_mass += $mass_g;

        $results[] = [
            'class_name' => $cls,
            'confidence' => round($item['confidence'] ?? 0.0, 3),
            'area_px' => round($area_px, 1),
            'ratio_to_plate' => round($ratio, 4),
            'area_real_cm2' => round($area_real_cm2, 2),
            'volume_cm3' => round($volume_cm3, 2),
            'mass_g' => round($mass_g, 1),
            'sugar_g' => round($sugar_g, 2),
            'salt_g' => round($salt_g, 2),
            'fat_g' => round($fat_g, 2),
            // Lemak JENUH (bukan total) - lihat catatan di kepala fungsi ini.
            'sat_fat_g' => round($sat_fat_g, 2),
            'tkpi_known' => $params['known'],
            // true kalau class_name ini BUKAN kurasi manual TKPI_DUMMY -
            // artinya nilai gizinya masih PLACEHOLDER netral (atau sudah
            // diedit developer di tkpi_auto_discovered.php) - lihat
            // get_tkpi() di tkpi_data.php.
            'auto_discovered' => $params['auto_discovered'] ?? false,
            // true HANYA pada request PERTAMA kali kelas ini ditemukan (saat
            // get_tkpi() baru saja memanggil Gemini untuk estimasi awal) -
            // false pada request berikutnya untuk kelas yang sama (nilainya
            // sudah dibaca dari cache/tkpi_auto_discovered.php, bukan
            // estimasi baru). Berguna kalau app ingin kasih notifikasi
            // "kelas baru terdeteksi & sudah diberi estimasi awal" persis
            // sekali saat itu terjadi.
            'tkpi_freshly_estimated' => $params['estimated'] ?? false,
        ];
    }

    return [
        'items' => $results,
        'total_mass_g' => round($total_mass, 1),
        'total_sugar_g' => round($total_sugar, 2),
        'total_salt_g' => round($total_salt, 2),
        'total_fat_g' => round($total_fat, 2),
        // Lemak JENUH total - dipakai untuk grading Nutri-Level (Kepmenkes
        // 301/2026), TERPISAH dari total_fat_g (lemak total, untuk Sisa
        // Harian/Food Diary). Lihat api/nonpackaged-scan.php.
        'total_sat_fat_g' => round($total_sat_fat, 2),
        'plate_area_real_cm2' => round($plate_area_real_cm2, 2),
        'plate_diameter_cm_assumed' => $plate_diameter_cm,
    ];
}
