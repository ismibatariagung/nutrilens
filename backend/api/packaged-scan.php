<?php
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/gemini_client.php';
require_once __DIR__ . '/../lib/nutrient_parser.php';
require_once __DIR__ . '/../lib/serving_size.php';

/**
 * packaged-scan.php - setara /api/scan di 2packaged/app.py (Flask lama).
 *
 * Beda dari versi lama: YOLO (deteksi tabel) + PaddleOCR + pairing bbox
 * digantikan SATU panggilan Gemini API (lihat lib/gemini_client.php).
 * Business logic parsing (prioritas lemak jenuh, konversi natrium->garam,
 * normalisasi per-100ml, estimasi konsumsi) TETAP PERSIS SAMA seperti versi
 * Python - lihat lib/nutrient_parser.php dan lib/serving_size.php.
 *
 * TIDAK butuh login (stateless analysis, sama seperti versi Flask lama) -
 * hasil baru disimpan ke Food Diary lewat endpoint terpisah (food-diary.php)
 * yang memang butuh auth.
 *
 * visualization_base64 & preprocessed_crop_base64 SELALU null di versi ini
 * - itu dulu untuk menggambar kotak deteksi YOLO di atas foto (fitur debug
 * visual), dan Gemini tidak memberi bounding box di desain ini. Field-nya
 * saya pertahankan (null) supaya tidak mematahkan DTO Android yang sudah ada.
 */

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    json_response(['error' => 'Method not allowed'], 405);
}

if (!isset($_FILES['image'])) {
    json_response(['error' => 'Tidak ada file gambar yang dikirim.'], 400);
}

// Best-effort - beberapa hosting shared MEMBLOKIR ini (disable_functions),
// kalau begitu ini diam-diam tidak berpengaruh (bukan error), server tetap
// pakai limit default panel. Foto label yang panjang butuh waktu lebih lama
// untuk dibaca Gemini + base64 encode gambar besar butuh memori lebih.
@set_time_limit(120);
@ini_set('memory_limit', '256M');

$file = $_FILES['image'];
if ($file['error'] !== UPLOAD_ERR_OK || $file['name'] === '') {
    json_response(['error' => 'File yang diupload tidak valid.'], 400);
}

$image_data = file_get_contents($file['tmp_name']);
if ($image_data === false) {
    json_response(['error' => 'Gagal membaca file yang diupload.'], 400);
}

// Deteksi MIME type dengan fallback bertingkat (sama seperti alat uji
// Tahap 3 - beberapa hosting shared tidak aktifkan ekstensi fileinfo).
function _packaged_detect_mime(string $tmp_path, string $original_name, string $browser_mime): string {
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

$mime_type = _packaged_detect_mime($file['tmp_name'], $file['name'], $file['type']);
$image_base64 = base64_encode($image_data);

// ==== Empty-result templates, setara empty_nutrients/_build_ggl_summary({}) di pipeline.py ====
// Lemak DIPECAH jadi dua field, LemakJenuh dan LemakTotal, karena keduanya
// dipakai untuk tujuan yang berbeda di hilir - lihat catatan di
// lib/nutrient_parser.php::parse_fat(). JANGAN digabung lagi jadi satu
// field 'Lemak' - itu sumber bug lama (nilai lemak jenuh & lemak total
// tertukar antara perhitungan Nutri-Level dan pengurangan batas 67g/hari).
function _empty_ggl_summary(): array {
    return ['Gula' => null, 'Garam' => null, 'LemakJenuh' => null, 'LemakTotal' => null];
}

function _empty_result(string $status): array {
    return [
        'status' => $status,
        'detection' => null,
        'nutrients' => ['sugar' => null, 'salt' => null, 'fat_saturated' => null, 'fat_total' => null],
        'ggl_summary' => _empty_ggl_summary(),
        'ggl_summary_per_100ml' => _empty_ggl_summary(),
        'serving_size' => null,
        'serving_unit' => null,
        'is_normalized_100ml' => false,
        'servings_per_package' => null,
        'ggl_consumption_estimate' => _empty_ggl_summary(),
        'ocr_lines' => [],
        'visualization_base64' => null,
        'preprocessed_crop_base64' => null,
    ];
}

/** _nutrient_to_dict() - setara fungsi sama di pipeline.py */
function _nutrient_to_dict(?array $nv): ?array {
    if ($nv === null) {
        return null;
    }
    return [
        'value_g' => round($nv['value'], 3),
        'matched_keyword' => $nv['matched_keyword'],
        'raw_text' => $nv['raw_text'],
        'original_value' => $nv['original_value'],
        'original_unit' => $nv['original_unit'],
        'converted_from_sodium' => $nv['is_converted_from_sodium'],
        'is_saturated_fat' => $nv['is_saturated_fat'],
        // true kalau nilai ini HASIL FALLBACK silang (label cuma cantumkan
        // salah satu dari Lemak Jenuh/Lemak Total) - lihat parse_fat().
        // UI sebaiknya tampilkan disclaimer "estimasi" kalau true.
        'is_estimated' => $nv['is_estimated'] ?? false,
    ];
}

// LemakJenuh -> basis Nutri-Level A-D (lib/nutrilevel.php, via
// api/nutri-level.php). LemakTotal -> basis pengurangan batas harian 67g
// (lib/daily_limit.php, api/dashboard.php, Food Diary). Android WAJIB
// pakai LemakJenuh utk hitung grade dan LemakTotal utk Sisa Harian/Food
// Diary - jangan dipertukarkan.
function _build_ggl_summary(array $nutrients): array {
    $val = fn($key) => $nutrients[$key]['value_g'] ?? null;
    return [
        'Gula' => $val('sugar'),
        'Garam' => $val('salt'),
        'LemakJenuh' => $val('fat_saturated'),
        'LemakTotal' => $val('fat_total'),
    ];
}

// ==== Panggil Gemini ====
$gemini_result = gemini_extract_nutrition_lines($image_base64, $mime_type);

if (!$gemini_result['ok']) {
    json_response(['error' => 'Pipeline gagal: ' . $gemini_result['error']], 500);
}

$lines = $gemini_result['lines'];

if (!$gemini_result['table_detected'] || empty($lines)) {
    json_response(_empty_result('table_not_found'), 200);
}

// Sama seperti catatan pipeline.py: harusnya jarang terjadi (Gemini bilang
// tabel terdeteksi tapi baris kosong), tapi tetap ditangani biar tidak
// crash - pesannya di Android lebih pas ke "teks tidak terbaca".
$nutrients_raw = parse_nutrition_label($lines);
if (
    $nutrients_raw['sugar'] === null && $nutrients_raw['salt'] === null
    && $nutrients_raw['fat_saturated'] === null && $nutrients_raw['fat_total'] === null
) {
    json_response(_empty_result('ocr_empty'), 200);
}

$nutrients = [
    'sugar' => _nutrient_to_dict($nutrients_raw['sugar']),
    'salt' => _nutrient_to_dict($nutrients_raw['salt']),
    'fat_saturated' => _nutrient_to_dict($nutrients_raw['fat_saturated']),
    'fat_total' => _nutrient_to_dict($nutrients_raw['fat_total']),
];
$ggl_per_serving = _build_ggl_summary($nutrients);

// Takaran saji: cari dari SEMUA baris (bukan cuma yang berhasil dipasangkan
// ke nutrisi) - sama seperti pipeline.py pakai all_raw_lines, bukan `lines`
// hasil pairing. Di desain ini Gemini sudah diminta sertakan baris takaran
// saji apa adanya di array yang sama, jadi cukup pakai $lines langsung.
[$serving_amount, $serving_unit] = extract_serving_size($lines);

if ($serving_amount) {
    $ggl_per_100ml = [];
    foreach ($ggl_per_serving as $key => $val) {
        $ggl_per_100ml[$key] = $val !== null ? normalize_to_per_100($val, $serving_amount) : null;
    }
} else {
    $ggl_per_100ml = $ggl_per_serving;
}

$servings_per_package = extract_servings_per_package($lines);
$consumption_multiplier = $servings_per_package ?: 1.0;
$ggl_consumption_estimate = [];
foreach ($ggl_per_serving as $key => $val) {
    $ggl_consumption_estimate[$key] = $val !== null ? round($val * $consumption_multiplier, 3) : null;
}

json_response([
    'status' => 'ok',
    'detection' => null, // Gemini tidak memberi bbox - lihat catatan di atas file
    'nutrients' => $nutrients,
    'ggl_summary' => $ggl_per_serving,
    'ggl_summary_per_100ml' => $ggl_per_100ml,
    'serving_size' => $serving_amount,
    'serving_unit' => $serving_unit,
    'is_normalized_100ml' => $serving_amount !== null,
    'servings_per_package' => $servings_per_package,
    'ggl_consumption_estimate' => $ggl_consumption_estimate,
    'ocr_lines' => $lines,
    'visualization_base64' => null,
    'preprocessed_crop_base64' => null,
], 200);
