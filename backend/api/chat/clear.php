<?php
require_once __DIR__ . '/../../db.php';
require_once __DIR__ . '/../../jwt.php';
require_once __DIR__ . '/../../response.php';

/**
 * api/chat/clear.php - hapus SELURUH riwayat chat milik user yang login.
 * Method DELETE (bukan POST) - sengaja mengikuti semantik REST yang benar
 * untuk aksi hapus, dan supaya tidak ketuker/tersenggol tidak sengaja oleh
 * request POST biasa (mis. kalau nanti ada endpoint POST lain di folder
 * yang sama).
 *
 * TIDAK ada parameter/body - selalu hapus SEMUA pesan milik user_id dari
 * token, tidak ada opsi hapus sebagian (per pesan/per tanggal) - sesuai
 * kebutuhan fitur "Hapus Riwayat Chat" di ChatFragment (satu tombol,
 * konfirmasi, lalu bersih total).
 */

if ($_SERVER['REQUEST_METHOD'] !== 'DELETE') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

$stmt = $pdo->prepare('DELETE FROM chat_messages WHERE user_id = ?');
$stmt->execute([$user_id]);
$deleted = $stmt->rowCount();

json_response([
    'message' => 'Riwayat chat berhasil dihapus',
    'deleted' => $deleted,
], 200);
