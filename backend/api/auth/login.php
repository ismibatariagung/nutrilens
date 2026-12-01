<?php
require_once __DIR__ . '/../../db.php';
require_once __DIR__ . '/../../jwt.php';
require_once __DIR__ . '/../../response.php';

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    json_response(['error' => 'Method not allowed'], 405);
}

$data = get_json_body();
$email = strtolower(trim($data['email'] ?? ''));
$password = $data['password'] ?? '';

if (!$email || !$password) {
    json_response(['error' => 'email dan password wajib diisi'], 400);
}

$pdo = get_db();
$stmt = $pdo->prepare('SELECT * FROM users WHERE email = ?');
$stmt->execute([$email]);
$user = $stmt->fetch();

if (!$user || !password_verify($password, $user['password_hash'])) {
    json_response(['error' => 'Email atau password salah'], 401);
}

$token = generate_token((int) $user['id']);

json_response([
    'message' => 'Login berhasil',
    'token' => $token,
    'user' => [
        'id' => $user['id'],
        'name' => $user['name'],
        'email' => $user['email'],
        'photo_base64' => $user['photo_base64'],
        'created_at' => to_iso($user['created_at']),
    ],
], 200);
