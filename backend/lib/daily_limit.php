<?php
/**
 * daily_limit.php - setara daily_limit.py. Batas harian Gula/Garam/Lemak
 * personal per user, berbasis BMI + GDS/Kolesterol/Tekanan Darah (dari
 * sensor terbaru, fallback ke riwayat penyakit di profil kalau belum ada
 * data sensor). Lihat docstring daily_limit.py asli untuk rincian
 * flowchart lengkap - logikanya dipindah persis sama di sini.
 */

function calculate_bmi(?float $height_cm, ?float $weight_kg): ?float {
    if (!$height_cm || !$weight_kg || $height_cm <= 0) {
        return null;
    }
    $height_m = $height_cm / 100.0;
    return $weight_kg / ($height_m ** 2);
}

/**
 * _latest_per_metric() - ambil pembacaan TERBARU untuk masing-masing
 * metrik SECARA TERPISAH (gula darah, tekanan darah, kolesterol) -
 * SAMA PERSIS dengan pendekatan di sensor-readings-latest.php (dipakai
 * kartu "Kondisi Tubuh" di halaman Sensor).
 *
 * WAJIB begini, BUKAN "SELECT * ... ORDER BY measured_at DESC LIMIT 1"
 * (versi lama _latest_sensor_reading()) - karena tiap kali pengukuran
 * disimpan (lihat sensor-readings.php), yang di-INSERT itu BARIS BARU
 * yang HANYA berisi metrik yang diukur saat itu; metrik lain di baris
 * itu NULL. Kalau cuma ambil satu baris paling baru secara keseluruhan,
 * begitu user ukur metrik LAIN (mis. Tekanan Darah) setelah GDS 140,
 * baris terbaru itu punya gula_darah_mgdl = NULL - GDS 140 yang tadinya
 * sudah menaikkan batas gula ke 25g jadi "terlupakan" dan balik ke 50g,
 * padahal GDS 140 itu masih pembacaan gula darah TERAKHIR yang sah.
 */
function _latest_per_metric(PDO $pdo, int $user_id): array {
    $stmt = $pdo->prepare(
        'SELECT gula_darah_mgdl, measured_at FROM sensor_readings WHERE user_id = ? AND gula_darah_mgdl IS NOT NULL ORDER BY measured_at DESC LIMIT 1'
    );
    $stmt->execute([$user_id]);
    $gula = $stmt->fetch();

    $stmt = $pdo->prepare(
        'SELECT tekanan_sistolik, tekanan_diastolik, measured_at FROM sensor_readings WHERE user_id = ? AND tekanan_sistolik IS NOT NULL ORDER BY measured_at DESC LIMIT 1'
    );
    $stmt->execute([$user_id]);
    $tekanan = $stmt->fetch();

    $stmt = $pdo->prepare(
        'SELECT kolesterol_total_mgdl, measured_at FROM sensor_readings WHERE user_id = ? AND kolesterol_total_mgdl IS NOT NULL ORDER BY measured_at DESC LIMIT 1'
    );
    $stmt->execute([$user_id]);
    $kolesterol = $stmt->fetch();

    return [
        'gula_darah_mgdl' => $gula ? (float) $gula['gula_darah_mgdl'] : null,
        'tekanan_sistolik' => $tekanan ? (int) $tekanan['tekanan_sistolik'] : null,
        'tekanan_diastolik' => $tekanan ? (int) $tekanan['tekanan_diastolik'] : null,
        'kolesterol_total_mgdl' => $kolesterol ? (float) $kolesterol['kolesterol_total_mgdl'] : null,
    ];
}

/**
 * get_daily_limit() - setara get_daily_limit() di daily_limit.py.
 *
 * @return array{gula_g: float, garam_g: float, lemak_g: float, bmi: ?float, warnings: array, recommendations: array}
 */
function get_daily_limit(PDO $pdo, int $user_id): array {
    $stmt = $pdo->prepare('SELECT * FROM health_profile WHERE user_id = ?');
    $stmt->execute([$user_id]);
    $profile = $stmt->fetch() ?: null;

    $latest = _latest_per_metric($pdo, $user_id);

    $bmi = $profile ? calculate_bmi(
        $profile['height_cm'] !== null ? (float) $profile['height_cm'] : null,
        $profile['weight_kg'] !== null ? (float) $profile['weight_kg'] : null
    ) : null;
    $is_overweight = $bmi !== null && $bmi >= 25.0;

    $has_diabetes = $profile ? (bool) $profile['has_diabetes'] : false;
    $has_hipertensi = $profile ? (bool) $profile['has_hipertensi'] : false;
    $has_kolesterol_tinggi = $profile ? (bool) $profile['has_kolesterol_tinggi'] : false;
    $has_penyakit_jantung = $profile ? (bool) $profile['has_penyakit_jantung'] : false;

    $gds = $latest['gula_darah_mgdl'];
    $kolesterol = $latest['kolesterol_total_mgdl'];
    $sistolik = $latest['tekanan_sistolik'];
    $diastolik = $latest['tekanan_diastolik'];

    $warnings = [];
    $recommendations = [];

    // ==== GULA ====
    if ($is_overweight) {
        $recommendations[] = 'Risiko Metabolik: batasi konsumsi gula sederhana, kendalikan berat badan, dan tingkatkan aktivitas fisik.';
    }

    // PRIORITAS: kalau SUDAH ADA pembacaan gula darah dari medical device,
    // itu yang jadi acuan SATU-SATUNYA untuk tier gula - riwayat diabetes
    // di profil TIDAK lagi ikut digabung (bukan OR lagi seperti sebelumnya).
    // Riwayat diabetes cuma dipakai sebagai fallback SEBELUM user pernah
    // sama sekali melakukan pengecekan gula darah lewat device. Ini
    // memperbaiki bug: user isi riwayat diabetes -> batas jadi 25g -> user
    // cek device, hasilnya normal -> batas SEHARUSNYA balik longgar sesuai
    // device, bukan tetap terkunci 25g dari riwayat lama.
    if ($gds !== null) {
        $gds_tinggi = $gds >= 200;
        $gds_sedang = $gds >= 140 && $gds < 200;
    } else {
        $gds_tinggi = $has_diabetes;
        $gds_sedang = false;
    }

    if ($gds_tinggi) {
        $gula_g = 25.0;
        $warnings[] = 'Gula Darah/riwayat Diabetes menunjukkan risiko tinggi - batas gula harian diperketat jadi 25g, dan disarankan berkonsultasi ke dokter.';
    } elseif ($gds_sedang) {
        $gula_g = 25.0;
    } else {
        $gula_g = 50.0;
    }

    // ==== LEMAK ====
    if ($is_overweight) {
        $recommendations[] = 'Risiko Dislipidemia: kurangi makanan tinggi lemak jenuh, pilih sumber lemak sehat, kendalikan berat badan, aktif bergerak.';
    }

    // Sama seperti gula: pembacaan kolesterol dari device (kalau sudah
    // ada) menggantikan riwayat kolesterol tinggi di profil, bukan
    // digabung. $has_penyakit_jantung SENGAJA tetap selalu ikut dihitung
    // di kedua cabang - itu kondisi persisten yang tidak "sembuh" hanya
    // karena satu pembacaan kolesterol kebetulan normal.
    if ($kolesterol !== null) {
        $kolesterol_tinggi = $kolesterol >= 200 || $has_penyakit_jantung;
    } else {
        $kolesterol_tinggi = $has_kolesterol_tinggi || $has_penyakit_jantung;
    }

    $lemak_g = 67.0;
    if ($kolesterol_tinggi) {
        $warnings[] = 'Kolesterol/riwayat kolesterol tinggi terdeteksi - Batasi Lemak Jenuh < 13g/hari.';
    }

    // ==== GARAM ====
    if ($is_overweight) {
        $recommendations[] = 'Risiko Hipertensi: kurangi makanan tinggi natrium, perbanyak konsumsi buah & sayur, kendalikan berat badan, aktif bergerak.';
    }

    // Sama seperti gula & kolesterol: pembacaan tekanan darah dari device
    // (kalau sudah ada) menggantikan riwayat hipertensi di profil, bukan
    // digabung. $has_penyakit_jantung tetap selalu ikut di kedua cabang.
    if ($sistolik !== null && $diastolik !== null) {
        $td_tinggi = ($sistolik >= 130 || $diastolik >= 80) || $has_penyakit_jantung;
    } else {
        $td_tinggi = $has_hipertensi || $has_penyakit_jantung;
    }

    $garam_g = $td_tinggi ? 1.5 : 5.0;

    return [
        'gula_g' => $gula_g,
        'garam_g' => $garam_g,
        'lemak_g' => $lemak_g,
        'bmi' => $bmi !== null ? round($bmi, 1) : null,
        'warnings' => $warnings,
        'recommendations' => $recommendations,
    ];
}
