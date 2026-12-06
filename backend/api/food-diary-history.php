<?php
require_once __DIR__ . '/../db.php';
require_once __DIR__ . '/../jwt.php';
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/timeutils.php';

/**
 * food-diary-history.php - setara history.py. History Food Diary,
 * dikelompokkan per tanggal kalender WITA, di-load bertahap N hari per
 * panggilan.
 *
 * Query params: search, range (all|month|week|day), date (yyyy-MM-dd),
 * before (cursor yyyy-MM-dd), days_per_page (default 5)
 */

if ($_SERVER['REQUEST_METHOD'] !== 'GET') {
    json_response(['error' => 'Method not allowed'], 405);
}

$user_id = require_auth();
$pdo = get_db();

function _history_to_dict(array $e): array {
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
        // Sama seperti food-diary.php - rincian per-menu non-kemasan,
        // null kalau tidak ada.
        'items' => isset($e['items_json']) && $e['items_json'] !== null
            ? json_decode($e['items_json'], true)
            : null,
        'model_source' => $e['model_source'] ?? null,
        'worst_nutrient' => $e['worst_nutrient'] ?? null,
        'highest_nutrient' => $e['highest_nutrient'] ?? null,
    ];
}

$search = trim($_GET['search'] ?? '');
$range_param = $_GET['range'] ?? 'all';
$date_str = $_GET['date'] ?? null;
$before_str = $_GET['before'] ?? null;

$days_per_page = isset($_GET['days_per_page']) ? (int) $_GET['days_per_page'] : 5;
$days_per_page = max(1, min($days_per_page, 30));

$single_date = null;
if ($date_str) {
    if (!preg_match('/^\d{4}-\d{2}-\d{2}$/', $date_str)) {
        json_response(['error' => "Format 'date' harus yyyy-MM-dd"], 400);
    }
    $single_date = $date_str;
}

// ---- Bangun query dasar (base_query + apply_range), dipakai 2x persis
// sama seperti versi Python supaya has_more konsisten dengan hasil utama.
function _history_build_where(int $user_id, string $search, string $range_param, ?string $single_date): array {
    $where = ['user_id = ?'];
    $params = [$user_id];

    if ($search !== '') {
        $where[] = 'food_name LIKE ?';
        $params[] = '%' . $search . '%';
    }

    if ($single_date !== null) {
        [$start, $end] = local_day_bounds_utc($single_date);
        $where[] = 'scanned_at BETWEEN ? AND ?';
        $params[] = $start;
        $params[] = $end;
    } elseif ($range_param === 'day') {
        [$start, $end] = local_day_bounds_utc(today_local());
        $where[] = 'scanned_at BETWEEN ? AND ?';
        $params[] = $start;
        $params[] = $end;
    } elseif ($range_param === 'week') {
        $where[] = 'scanned_at >= ?';
        $params[] = gmdate('Y-m-d H:i:s', time() - 7 * 86400);
    } elseif ($range_param === 'month') {
        $where[] = 'scanned_at >= ?';
        $params[] = gmdate('Y-m-d H:i:s', time() - 30 * 86400);
    }
    // "all" -> tidak ada batas bawah tanggal

    return [$where, $params];
}

[$where, $params] = _history_build_where($user_id, $search, $range_param, $single_date);

if ($before_str) {
    if (!preg_match('/^\d{4}-\d{2}-\d{2}$/', $before_str)) {
        json_response(['error' => "Format 'before' harus yyyy-MM-dd"], 400);
    }
    [$before_dt,] = local_day_bounds_utc($before_str);
    $where[] = 'scanned_at < ?';
    $params[] = $before_dt;
}

$sql = 'SELECT * FROM food_diary WHERE ' . implode(' AND ', $where) . ' ORDER BY scanned_at DESC LIMIT 300';
$stmt = $pdo->prepare($sql);
$stmt->execute($params);
$rows = $stmt->fetchAll();

$groups = [];
$current_date = null;
$current_index = -1;
foreach ($rows as $entry) {
    $entry_date = local_date_of($entry['scanned_at']);
    if ($entry_date !== $current_date) {
        if (count($groups) >= $days_per_page) {
            break;
        }
        $current_date = $entry_date;
        $current_index++;
        $groups[$current_index] = ['date' => $entry_date, 'entries' => []];
    }
    $groups[$current_index]['entries'][] = _history_to_dict($entry);
}
$groups = array_values($groups);

$has_more = false;
$next_before = null;
if (!empty($groups)) {
    $next_before = $groups[count($groups) - 1]['date'];
    [$last_dt,] = local_day_bounds_utc($next_before);

    [$where2, $params2] = _history_build_where($user_id, $search, $range_param, $single_date);
    $where2[] = 'scanned_at < ?';
    $params2[] = $last_dt;

    $sql2 = 'SELECT 1 FROM food_diary WHERE ' . implode(' AND ', $where2) . ' LIMIT 1';
    $stmt2 = $pdo->prepare($sql2);
    $stmt2->execute($params2);
    $has_more = (bool) $stmt2->fetch();
}

json_response([
    'groups' => $groups,
    'next_before' => $next_before,
    'has_more' => $has_more,
], 200);