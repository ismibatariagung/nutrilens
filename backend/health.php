<?php
require_once __DIR__ . '/db.php';
require_once __DIR__ . '/response.php';

// Endpoint paling pertama buat dites setelah upload - cek PHP jalan DAN
// koneksi database berhasil, sebelum lanjut tes endpoint lain.
try {
    get_db()->query('SELECT 1');
    $db_status = 'ok';
} catch (Throwable $e) {
    $db_status = 'error';
}

json_response([
    'service' => 'backend-core-php',
    'status' => 'ok',
    'database' => $db_status,
    'php_version' => PHP_VERSION,
]);
