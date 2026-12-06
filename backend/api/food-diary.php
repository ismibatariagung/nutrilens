<?php
require_once __DIR__ . '/../db.php';
require_once __DIR__ . '/../jwt.php';
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/timeutils.php';

// PENTING - MIGRASI DB MANUAL DIPERLUKAN sebelum kode di bawah jalan tanpa
// error (kolom belum ada = INSERT/SELECT * akan gagal/null diam-diam
// tergantung driver). Jalankan sekali di database kamu:
//   ALTER TABLE food_diary ADD COLUMN highest_nutrient VARCHAR(64) NULL;
// (Sama seperti waktu nolom `worst_nutrient`/`model_source` ditambahkan
// sebelumnya - tidak ada file migrasi terpusat di repo ini, jadi harus
// dijalankan manual.)

$user_id = require_auth();
$pdo = get_db();
$method = $_SERVER['REQUEST_METHOD'];

function _food_diary_to_dict(array $e): array {
    return [
        'id' => (int) $e['id'],
        'food_name' => $e['food_name'],
        'type' => $e['type'],
        'gula_g' => (float) $e['gula_g'],
        'garam_g' => (float) $e['garam_g'],
        'lemak_g' => (float) $e['lemak_g'],
        'nutri_level' => $e['nutri_level'],
        'image_base64' => $e['image_base64'],
        'scanned_at' => to_iso($e['scanned_at']),
        // Rincian per-menu (nasi, ikan, dst) untuk mode non-kemasan - null
        // kalau tidak ada (mis. entri kemasan, atau entri lama sebelum
        // kolom items_json ditambahkan). Disimpan sebagai JSON text di DB,
        // di-decode balik jadi array di sini supaya Android tinggal terima
        // sebagai List<FoodDiaryItemDto> apa adanya.
        'items' => isset($e['items_json']) && $e['items_json'] !== null
            ? json_decode($e['items_json'], true)
            : null,
        // "on_device" | "gemini" | null (null untuk entri lama sebelum
        // kolom ini ada, atau kalau Android tidak mengirimkannya).
        'model_source' => $e['model_source'] ?? null,
        'worst_nutrient' => $e['worst_nutrient'] ?? null,
        // Nutrisi ber-level TERTINGGI - KHUSUS relevan untuk kemasan (BPOM
        // ambil level TERENDAH sebagai grade, jadi worst_nutrient di atas
        // adalah yang "menyelamatkan" grade, bukan yang bermasalah - lihat
        // NutriLevelExplainer.explainPackaged() di Android). null untuk
        // entri lama sebelum kolom ini ada, atau untuk entri nonkemasan
        // (tidak dipakai/dikirim Android untuk mode itu).
        'highest_nutrient' => $e['highest_nutrient'] ?? null,
    ];
}

// Key nutrisi yang SAH sebagai token worst_nutrient/highest_nutrient -
// HARUS disamakan dengan key di lib/nutrilevel.php (NUTRILEVEL_RULES).
// "lemak_g" dipertahankan di whitelist demi kompatibilitas mundur (klien
// Android versi lama, sebelum revisi dual-source, mengirim ini) - server
// TIDAK PERNAH mengirim "lemak_g" lagi sejak revisi ini, cuma masih
// diterima kalau ada yang kirim.
const FOOD_DIARY_VALID_NUTRIENT_TOKENS = ['gula_g', 'garam_g', 'lemak_g', 'lemak_jenuh_g', 'lemak_total_g'];

function _food_diary_sanitize_nutrient_tokens(?string $raw): ?string {
    $tokens = array_filter(
        explode(',', $raw ?? ''),
        fn($t) => in_array($t, FOOD_DIARY_VALID_NUTRIENT_TOKENS, true)
    );
    return !empty($tokens) ? implode(',', $tokens) : null;
}

if ($method === 'POST') {
    $data = get_json_body();

    $food_name = trim($data['food_name'] ?? '');
    $food_type = $data['type'] ?? null;

    if (!$food_name) {
        json_response(['error' => 'food_name wajib diisi'], 400);
    }
    if (!in_array($food_type, ['packaged', 'non_packaged'], true)) {
        json_response(['error' => "type harus 'packaged' atau 'non_packaged'"], 400);
    }

    if (!is_numeric($data['gula_g'] ?? 0) || !is_numeric($data['garam_g'] ?? 0) || !is_numeric($data['lemak_g'] ?? 0)) {
        json_response(['error' => 'gula_g, garam_g, lemak_g harus berupa angka'], 400);
    }

    // Rincian per-menu (nasi, ikan, dst) - HANYA relevan & disimpan untuk
    // type=non_packaged. Divalidasi ringan (tiap item wajib punya
    // name/gula_g/garam_g/lemak_g) supaya data yang salah bentuk tidak ikut
    // tersimpan sebagai JSON acak - kalau tidak valid, cukup diabaikan
    // (bukan error 400) supaya request tetap bisa lanjut simpan entri utama.
    $items_json = null;
    if ($food_type === 'non_packaged' && isset($data['items']) && is_array($data['items'])) {
        $valid_items = [];
        foreach ($data['items'] as $item) {
            if (
                is_array($item)
                && isset($item['name'])
                && is_numeric($item['gula_g'] ?? null)
                && is_numeric($item['garam_g'] ?? null)
                && is_numeric($item['lemak_g'] ?? null)
            ) {
                $valid_items[] = [
                    'name' => (string) $item['name'],
                    'gula_g' => (float) $item['gula_g'],
                    'garam_g' => (float) $item['garam_g'],
                    'lemak_g' => (float) $item['lemak_g'],
                ];
            }
        }
        if (!empty($valid_items)) {
            $items_json = json_encode($valid_items);
        }
    }

    // scanned_at DIISI EKSPLISIT pakai gmdate() (dijamin UTC), BUKAN
    // mengandalkan DEFAULT CURRENT_TIMESTAMP dari schema - itu ikut zona
    // waktu SERVER MYSQL kamu (belum tentu UTC, tergantung setting hosting),
    // padahal seluruh perhitungan "hari ini"/pengelompokan waktu di
    // timeutils.php ASUMSI kolom ini UTC. Kalau MySQL-nya bukan UTC, hasil
    // pengelompokan Food Diary per hari/tanggal jadi geser dari jam
    // sebenarnya - inilah kemungkinan penyebab "waktu tidak sesuai".
    // "on_device" | "gemini" - dari ScanResultFragment.kt (modelSource).
    // Divalidasi longgar (whitelist) - nilai di luar itu disimpan sebagai
    // null, bukan bikin request gagal, supaya field baru ini tidak
    // memecahkan kompatibilitas dengan versi Android yang belum kirim ini.
    $model_source = in_array($data['model_source'] ?? null, ['on_device', 'gemini'], true)
        ? $data['model_source']
        : null;

    // "gula_g" | "garam_g" | "lemak_jenuh_g" | "lemak_total_g", BISA LEBIH
    // DARI SATU dipisah koma (mis. "gula_g,lemak_total_g" - kalau 2
    // nutrisi seri di level yang menentukan grade) - dari
    // ScanResultFragment.kt (finalWorstNutrients, joinToString(",")).
    $worst_nutrient = _food_diary_sanitize_nutrient_tokens($data['worst_nutrient'] ?? null);

    // Nutrisi ber-level TERTINGGI - dari finalHighestNutrients di Android,
    // cuma relevan/dikirim untuk kemasan (lihat catatan di
    // _food_diary_to_dict di atas). Boleh kosong/tidak dikirim sama sekali
    // (mis. dari mode nonkemasan, atau versi Android sebelum field ini ada).
    $highest_nutrient = _food_diary_sanitize_nutrient_tokens($data['highest_nutrient'] ?? null);

    $stmt = $pdo->prepare(
        'INSERT INTO food_diary (user_id, food_name, type, gula_g, garam_g, lemak_g, nutri_level, image_base64, items_json, scanned_at, model_source, worst_nutrient, highest_nutrient)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)'
    );
    $stmt->execute([
        $user_id,
        $food_name,
        $food_type,
        (float) ($data['gula_g'] ?? 0),
        (float) ($data['garam_g'] ?? 0),
        (float) ($data['lemak_g'] ?? 0),
        $data['nutri_level'] ?? null,
        $data['image_base64'] ?? null,
        $items_json,
        gmdate('Y-m-d H:i:s'),
        $model_source,
        $worst_nutrient,
        $highest_nutrient,
    ]);
    $id = (int) $pdo->lastInsertId();

    $stmt = $pdo->prepare('SELECT * FROM food_diary WHERE id = ?');
    $stmt->execute([$id]);
    $entry = $stmt->fetch();

    json_response(['message' => 'Tersimpan ke Food Diary', 'entry' => _food_diary_to_dict($entry)], 201);
}

if ($method === 'GET') {
    $date_str = $_GET['date'] ?? null;

    $sql = 'SELECT * FROM food_diary WHERE user_id = ?';
    $params = [$user_id];

    if ($date_str) {
        if (!preg_match('/^\d{4}-\d{2}-\d{2}$/', $date_str)) {
            json_response(['error' => 'Format date harus yyyy-MM-dd'], 400);
        }
        [$start, $end] = local_day_bounds_utc($date_str);
        $sql .= ' AND scanned_at BETWEEN ? AND ?';
        $params[] = $start;
        $params[] = $end;
    }

    $sql .= ' ORDER BY scanned_at DESC';
    $stmt = $pdo->prepare($sql);
    $stmt->execute($params);
    $entries = array_map('_food_diary_to_dict', $stmt->fetchAll());

    json_response(['entries' => $entries], 200);
}

json_response(['error' => 'Method not allowed'], 405);