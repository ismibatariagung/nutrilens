<?php
require_once __DIR__ . '/config.php';
require_once __DIR__ . '/response.php';

/**
 * jwt.php - implementasi JWT (HS256) manual, tanpa Composer/library
 * eksternal. Setara dengan jwt_utils.py di backend Python lama.
 */

function _b64url_encode(string $data): string {
    return rtrim(strtr(base64_encode($data), '+/', '-_'), '=');
}

function _b64url_decode(string $data): string {
    $pad = strlen($data) % 4;
    if ($pad) {
        $data .= str_repeat('=', 4 - $pad);
    }
    return base64_decode(strtr($data, '-_', '+/'));
}

/** generate_token() - setara generate_token() di jwt_utils.py */
function generate_token(int $user_id): string {
    $header = ['typ' => 'JWT', 'alg' => 'HS256'];
    $payload = [
        'user_id' => $user_id,
        'iat' => time(),
        'exp' => time() + (JWT_EXP_DAYS * 86400),
    ];

    $segments = [
        _b64url_encode(json_encode($header)),
        _b64url_encode(json_encode($payload)),
    ];
    $signing_input = implode('.', $segments);
    $signature = hash_hmac('sha256', $signing_input, JWT_SECRET, true);
    $segments[] = _b64url_encode($signature);

    return implode('.', $segments);
}

/**
 * decode_token() - verifikasi signature + expiry.
 * Return payload (array) kalau valid, atau null kalau tidak valid/kedaluwarsa.
 */
function decode_token(string $token): ?array {
    $parts = explode('.', $token);
    if (count($parts) !== 3) {
        return null;
    }
    [$header64, $payload64, $sig64] = $parts;

    $signing_input = $header64 . '.' . $payload64;
    $expected_sig = _b64url_encode(hash_hmac('sha256', $signing_input, JWT_SECRET, true));

    // hash_equals() - perbandingan tahan timing-attack, jangan pakai === biasa.
    if (!hash_equals($expected_sig, $sig64)) {
        return null;
    }

    $payload = json_decode(_b64url_decode($payload64), true);
    if (!is_array($payload)) {
        return null;
    }
    if (isset($payload['exp']) && time() > $payload['exp']) {
        return null; // token kedaluwarsa
    }
    return $payload;
}

/**
 * require_auth() - setara decorator @token_required di jwt_utils.py.
 * Panggil di awal endpoint yang butuh login. Return user_id (int) kalau
 * valid, atau langsung kirim response 401 dan hentikan eksekusi kalau tidak.
 */
function require_auth(): int {
    $headers = function_exists('getallheaders') ? getallheaders() : [];
    // Fallback untuk server yang tidak punya getallheaders() (beberapa
    // konfigurasi PHP-FPM/CGI) - Authorization kadang masuk sebagai
    // $_SERVER['HTTP_AUTHORIZATION'] atau REDIRECT_HTTP_AUTHORIZATION.
    $auth = $headers['Authorization'] ?? $headers['authorization']
        ?? $_SERVER['HTTP_AUTHORIZATION'] ?? $_SERVER['REDIRECT_HTTP_AUTHORIZATION'] ?? '';

    if (strpos($auth, 'Bearer ') !== 0) {
        json_response(['error' => 'Token tidak ditemukan. Sertakan header Authorization: Bearer <token>'], 401);
    }

    $token = substr($auth, 7);
    $payload = decode_token($token);
    if ($payload === null) {
        json_response(['error' => 'Token tidak valid atau sudah kedaluwarsa, silakan login kembali'], 401);
    }

    return (int) $payload['user_id'];
}
