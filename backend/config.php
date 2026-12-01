<?php
/**
 * config.php - konfigurasi database & JWT.
 *
 * TIDAK ADA rahasia di file ini. Nilainya dibaca dari:
 *   1. config.local.php (opsional, TIDAK di-commit - salin dari
 *      config.local.example.php), atau
 *   2. environment variable server (NUTRILENS_DB_HOST, dst).
 */

if (file_exists(__DIR__ . '/config.local.php')) {
    require_once __DIR__ . '/config.local.php';
}

function _nutrilens_env(string $name, string $default = ''): string {
    $value = getenv($name);
    return ($value === false || $value === '') ? $default : $value;
}

defined('DB_HOST') || define('DB_HOST', _nutrilens_env('NUTRILENS_DB_HOST', 'localhost'));
defined('DB_NAME') || define('DB_NAME', _nutrilens_env('NUTRILENS_DB_NAME', 'nutrilens'));
defined('DB_USER') || define('DB_USER', _nutrilens_env('NUTRILENS_DB_USER', 'root'));
defined('DB_PASS') || define('DB_PASS', _nutrilens_env('NUTRILENS_DB_PASS', ''));

defined('JWT_SECRET') || define('JWT_SECRET', _nutrilens_env('NUTRILENS_JWT_SECRET'));
defined('JWT_EXP_DAYS') || define('JWT_EXP_DAYS', (int) _nutrilens_env('NUTRILENS_JWT_EXP_DAYS', '7'));

// Timezone lokal aplikasi (WITA). Format offset ISO: "+08:00"
defined('LOCAL_TZ_OFFSET') || define('LOCAL_TZ_OFFSET', _nutrilens_env('NUTRILENS_TZ_OFFSET', '+08:00'));

// Tolak jalan tanpa JWT secret - token yang ditandatangani secret kosong
// bisa dipalsukan siapa saja.
if (JWT_SECRET === '' && PHP_SAPI !== 'cli') {
    http_response_code(500);
    header('Content-Type: application/json');
    echo json_encode(['error' => 'JWT_SECRET belum diatur (lihat config.local.example.php).']);
    exit;
}
