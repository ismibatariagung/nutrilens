<?php
require_once __DIR__ . '/../db.php';
require_once __DIR__ . '/../jwt.php';
require_once __DIR__ . '/../response.php';

// Setara /api/sensor-readings/latest-per-metric di sensor.py.
// Pembacaan TERBARU untuk masing-masing metrik SECARA TERPISAH, karena tiap
// metrik bisa punya tanggal pembacaan terakhir yang beda-beda.

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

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

json_response([
    'gula_darah' => $gula ? [
        'value' => (float) $gula['gula_darah_mgdl'],
        'measured_at' => to_iso($gula['measured_at']),
    ] : null,
    'tekanan_darah' => $tekanan ? [
        'sistolik' => (int) $tekanan['tekanan_sistolik'],
        'diastolik' => (int) $tekanan['tekanan_diastolik'],
        'measured_at' => to_iso($tekanan['measured_at']),
    ] : null,
    'kolesterol' => $kolesterol ? [
        'value' => (float) $kolesterol['kolesterol_total_mgdl'],
        'measured_at' => to_iso($kolesterol['measured_at']),
    ] : null,
], 200);
