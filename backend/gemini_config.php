<?php
/**
 * gemini_config.php - konfigurasi Gemini API.
 *
 * API key TIDAK disimpan di sini. Isi lewat config.local.php atau
 * environment variable NUTRILENS_GEMINI_API_KEY. Selama belum diisi,
 * fungsi di lib/gemini_*.php mengembalikan error "GEMINI_API_KEY belum diisi"
 * tanpa memanggil API.
 */

require_once __DIR__ . '/config.php';

defined('GEMINI_API_KEY') || define('GEMINI_API_KEY', _nutrilens_env('NUTRILENS_GEMINI_API_KEY', 'GANTI_dengan_API_key_Gemini_kamu'));
defined('GEMINI_MODEL') || define('GEMINI_MODEL', _nutrilens_env('NUTRILENS_GEMINI_MODEL', 'gemini-3.5-flash'));
defined('GEMINI_API_BASE') || define('GEMINI_API_BASE', 'https://generativelanguage.googleapis.com/v1beta/models/');
