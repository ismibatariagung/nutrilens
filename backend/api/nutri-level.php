<?php
require_once __DIR__ . '/../response.php';
require_once __DIR__ . '/../lib/nutrilevel.php';
require_once __DIR__ . '/../lib/recommendation.php';

// Endpoint ini TIDAK butuh login (pure calculation) - setara nutrilevel_routes.py.
// Dipanggil Android setelah dapat hasil dari pipeline packaged/non-packaged,
// sebelum ditampilkan di layar "Hasil Deteksi Gambar".

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    json_response(['error' => 'Method not allowed'], 405);
}

$data = get_json_body();

$gula_g = is_numeric($data['gula_g'] ?? null) ? (float) $data['gula_g'] : (($data['gula_g'] ?? null) === null ? 0.0 : null);
$garam_g = is_numeric($data['garam_g'] ?? null) ? (float) $data['garam_g'] : (($data['garam_g'] ?? null) === null ? 0.0 : null);
$lemak_g = is_numeric($data['lemak_g'] ?? null) ? (float) $data['lemak_g'] : (($data['lemak_g'] ?? null) === null ? 0.0 : null);

if ($gula_g === null || $garam_g === null || $lemak_g === null) {
    json_response(['error' => 'gula_g, garam_g, lemak_g harus berupa angka'], 400);
}

$is_normalized_100ml = !empty($data['is_normalized_100ml']);

// "sumber" WAJIB dikirim Android: "kemasan" (aturan BPOM No. 10/2026,
// lemak TOTAL) atau "nonkemasan" (aturan Kepmenkes 301/2026, lemak
// JENUH) - lihat lib/nutrilevel.php. Tidak ada default diam-diam supaya
// kesalahan kirim ketahuan sejak dini, bukan silently pakai aturan salah.
$sumber = is_string($data['sumber'] ?? null) ? $data['sumber'] : null;
if (!in_array($sumber, [NUTRILEVEL_SOURCE_KEMASAN, NUTRILEVEL_SOURCE_NONKEMASAN], true)) {
    json_response([
        'error' => "sumber harus '" . NUTRILEVEL_SOURCE_KEMASAN . "' atau '" . NUTRILEVEL_SOURCE_NONKEMASAN . "'",
    ], 400);
}

$result = compute_nutri_level($gula_g, $garam_g, $lemak_g, $sumber, $is_normalized_100ml);
$result['recommendation'] = build_recommendation($result);

json_response($result, 200);
