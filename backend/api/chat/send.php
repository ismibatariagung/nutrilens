<?php
require_once __DIR__ . '/../../db.php';
require_once __DIR__ . '/../../jwt.php';
require_once __DIR__ . '/../../response.php';
require_once __DIR__ . '/../../lib/chat_context.php';
require_once __DIR__ . '/../../lib/gemini_chat.php';

/**
 * api/chat/send.php - kirim satu pesan chat, terima satu balasan
 * assistant (SINKRON - tidak ada streaming, sama seperti gaya endpoint
 * lain di backend ini).
 *
 * Dua bentuk request:
 * 1. multipart/form-data dengan field "message" (opsional) + file "image"
 *    (opsional, foto yang di-upload dari chat) - minimal salah satu harus
 *    ada.
 * 2. application/json dengan {"message": "..."} - teks saja, tanpa foto
 *    (lebih ringan untuk chat teks biasa).
 *
 * Kalau ada foto: TIDAK menjalankan pipeline scan penuh di sini (itu tetap
 * tugas api/packaged-scan.php / api/nonpackaged-scan.php yang sudah ada,
 * dipanggil dari ScanResultFragment di Android) - endpoint ini cuma minta
 * Gemini KLASIFIKASI CEPAT jenis fotonya, lalu balas dengan caption +
 * suggested_scan_mode supaya Android bisa menampilkan chip "Buka sebagai
 * hasil scan Kemasan/Non-Kemasan" yang membuka ScanResultFragment yang
 * SAMA PERSIS dengan yang dipakai alur Scan biasa.
 */

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

@set_time_limit(90);
@ini_set('memory_limit', '256M');

function _chat_detect_mime(string $tmp_path, string $original_name, string $browser_mime): string {
    if (class_exists('finfo')) {
        $finfo = new finfo(FILEINFO_MIME_TYPE);
        $detected = $finfo->file($tmp_path);
        if ($detected) return $detected;
    }
    if (function_exists('mime_content_type')) {
        $detected = @mime_content_type($tmp_path);
        if ($detected) return $detected;
    }
    if ($browser_mime && strpos($browser_mime, 'image/') === 0) {
        return $browser_mime;
    }
    $ext = strtolower(pathinfo($original_name, PATHINFO_EXTENSION));
    $map = ['jpg' => 'image/jpeg', 'jpeg' => 'image/jpeg', 'png' => 'image/png', 'webp' => 'image/webp', 'heic' => 'image/heic'];
    return $map[$ext] ?? 'image/jpeg';
}

function _chat_message_to_dict(array $m): array {
    return [
        'id' => (int) $m['id'],
        'role' => $m['role'],
        'message_text' => $m['message_text'],
        'image_base64' => $m['image_base64'],
        'suggested_scan_mode' => $m['suggested_scan_mode'],
        'created_at' => to_iso($m['created_at']),
    ];
}

function _chat_insert(PDO $pdo, int $user_id, string $role, ?string $text, ?string $image_base64, ?string $suggested_mode): array {
    $stmt = $pdo->prepare(
        'INSERT INTO chat_messages (user_id, role, message_text, image_base64, suggested_scan_mode, created_at) VALUES (?, ?, ?, ?, ?, ?)'
    );
    $stmt->execute([$user_id, $role, $text, $image_base64, $suggested_mode, gmdate('Y-m-d H:i:s')]);
    $id = (int) $pdo->lastInsertId();
    $stmt = $pdo->prepare('SELECT * FROM chat_messages WHERE id = ?');
    $stmt->execute([$id]);
    return $stmt->fetch();
}

// ---- Ambil pesan (teks + foto opsional) dari salah satu bentuk request ----
$message = trim($_POST['message'] ?? '');
$image_base64 = null;
$mime_type = 'image/jpeg';

if (isset($_FILES['image']) && $_FILES['image']['error'] === UPLOAD_ERR_OK) {
    $file = $_FILES['image'];
    $image_data = file_get_contents($file['tmp_name']);
    if ($image_data !== false) {
        $mime_type = _chat_detect_mime($file['tmp_name'], $file['name'], $file['type']);
        $image_base64 = base64_encode($image_data);
    }
} elseif (empty($_POST) && $message === '') {
    // Tidak ada $_FILES/$_POST sama sekali -> kemungkinan body JSON polos.
    $json = get_json_body();
    $message = trim($json['message'] ?? '');
}

if ($message === '' && $image_base64 === null) {
    json_response(['error' => 'Pesan atau foto wajib diisi.'], 400);
}

// ---- Simpan pesan pengguna ----
$user_row = _chat_insert($pdo, $user_id, 'user', $message !== '' ? $message : null, $image_base64, null);

// ---- Bangun balasan assistant ----
if ($image_base64 !== null) {
    $classification = gemini_classify_chat_image($image_base64, $mime_type);

    if (!$classification['ok']) {
        $assistant_text = 'Maaf, aku belum berhasil memeriksa foto ini (' . $classification['error'] . '). Coba kirim ulang foto yang lebih jelas ya.';
        $suggested_mode = null;
    } elseif ($classification['type'] === 'unknown') {
        $assistant_text = $classification['caption'] . ' Foto ini sepertinya bukan label kemasan atau piring makanan - coba foto ulang label gizi atau makananmu ya.';
        $suggested_mode = null;
    } else {
        $mode_label = $classification['type'] === 'packaged' ? 'Kemasan' : 'Non-Kemasan';
        $assistant_text = $classification['caption'] . " Mau aku bukakan sebagai hasil scan {$mode_label}, lengkap dengan estimasi gula/garam/lemaknya?";
        $suggested_mode = $classification['type'];
    }

    $assistant_row = _chat_insert($pdo, $user_id, 'assistant', $assistant_text, null, $suggested_mode);
} else {
    $context = build_user_nutrition_context($pdo, $user_id);

    // Histori percakapan sebelumnya (maks 12 pesan terakhir SEBELUM pesan
    // yang baru saja disimpan) - supaya Gemini punya kesinambungan
    // percakapan, bukan hanya satu pesan lepas.
    $stmt = $pdo->prepare('SELECT role, message_text FROM chat_messages WHERE user_id = ? AND id < ? AND message_text IS NOT NULL ORDER BY id DESC LIMIT 12');
    $stmt->execute([$user_id, $user_row['id']]);
    $history_rows = array_reverse($stmt->fetchAll());
    $history = array_map(fn($r) => ['role' => $r['role'], 'text' => $r['message_text']], $history_rows);

    $reply = gemini_chat_reply($context, $history, $message);
    $assistant_text = $reply['ok']
        ? trim($reply['text'])
        : 'Maaf, aku sedang tidak bisa menjawab (' . $reply['error'] . '). Coba lagi sebentar ya.';

    $assistant_row = _chat_insert($pdo, $user_id, 'assistant', $assistant_text, null, null);
}

json_response([
    'user_message' => _chat_message_to_dict($user_row),
    'assistant_message' => _chat_message_to_dict($assistant_row),
], 201);
