<?php
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/plate_geometry.php';

/**
 * plate-detect.php - setara /api/detect-plate di app.py (Flask lama).
 *
 * Endpoint RINGAN (tanpa panggil Gemini/CV apapun) untuk mengisi POSISI
 * AWAL overlay lingkaran di Android, dipanggil sesaat setelah user pilih
 * foto dari GALERI. User tetap bisa geser/resize hasilnya sendiri.
 *
 * BEDA dari versi Python: tidak ada lagi Hough Circle (butuh OpenCV, tidak
 * tersedia di PHP) - selalu pakai heuristik lingkaran di tengah foto. Ini
 * PERSIS sama dengan fallback yang sudah dipakai versi Python saat Hough
 * Circle gagal mendeteksi (menurut catatan aslinya, itu cukup sering
 * terjadi) - jadi dari sisi pengalaman pengguna umumnya tidak berbeda.
 */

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

$dims = @getimagesize($file['tmp_name']);
if ($dims === false) {
    json_response(['error' => 'File yang diupload bukan gambar yang valid.'], 400);
}
[$width, $height] = $dims;

$plate = plate_heuristic($width, $height);
$min_dim = min($width, $height);

json_response([
    'method' => $plate['method'],
    'center_x_ratio' => $plate['center_x'] / $width,
    'center_y_ratio' => $plate['center_y'] / $height,
    'radius_ratio' => $plate['radius_px'] / $min_dim,
], 200);
