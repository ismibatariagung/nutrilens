<?php
require_once __DIR__ . '/../../db.php';
require_once __DIR__ . '/../../jwt.php';
require_once __DIR__ . '/../../response.php';

/**
 * api/chat/history.php - riwayat chat milik user yang login, terbaru dulu
 * di query lalu dibalik jadi urutan lama->baru di response (langsung
 * cocok untuk ditampilkan/di-prepend di RecyclerView chat Android).
 *
 * Query params:
 *   before_id (opsional) - ambil pesan dengan id < before_id (buat "load
 *                           more" saat scroll ke atas)
 *   limit (opsional, default 30, maks 100)
 */

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

$limit = isset($_GET['limit']) ? (int) $_GET['limit'] : 30;
$limit = max(1, min($limit, 100));

$where = 'user_id = ?';
$params = [$user_id];

if (isset($_GET['before_id'])) {
    $before_id = (int) $_GET['before_id'];
    $where .= ' AND id < ?';
    $params[] = $before_id;
}

$stmt = $pdo->prepare("SELECT * FROM chat_messages WHERE $where ORDER BY id DESC LIMIT $limit");
$stmt->execute($params);
$rows = array_reverse($stmt->fetchAll());

$messages = array_map(function ($m) {
    return [
        'id' => (int) $m['id'],
        'role' => $m['role'],
        'message_text' => $m['message_text'],
        'image_base64' => $m['image_base64'],
        'suggested_scan_mode' => $m['suggested_scan_mode'],
        'created_at' => to_iso($m['created_at']),
    ];
}, $rows);

json_response([
    'messages' => $messages,
    // best-effort: kalau hasil sama banyak dengan limit, kemungkinan masih ada lagi.
    'has_more' => count($rows) >= $limit,
], 200);
