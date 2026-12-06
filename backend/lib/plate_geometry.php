<?php
/**
 * plate_geometry.php - port dari plate_detection.py, TAPI TANPA Hough
 * Circle (butuh OpenCV, tidak tersedia di PHP shared hosting).
 *
 * Ini SESUAI dengan arah desain yang sudah ditetapkan di app.py versi
 * Python: overlay yang dikonfirmasi/digeser USER (plate_from_client_override)
 * adalah SUMBER KEBENARAN UTAMA. Deteksi otomatis (dulu Hough Circle) cuma
 * dipakai sebagai TITIK AWAL overlay untuk foto dari galeri - dan bahkan di
 * versi Python, itu sering fallback ke heuristik kasar (lingkaran di
 * tengah foto) kalau Hough gagal. Karena PHP tidak bisa jalankan Hough
 * Circle sama sekali, versi ini SELALU pakai heuristik itu langsung -
 * user tetap bisa geser/resize manual seperti biasa, jadi dari sisi
 * pengalaman pengguna tidak ada bedanya untuk kasus yang sering gagal itu.
 */

/**
 * plate_from_client_override() - hitung info piring dari overlay yang
 * SUDAH dikonfirmasi user di Android, dikirim sebagai RASIO (0-1).
 *
 * @return array{center_x:int, center_y:int, radius_px:int, area_px:float, method:string}|null
 */
function plate_from_client_override(int $width, int $height, $center_x_ratio, $center_y_ratio, $radius_ratio): ?array {
    if ($width <= 0 || $height <= 0) {
        return null;
    }
    if (!is_numeric($center_x_ratio) || !is_numeric($center_y_ratio) || !is_numeric($radius_ratio)) {
        return null;
    }
    $cx_r = (float) $center_x_ratio;
    $cy_r = (float) $center_y_ratio;
    $r_r = (float) $radius_ratio;

    if (!($cx_r >= 0.0 && $cx_r <= 1.0 && $cy_r >= 0.0 && $cy_r <= 1.0)) {
        return null;
    }
    if (!($r_r >= 0.05 && $r_r <= 1.0)) {
        return null;
    }

    $min_dim = min($width, $height);
    $cx = (int) round($cx_r * $width);
    $cy = (int) round($cy_r * $height);
    $r = (int) round($r_r * $min_dim);
    if ($r <= 0) {
        return null;
    }

    return [
        'center_x' => $cx,
        'center_y' => $cy,
        'radius_px' => $r,
        'area_px' => M_PI * ($r ** 2),
        'method' => 'client_confirmed',
    ];
}

/**
 * plate_heuristic() - pengganti detect_plate() Python. TIDAK ada Hough
 * Circle (lihat catatan di atas) - selalu pakai heuristik: lingkaran di
 * tengah foto, radius 45% dari sisi terpendek. Ini PERSIS sama dengan
 * fallback yang sudah dipakai versi Python saat Hough Circle gagal (kasus
 * yang cukup sering terjadi menurut catatan aslinya).
 */
function plate_heuristic(int $width, int $height): array {
    $min_dim = min($width, $height);
    $r = (int) round($min_dim * 0.45);
    return [
        'center_x' => intdiv($width, 2),
        'center_y' => intdiv($height, 2),
        'radius_px' => $r,
        'area_px' => M_PI * ($r ** 2),
        'method' => 'fallback_heuristic',
    ];
}
