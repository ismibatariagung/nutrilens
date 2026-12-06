<?php
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/gemini_client.php';
require_once __DIR__ . '/../lib/nutrition_calc.php';
require_once __DIR__ . '/../lib/plate_geometry.php';
require_once __DIR__ . '/../lib/food_visualization.php';

/**
 * nonpackaged-scan.php - setara /api/scan di 3nopackaged/app.py (Flask lama).
 *
 * Beda dari versi lama: YOLO-Seg (deteksi+segmentasi makanan) digantikan
 * Gemini API (lihat lib/gemini_client.php::gemini_detect_food_items()) yang
 * memberi POLIGON per porsi makanan (skala 0-1000), dikonversi ke luas
 * piksel pakai rumus shoelace. Rumus GGL (area->volume->massa->nutrisi)
 * TETAP PERSIS SAMA seperti versi Python - lihat lib/nutrition_calc.php.
 *
 * Deteksi piring OTOMATIS (dulu Hough Circle) TIDAK ADA lagi (butuh OpenCV) -
 * selalu mengutamakan overlay yang SUDAH dikonfirmasi user dari Android,
 * fallback ke heuristik kalau tidak dikirim. Ini konsisten dengan desain
 * asli: overlay user adalah sumber kebenaran utama, deteksi otomatis
 * cuma titik awal (lihat lib/plate_geometry.php).
 *
 * visualization_base64 sekarang berisi foto asli dengan poligon deteksi +
 * label nama makanan digambar di atasnya (pakai GD, lihat
 * lib/food_visualization.php) - null kalau ekstensi GD tidak aktif di
 * hosting (gagal senyap, endpoint tetap jalan tanpa visualisasi).
 *
 * TIDAK butuh login (stateless analysis), sama seperti packaged-scan.php.
 */

const PLATE_DIAMETER_CM = 26.0; // asumsi tetap, sama seperti versi Python

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    json_response(['error' => 'Method not allowed'], 405);
}

if (!isset($_FILES['image'])) {
    json_response(['error' => 'Tidak ada file gambar yang dikirim.'], 400);
}

$file = $_FILES['image'];
if ($file['error'] !== UPLOAD_ERR_OK || $file['name'] === '') {
    json_response(['error' => 'File yang diupload tidak valid.'], 400);
}

// Best-effort - lihat catatan sama di packaged-scan.php.
@set_time_limit(120);
@ini_set('memory_limit', '256M');

$dims = @getimagesize($file['tmp_name']);
if ($dims === false) {
    json_response(['error' => 'File yang diupload bukan gambar yang valid.'], 400);
}
[$width, $height] = $dims;

$image_data = file_get_contents($file['tmp_name']);
if ($image_data === false) {
    json_response(['error' => 'Gagal membaca file yang diupload.'], 400);
}

function _nps_detect_mime(string $tmp_path, string $original_name, string $browser_mime): string {
    if (class_exists('finfo')) {
        $finfo = new finfo(FILEINFO_MIME_TYPE);
        $detected = $finfo->file($tmp_path);
        if ($detected) return $detected;
    }
    if (function_exists('mime_content_type')) {
        $detected = @mime_content_type($tmp_path);
        if ($detected) return $detected;
    }
    if ($browser_mime && strpos($browser_mime, 'image/') === 0) {
        return $browser_mime;
    }
    $ext = strtolower(pathinfo($original_name, PATHINFO_EXTENSION));
    $map = ['jpg' => 'image/jpeg', 'jpeg' => 'image/jpeg', 'png' => 'image/png', 'webp' => 'image/webp', 'heic' => 'image/heic'];
    return $map[$ext] ?? 'image/jpeg';
}

$mime_type = _nps_detect_mime($file['tmp_name'], $file['name'], $file['type']);
$image_base64 = base64_encode($image_data);

// ==== 1. Piring: overlay user (kalau ada & valid) -> fallback heuristik ====
$plate_info = null;
if (isset($_POST['plate_center_x_ratio'], $_POST['plate_center_y_ratio'], $_POST['plate_radius_ratio'])) {
    $plate_info = plate_from_client_override(
        $width, $height,
        $_POST['plate_center_x_ratio'], $_POST['plate_center_y_ratio'], $_POST['plate_radius_ratio']
    );
}
if ($plate_info === null) {
    $plate_info = plate_heuristic($width, $height);
}

// ==== 2. Deteksi makanan via Gemini ====
$gemini_result = gemini_detect_food_items($image_base64, $mime_type);
if (!$gemini_result['ok']) {
    json_response(['error' => 'Pipeline gagal: ' . $gemini_result['error']], 500);
}

/**
 * _polygon_area_px() - luas poligon dalam piksel ASLI, dari titik-titik
 * ternormalisasi skala 0-1000 (rumus shoelace / surveyor's formula).
 * Skala x dan y dipisah (bukan cuma satu faktor) karena foto umumnya
 * tidak persegi (lebar != tinggi), jadi faktor konversi x dan y beda.
 */
function _polygon_area_px(array $polygon, int $image_width, int $image_height): float {
    $n = count($polygon);
    if ($n < 3) {
        return 0.0;
    }
    $scale_x = $image_width / 1000.0;
    $scale_y = $image_height / 1000.0;

    $sum = 0.0;
    for ($i = 0; $i < $n; $i++) {
        $j = ($i + 1) % $n;
        $xi = ($polygon[$i]['x'] ?? 0) * $scale_x;
        $yi = ($polygon[$i]['y'] ?? 0) * $scale_y;
        $xj = ($polygon[$j]['x'] ?? 0) * $scale_x;
        $yj = ($polygon[$j]['y'] ?? 0) * $scale_y;
        $sum += ($xi * $yj) - ($xj * $yi);
    }
    return abs($sum) / 2.0;
}

/**
 * _polygon_points_px() - konversi titik poligon (skala 0-1000) ke piksel
 * ASLI, format FLAT [x1,y1,x2,y2,...] siap dipakai imagepolygon() GD.
 */
function _polygon_points_px(array $polygon, int $image_width, int $image_height): array {
    $scale_x = $image_width / 1000.0;
    $scale_y = $image_height / 1000.0;
    $points = [];
    foreach ($polygon as $p) {
        $points[] = ($p['x'] ?? 0) * $scale_x;
        $points[] = ($p['y'] ?? 0) * $scale_y;
    }
    return $points;
}

$food_items = [];
foreach ($gemini_result['detections'] as $det) {
    $polygon = $det['polygon'] ?? [];
    $area_px = _polygon_area_px($polygon, $width, $height);
    if ($area_px <= 0) {
        continue; // poligon tidak valid (kurang dari 3 titik / area nol) - lewati, jangan crash
    }
    $food_items[] = [
        'class_name' => $det['class_name'] ?? 'unknown',
        'confidence' => $det['confidence'] ?? 0.0,
        'area_px' => $area_px,
        'polygon_px' => _polygon_points_px($polygon, $width, $height), // dipakai draw_food_visualization(), diabaikan compute_ggl()
    ];
}

// ==== 3. Hitung GGL (rumus sama persis dengan versi Python) ====
$ggl_result = compute_ggl($food_items, $plate_info['area_px'], PLATE_DIAMETER_CM);

// ==== 4. Gambar poligon + label ke atas foto asli (untuk disimpan ke Food Diary) ====
$visualization_base64 = draw_food_visualization($image_data, $food_items);

json_response([
    'plate' => [
        'method' => $plate_info['method'], // "client_confirmed" | "fallback_heuristic" (tidak ada lagi "hough")
        'radius_px' => $plate_info['radius_px'],
        'area_px' => round($plate_info['area_px'], 1),
        'diameter_cm_assumed' => PLATE_DIAMETER_CM,
        'center_x_ratio' => $plate_info['center_x'] / $width,
        'center_y_ratio' => $plate_info['center_y'] / $height,
        'radius_ratio' => $plate_info['radius_px'] / min($width, $height),
    ],
    'detections_count' => count($food_items),
    'ggl' => $ggl_result,
    'visualization_base64' => $visualization_base64, // foto asli + poligon & label (null kalau GD tidak tersedia)
], 200);
