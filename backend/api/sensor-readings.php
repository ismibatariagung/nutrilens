<?php
require_once __DIR__ . '/../db.php';
require_once __DIR__ . '/../jwt.php';
require_once __DIR__ . '/../response.php';

$user_id = require_auth();
$pdo = get_db();
$method = $_SERVER['REQUEST_METHOD'];

function _sensor_to_dict(array $r): array {
    return [
        'id' => (int) $r['id'],
        'gula_darah_mgdl' => $r['gula_darah_mgdl'] !== null ? (float) $r['gula_darah_mgdl'] : null,
        'tekanan_sistolik' => $r['tekanan_sistolik'] !== null ? (int) $r['tekanan_sistolik'] : null,
        'tekanan_diastolik' => $r['tekanan_diastolik'] !== null ? (int) $r['tekanan_diastolik'] : null,
        'kolesterol_total_mgdl' => $r['kolesterol_total_mgdl'] !== null ? (float) $r['kolesterol_total_mgdl'] : null,
        'measured_at' => to_iso($r['measured_at']),
    ];
}

if ($method === 'POST') {
    $data = get_json_body();

    $gula_darah = $data['gula_darah_mgdl'] ?? null;
    $sistolik = $data['tekanan_sistolik'] ?? null;
    $diastolik = $data['tekanan_diastolik'] ?? null;
    $kolesterol = $data['kolesterol_total_mgdl'] ?? null;

    if ($gula_darah === null && $sistolik === null && $kolesterol === null) {
        json_response(['error' => 'Minimal salah satu nilai pengukuran harus diisi'], 400);
    }

    // measured_at eksplisit UTC (gmdate) - sama seperti scanned_at di
    // food-diary.php, lihat catatan lengkap di sana.
    $stmt = $pdo->prepare(
        'INSERT INTO sensor_readings (user_id, gula_darah_mgdl, tekanan_sistolik, tekanan_diastolik, kolesterol_total_mgdl, measured_at)
         VALUES (?, ?, ?, ?, ?, ?)'
    );
    $stmt->execute([$user_id, $gula_darah, $sistolik, $diastolik, $kolesterol, gmdate('Y-m-d H:i:s')]);
    $id = (int) $pdo->lastInsertId();

    $stmt = $pdo->prepare('SELECT * FROM sensor_readings WHERE id = ?');
    $stmt->execute([$id]);
    $reading = $stmt->fetch();

    json_response(['message' => 'Hasil pengukuran tersimpan', 'reading' => _sensor_to_dict($reading)], 201);
}

if ($method === 'GET') {
    $limit = isset($_GET['limit']) ? (int) $_GET['limit'] : 10;
    $limit = max(1, min($limit, 50));

    $stmt = $pdo->prepare('SELECT * FROM sensor_readings WHERE user_id = ? ORDER BY measured_at DESC LIMIT ' . $limit);
    $stmt->execute([$user_id]);
    $readings = array_map('_sensor_to_dict', $stmt->fetchAll());

    json_response(['readings' => $readings], 200);
}

json_response(['error' => 'Method not allowed'], 405);
