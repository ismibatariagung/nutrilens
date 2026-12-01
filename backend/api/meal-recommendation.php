<?php
require_once __DIR__ . '/../db.php';
require_once __DIR__ . '/../jwt.php';
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/daily_limit.php';
require_once __DIR__ . '/../lib/chat_context.php';
require_once __DIR__ . '/../lib/gemini_chat.php';

/**
 * api/meal-recommendation.php - dipanggil MealReminderWorker di Android
 * TEPAT SAAT jadwal makan (sarapan/makan siang/makan malam) terpicu, buat
 * membangun ISI notifikasi (judul + isi + daftar menu) yang disesuaikan
 * dengan sisa batas GGL harian & kondisi kesehatan pengguna hari itu -
 * BUKAN teks statis, supaya rekomendasinya relevan tiap hari (mis. beda
 * kalau user sudah mepet batas gula vs masih longgar).
 *
 * Query params: meal = breakfast | lunch | dinner (wajib)
 */

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

$meal = $_GET['meal'] ?? '';
$meal_labels = ['breakfast' => 'Sarapan', 'lunch' => 'Makan Siang', 'dinner' => 'Makan Malam'];
if (!isset($meal_labels[$meal])) {
    json_response(['error' => "Parameter 'meal' harus salah satu dari: breakfast, lunch, dinner"], 400);
}
$meal_label = $meal_labels[$meal];

$context = build_user_nutrition_context($pdo, $user_id);
$result = gemini_meal_recommendation($context, $meal_label);

if ($result['ok']) {
    json_response([
        'meal' => $meal,
        'title' => $result['title'],
        'body' => $result['body'],
        'menu_items' => $result['menu_items'],
    ], 200);
}

// ==== Fallback kalau Gemini gagal/timeout - notifikasi TETAP terkirim
// dengan saran generik dari get_daily_limit() (yang sudah pasti berhasil,
// murni hitungan lokal tanpa panggilan eksternal) daripada tidak ada
// notifikasi sama sekali. ====
$limit = get_daily_limit($pdo, $user_id);
$tips = !empty($limit['recommendations'])
    ? implode(' ', $limit['recommendations'])
    : 'Pilih menu seimbang, perhatikan porsi gula/garam/lemaknya ya.';

json_response([
    'meal' => $meal,
    'title' => "Waktunya {$meal_label}!",
    'body' => $tips,
    'menu_items' => [],
], 200);
