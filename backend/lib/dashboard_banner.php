<?php
/**
 * dashboard_banner.php - setara dashboard_banner.py. Banner rekomendasi
 * di Home Dashboard berdasarkan persentase konsumsi hari ini vs batas harian.
 *
 * Tier: <60% aman | 60-99% mendekati | >=100% melebihi.
 * Kalau lebih dari satu nutrisi masuk tier mendekati/melebihi, banner
 * menyebutkan SEMUA nutrisi itu, bukan cuma yang paling tinggi.
 */

const DASHBOARD_BANNER_NUTRIENT_LABEL_ID = [
    'gula_g' => 'Gula',
    'garam_g' => 'Garam',
    'lemak_g' => 'Lemak',
];

const DASHBOARD_BANNER_MENDEKATI_THRESHOLD = 60.0;
const DASHBOARD_BANNER_MELEBIHI_THRESHOLD = 100.0;

function _dashboard_banner_tier_for(float $percent): ?string {
    if ($percent >= DASHBOARD_BANNER_MELEBIHI_THRESHOLD) return 'melebihi';
    if ($percent >= DASHBOARD_BANNER_MENDEKATI_THRESHOLD) return 'mendekati';
    return null;
}

function _dashboard_banner_format_items(array $items): string {
    $labels = array_map(function ($i) {
        return DASHBOARD_BANNER_NUTRIENT_LABEL_ID[$i['nutrient']] . ' (' . round($i['percent']) . '%)';
    }, $items);
    if (count($labels) === 1) return $labels[0];
    $last = array_pop($labels);
    return implode(', ', $labels) . ' dan ' . $last;
}

/**
 * build_dashboard_banner() - setara build_dashboard_banner() di
 * dashboard_banner.py. Return null kalau semua nutrisi aman (<60%).
 */
function build_dashboard_banner(array $percentage): ?array {
    $items = [];
    foreach ($percentage as $key => $percent) {
        $tier = _dashboard_banner_tier_for($percent);
        if ($tier !== null) {
            $items[] = ['nutrient' => $key, 'percent' => round($percent, 1), 'tier' => $tier];
        }
    }

    if (empty($items)) {
        return null;
    }

    usort($items, fn($a, $b) => $b['percent'] <=> $a['percent']);

    $melebihi_items = array_values(array_filter($items, fn($i) => $i['tier'] === 'melebihi'));
    $mendekati_items = array_values(array_filter($items, fn($i) => $i['tier'] === 'mendekati'));

    $message_parts = [];
    if (!empty($melebihi_items)) {
        $message_parts[] = 'Konsumsi ' . _dashboard_banner_format_items($melebihi_items) . ' anda sudah MELEBIHI batas konsumsi harian.';
    }
    if (!empty($mendekati_items)) {
        $message_parts[] = 'Konsumsi ' . _dashboard_banner_format_items($mendekati_items) . ' sudah mendekati batas konsumsi harian.';
    }

    $all_labels = array_map(fn($i) => DASHBOARD_BANNER_NUTRIENT_LABEL_ID[$i['nutrient']], $items);
    if (count($all_labels) === 1) {
        $joined = $all_labels[0];
    } else {
        $last = array_pop($all_labels);
        $joined = implode(', ', $all_labels) . ' dan ' . $last;
    }
    $message_parts[] = "Disarankan mengurangi konsumsi {$joined} untuk sisa hari ini.";

    return [
        'items' => $items,
        'worst_tier' => !empty($melebihi_items) ? 'melebihi' : 'mendekati',
        'message' => implode(' ', $message_parts),
    ];
}
