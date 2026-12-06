<?php
/**
 * Contoh konfigurasi lokal. Salin menjadi config.local.php lalu isi
 * nilainya. config.local.php sudah ada di .gitignore - JANGAN di-commit.
 *
 * Alternatif: atur environment variable dengan nama yang sama berawalan
 * NUTRILENS_ (mis. NUTRILENS_DB_PASS, NUTRILENS_GEMINI_API_KEY).
 */

define('DB_HOST', 'localhost');
define('DB_NAME', 'nutrilens');
define('DB_USER', 'root');
define('DB_PASS', '');

// Buat string acak panjang, mis.: php -r "echo bin2hex(random_bytes(32));"
define('JWT_SECRET', 'ganti_dengan_string_acak_64_karakter');
define('JWT_EXP_DAYS', 7);

define('LOCAL_TZ_OFFSET', '+08:00'); // WITA

// API key dari https://aistudio.google.com/apikey
define('GEMINI_API_KEY', 'GANTI_dengan_API_key_Gemini_kamu');
define('GEMINI_MODEL', 'gemini-3.5-flash');
