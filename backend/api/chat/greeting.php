<?php
require_once __DIR__ . '/../../db.php';
require_once __DIR__ . '/../../jwt.php';
require_once __DIR__ . '/../../response.php';
require_once __DIR__ . '/../../lib/timeutils.php';
require_once __DIR__ . '/../../lib/chat_context.php';
require_once __DIR__ . '/../../lib/gemini_chat.php';

/**
 * api/chat/greeting.php - dipanggil ChatFragment SETIAP KALI halaman chat
 * dibuka/kembali terlihat (setelah memuat riwayat).
 *
 * [DIREKONSTRUKSI Des 2026 dari versi Downloads 10 Sep 05:38 + perilaku
 * yang diharapkan ChatFragment.kt versi akhir (10 Sep 05:52)]:
 * - Sapaan baru HANYA dibuat kalau belum ada pesan apa pun hari ini
 *   (kalender WITA) - paling banyak sekali per hari per pengguna. Selain
 *   itu balas {"greeting": null}.
 * - Sapaan DISIMPAN ke tabel chat_messages (role 'assistant'), jadi ikut
 *   muncul di riwayat dan jadi konteks saat pengguna membalasnya.
 *
 * Kalau Gemini gagal, balas {"greeting": null} - ChatFragment tidak
 * menambahkan apa pun ke tampilan (chat tetap bisa dipakai normal).
 */

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

// Paling banyak SATU sapaan proaktif per hari (kalender WITA): kalau sudah
// ada pesan apa pun (user maupun assistant) hari ini, tidak perlu sapaan
// baru - supaya riwayat tidak penuh sapaan saat pengguna keluar-masuk chat.
$stmt = $pdo->prepare('SELECT created_at FROM chat_messages WHERE user_id = ? ORDER BY id DESC LIMIT 1');
$stmt->execute([$user_id]);
$last = $stmt->fetch();

if ($last !== false && local_date_of($last['created_at']) === today_local()) {
    json_response(['greeting' => null], 200);
}

$context = build_user_nutrition_context($pdo, $user_id);
$time_label = current_time_bucket_label();
$result = gemini_proactive_greeting($context, $time_label);

if (!$result['ok'] || trim((string) $result['text']) === '') {
    // Gagal SENYAP - detail error cukup dicatat ke log server.
    error_log('[chat/greeting] gemini_proactive_greeting gagal: ' . ($result['error'] ?? 'teks kosong'));
    json_response(['greeting' => null], 200);
}

// Simpan ke chat_messages supaya sapaan ikut masuk riwayat - dengan begitu
// send.php menyertakannya sebagai konteks percakapan saat pengguna
// membalas sapaan ini.
$stmt = $pdo->prepare(
    "INSERT INTO chat_messages (user_id, role, message_text, image_base64, suggested_scan_mode, created_at) VALUES (?, 'assistant', ?, NULL, NULL, ?)"
);
$stmt->execute([$user_id, trim($result['text']), gmdate('Y-m-d H:i:s')]);
$id = (int) $pdo->lastInsertId();

$stmt = $pdo->prepare('SELECT * FROM chat_messages WHERE id = ?');
$stmt->execute([$id]);
$row = $stmt->fetch();

json_response([
    'greeting' => [
        'id' => (int) $row['id'],
        'role' => $row['role'],
        'message_text' => $row['message_text'],
        'image_base64' => $row['image_base64'],
        'suggested_scan_mode' => $row['suggested_scan_mode'],
        'created_at' => to_iso($row['created_at']),
    ],
], 200);
