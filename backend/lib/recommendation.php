<?php
/**
 * recommendation.php - setara recommendation.py. Rekomendasi generik
 * berbasis grade & nutrisi paling bermasalah dari satu item makanan.
 */

// Key lemak sekarang tergantung sumber aturan (lihat lib/nutrilevel.php):
// 'lemak_jenuh_g' untuk nonkemasan (Kepmenkes), 'lemak_total_g' untuk
// kemasan (BPOM) - keduanya dipetakan ke label & saran yang sama karena
// pesannya berlaku umum untuk keduanya.
const RECOMMENDATION_NUTRIENT_LABEL_ID = [
    'gula_g' => 'gula',
    'garam_g' => 'garam',
    'lemak_jenuh_g' => 'lemak jenuh',
    'lemak_total_g' => 'lemak',
];

const RECOMMENDATION_SUGGESTION_BY_NUTRIENT = [
    'gula_g' => 'Pertimbangkan kurangi porsi atau pilih menu dengan gula lebih rendah.',
    'garam_g' => 'Disarankan tidak mengonsumsi lebih dari 1 sajian per hari.',
    'lemak_jenuh_g' => 'Pertimbangkan menu pendamping yang tinggi protein dan rendah lemak jenuh.',
    'lemak_total_g' => 'Pertimbangkan menu pendamping yang tinggi protein dan rendah lemak.',
];

/** build_recommendation() - setara build_recommendation() di recommendation.py */
function build_recommendation(array $nutri_level_result): string {
    $grade = $nutri_level_result['grade'];
    $worst_key = $nutri_level_result['worst_nutrient'];
    $worst_detail = $nutri_level_result['detail'][$worst_key];
    $worst_label = RECOMMENDATION_NUTRIENT_LABEL_ID[$worst_key];

    if ($grade === 'A' || $grade === 'B') {
        return 'Status GGL: Aman. Estimasi kandungan gula, garam, dan lemak dari makanan ini masih dalam batas wajar.';
    }

    $suggestion = RECOMMENDATION_SUGGESTION_BY_NUTRIENT[$worst_key];
    $severity = $grade === 'C' ? 'cukup tinggi' : 'tinggi';

    return "Kandungan {$worst_label} pada makanan ini {$severity} ({$worst_detail['value_g']} g per sajian). {$suggestion}";
}
