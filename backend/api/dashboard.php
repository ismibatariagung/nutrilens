<?php
require_once __DIR__ . '/../db.php';
require_once __DIR__ . '/../jwt.php';
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/timeutils.php';
require_once __DIR__ . '/../lib/daily_limit.php';
require_once __DIR__ . '/../lib/dashboard_banner.php';

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

// "Hari ini" menurut kalender WITA, bukan UTC (lihat catatan di timeutils.php).
$today = today_local();
[$start, $end] = local_day_bounds_utc($today);

$stmt = $pdo->prepare(
    'SELECT * FROM food_diary WHERE user_id = ? AND scanned_at BETWEEN ? AND ? ORDER BY scanned_at DESC'
);
$stmt->execute([$user_id, $start, $end]);
$entries = $stmt->fetchAll();

$consumed = ['gula_g' => 0.0, 'garam_g' => 0.0, 'lemak_g' => 0.0];
foreach ($entries as $e) {
    $consumed['gula_g'] += (float) $e['gula_g'];
    $consumed['garam_g'] += (float) $e['garam_g'];
    $consumed['lemak_g'] += (float) $e['lemak_g'];
}
foreach ($consumed as $k => $v) {
    $consumed[$k] = round($v, 2);
}

$limit_full = get_daily_limit($pdo, $user_id);
$limit = ['gula_g' => $limit_full['gula_g'], 'garam_g' => $limit_full['garam_g'], 'lemak_g' => $limit_full['lemak_g']];

$percentage = [];
foreach (['gula_g', 'garam_g', 'lemak_g'] as $key) {
    $percentage[$key] = $limit[$key] > 0 ? round(($consumed[$key] / $limit[$key]) * 100, 1) : 0.0;
}

$banner = build_dashboard_banner($percentage);

$food_diary_today = array_map(function ($e) {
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
        // Sama seperti food-diary.php & food-diary-history.php - rincian
        // per-menu non-kemasan, null kalau tidak ada.
        'items' => isset($e['items_json']) && $e['items_json'] !== null
            ? json_decode($e['items_json'], true)
            : null,
        'model_source' => $e['model_source'] ?? null,
        'worst_nutrient' => $e['worst_nutrient'] ?? null,
        // Field ini sempat KETINGGALAN di sini padahal sudah ditambahkan
        // di food-diary.php & food-diary-history.php - itu sebabnya Food
        // Diary di Home (endpoint ini) beda hasil penjelasan levelnya
        // dengan Riwayat (endpoint food-diary-history.php), walau row DB
        // yang dibaca SAMA PERSIS. Lihat NutriLevelExplainer.explainPackaged()
        // di Android untuk kenapa field ini dibutuhkan.
        'highest_nutrient' => $e['highest_nutrient'] ?? null,
    ];
}, $entries);

json_response([
    'daily_limit' => $limit,
    'consumed_today' => $consumed,
    'percentage' => $percentage,
    'banner' => $banner,
    'bmi' => $limit_full['bmi'],
    'health_warnings' => $limit_full['warnings'],
    'health_recommendations' => $limit_full['recommendations'],
    'food_diary_today' => $food_diary_today,
], 200);