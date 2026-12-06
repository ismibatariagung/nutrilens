<?php
require_once __DIR__ . '/../../db.php';
require_once __DIR__ . '/../../jwt.php';
require_once __DIR__ . '/../../response.php';

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    json_response(['error' => 'Method not allowed'], 405);
}

$data = get_json_body();
$name = trim($data['name'] ?? '');
$email = strtolower(trim($data['email'] ?? ''));
$password = $data['password'] ?? '';

if (!$name || !$email || !$password) {
    json_response(['error' => 'name, email, dan password wajib diisi'], 400);
}
if (strlen($password) < 6) {
    json_response(['error' => 'Password minimal 6 karakter'], 400);
}

$pdo = get_db();

$stmt = $pdo->prepare('SELECT id FROM users WHERE email = ?');
$stmt->execute([$email]);
if ($stmt->fetch()) {
    json_response(['error' => 'Email sudah terdaftar'], 409);
}

// password_hash() default (bcrypt) - setara werkzeug.generate_password_hash
// dari sisi keamanan, tapi format hash-nya BEDA. Ini backend baru, jadi
// tidak masalah; kalau ada user lama di database SQLite versi Python,
// mereka perlu daftar ulang (hash lama tidak kompatibel).
$hash = password_hash($password, PASSWORD_DEFAULT);

$stmt = $pdo->prepare('INSERT INTO users (name, email, password_hash) VALUES (?, ?, ?)');
$stmt->execute([$name, $email, $hash]);
$user_id = (int) $pdo->lastInsertId();

$token = generate_token($user_id);

$stmt = $pdo->prepare('SELECT id, name, email, photo_base64, created_at FROM users WHERE id = ?');
$stmt->execute([$user_id]);
$user = $stmt->fetch();

json_response([
    'message' => 'Registrasi berhasil',
    'token' => $token,
    'user' => [
        'id' => $user['id'],
        'name' => $user['name'],
        'email' => $user['email'],
        'photo_base64' => $user['photo_base64'],
        'created_at' => to_iso($user['created_at']),
    ],
], 201);
