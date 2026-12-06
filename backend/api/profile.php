<?php
require_once __DIR__ . '/../db.php';
require_once __DIR__ . '/../jwt.php';
require_once __DIR__ . '/../response.php';

$user_id = require_auth();
$pdo = get_db();
$method = $_SERVER['REQUEST_METHOD'];

function _profile_fetch(PDO $pdo, int $user_id): ?array {
    $stmt = $pdo->prepare('SELECT * FROM health_profile WHERE user_id = ?');
    $stmt->execute([$user_id]);
    return $stmt->fetch() ?: null;
}

function _profile_to_dict(?array $p): ?array {
    if (!$p) return null;
    return [
        'height_cm' => $p['height_cm'] !== null ? (float) $p['height_cm'] : null,
        'weight_kg' => $p['weight_kg'] !== null ? (float) $p['weight_kg'] : null,
        'birth_date' => $p['birth_date'],
        'gender' => $p['gender'],
        'has_diabetes' => (bool) $p['has_diabetes'],
        'has_hipertensi' => (bool) $p['has_hipertensi'],
        'has_kolesterol_tinggi' => (bool) $p['has_kolesterol_tinggi'],
        'has_penyakit_jantung' => (bool) $p['has_penyakit_jantung'],
    ];
}

// ================= GET =================
if ($method === 'GET') {
    $stmt = $pdo->prepare('SELECT id, name, email, photo_base64, created_at FROM users WHERE id = ?');
    $stmt->execute([$user_id]);
    $user = $stmt->fetch();
    if (!$user) {
        json_response(['error' => 'User tidak ditemukan'], 404);
    }
    $user['created_at'] = to_iso($user['created_at']);
    $user['health_profile'] = _profile_to_dict(_profile_fetch($pdo, $user_id));
    json_response($user, 200);
}

// ================= POST (create, dipanggil saat Daftar step 2) =================
if ($method === 'POST') {
    $data = get_json_body();

    if (_profile_fetch($pdo, $user_id)) {
        json_response(['error' => 'Profil kesehatan sudah ada, gunakan PUT untuk update'], 409);
    }

    $stmt = $pdo->prepare(
        'INSERT INTO health_profile (user_id, height_cm, weight_kg, birth_date, gender, has_diabetes, has_hipertensi, has_kolesterol_tinggi, has_penyakit_jantung)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)'
    );
    $stmt->execute([
        $user_id,
        $data['height_cm'] ?? null,
        $data['weight_kg'] ?? null,
        !empty($data['birth_date']) ? $data['birth_date'] : null,
        $data['gender'] ?? null,
        !empty($data['has_diabetes']) ? 1 : 0,
        !empty($data['has_hipertensi']) ? 1 : 0,
        !empty($data['has_kolesterol_tinggi']) ? 1 : 0,
        !empty($data['has_penyakit_jantung']) ? 1 : 0,
    ]);

    json_response([
        'message' => 'Profil kesehatan tersimpan',
        'health_profile' => _profile_to_dict(_profile_fetch($pdo, $user_id)),
    ], 201);
}

// ================= PUT (update, atau create kalau belum ada) =================
if ($method === 'PUT') {
    $data = get_json_body();
    $existing = _profile_fetch($pdo, $user_id);

    if (!$existing) {
        $stmt = $pdo->prepare('INSERT INTO health_profile (user_id) VALUES (?)');
        $stmt->execute([$user_id]);
        $existing = _profile_fetch($pdo, $user_id);
    }

    // Hanya update field yang benar-benar dikirim (setara `if "x" in data` di Python),
    // bukan field yang tidak ada di body - supaya update partial tidak menimpa nilai lain jadi null.
    $fields = [
        'height_cm' => $data['height_cm'] ?? null,
        'weight_kg' => $data['weight_kg'] ?? null,
        'birth_date' => !empty($data['birth_date']) ? $data['birth_date'] : null,
        'gender' => $data['gender'] ?? null,
        'has_diabetes' => isset($data['has_diabetes']) ? (!empty($data['has_diabetes']) ? 1 : 0) : (int) $existing['has_diabetes'],
        'has_hipertensi' => isset($data['has_hipertensi']) ? (!empty($data['has_hipertensi']) ? 1 : 0) : (int) $existing['has_hipertensi'],
        'has_kolesterol_tinggi' => isset($data['has_kolesterol_tinggi']) ? (!empty($data['has_kolesterol_tinggi']) ? 1 : 0) : (int) $existing['has_kolesterol_tinggi'],
        'has_penyakit_jantung' => isset($data['has_penyakit_jantung']) ? (!empty($data['has_penyakit_jantung']) ? 1 : 0) : (int) $existing['has_penyakit_jantung'],
    ];
    // Field yang tidak dikirim di body tetap pakai nilai lama untuk height_cm/weight_kg/birth_date/gender
    foreach (['height_cm', 'weight_kg', 'birth_date', 'gender'] as $k) {
        if (!array_key_exists($k, $data)) {
            $fields[$k] = $existing[$k];
        }
    }

    $stmt = $pdo->prepare(
        'UPDATE health_profile SET height_cm=?, weight_kg=?, birth_date=?, gender=?, has_diabetes=?, has_hipertensi=?, has_kolesterol_tinggi=?, has_penyakit_jantung=? WHERE user_id=?'
    );
    $stmt->execute([
        $fields['height_cm'], $fields['weight_kg'], $fields['birth_date'], $fields['gender'],
        $fields['has_diabetes'], $fields['has_hipertensi'], $fields['has_kolesterol_tinggi'], $fields['has_penyakit_jantung'],
        $user_id,
    ]);

    // Foto profil disimpan di users (identitas akun), bukan health_profile.
    if (array_key_exists('photo_base64', $data)) {
        $stmt = $pdo->prepare('UPDATE users SET photo_base64 = ? WHERE id = ?');
        $stmt->execute([$data['photo_base64'], $user_id]);
    }

    json_response([
        'message' => 'Profil diperbarui',
        'health_profile' => _profile_to_dict(_profile_fetch($pdo, $user_id)),
    ], 200);
}

json_response(['error' => 'Method not allowed'], 405);
