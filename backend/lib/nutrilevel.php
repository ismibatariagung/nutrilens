<?php
/**
 * nutrilevel.php - penentuan label Nutri-Level (A/B/C/D) dari kandungan
 * Gula, Garam, Lemak (GGL) PER 100 mL/g.
 *
 * ADA DUA SUMBER ATURAN YANG BERBEDA (per revisi ini):
 *
 * 1. NONKEMASAN (makanan segar/masakan, hasil estimasi TKPI+visi) - pakai
 *    Kepmenkes RI No. HK.01.07/MENKES/301/2026: gula, garam, dan LEMAK
 *    JENUH (bukan lemak total).
 * 2. KEMASAN (hasil parsing tabel Informasi Nilai Gizi) - pakai Peraturan
 *    BPOM No. 10 Tahun 2026 Lampiran V "Persyaratan Pencantuman Nutri-Level
 *    untuk Minuman Siap Konsumsi, Minuman Bentuk Bubuk, dan Konsentrat
 *    Bentuk Cair dan Padat": gula, garam, dan LEMAK TOTAL (bukan lemak
 *    jenuh) - ambang batasnya pun berbeda dari Kepmenkes.
 *
 * Kedua aturan SAMA-SAMA berbasis per 100 mL/g produk siap konsumsi, TAPI
 * ARAH PENGGABUNGAN 3 NUTRISI JADI 1 GRADE AKHIR-NYA TERBALIK:
 *
 * - Kepmenkes 301/2026 (nonkemasan): grade akhir = grade TERBURUK
 *   (tertinggi) di antara gula/garam/lemak jenuh - Tata Cara huruf b:
 *   "...huruf yang sesuai dengan persentase kandungan gula, garam, dan
 *   lemak yang PALING TINGGI di dalamnya."
 * - BPOM 10/2026 (kemasan) Lampiran VI Diktum I.2: grade akhir = grade
 *   TERBAIK (paling rendah/A-paling dekat) di antara ketiganya: "Dalam
 *   hal terdapat level yang berbeda..., maka level yang PALING RENDAH
 *   ditetapkan sebagai level Pangan Olahan." Konsisten dengan Diktum I.4/
 *   I.5 yang menyebut nutrisi ditampilkan berdasar "level yang paling
 *   rendah" di antara yang C/D (atau A/B). Artinya kalau gula B, garam A,
 *   lemak total D -> grade produk KEMASAN = A (bukan D!), sedangkan
 *   makanan NONKEMASAN dengan pola sama akan digrade D. JANGAN disamakan.
 *
 * PENTING: field hasil di bawah masih bernama 'worst_nutrient' untuk
 * alasan kompatibilitas (dipakai luas di recommendation.php & Android),
 * TAPI untuk source 'kemasan' isinya justru nutrisi dengan grade TERBAIK
 * (yang menentukan grade akhir per aturan BPOM), bukan literal "terburuk".
 * Lihat 'combine' di NUTRILEVEL_RULES.
 *
 * Lihat catatan lengkap soal keterbatasan lain (lactose, pemanis tambahan,
 * dst) di docstring nutrilevel.py versi Python - berlaku sama persis di
 * sini, tidak diulang supaya tidak dobel maintenance.
 */

// Sumber aturan yang valid - dipakai sebagai kunci NUTRILEVEL_RULES di
// bawah DAN sebagai nilai parameter $source di compute_nutri_level().
const NUTRILEVEL_SOURCE_NONKEMASAN = 'nonkemasan';
const NUTRILEVEL_SOURCE_KEMASAN = 'kemasan';

/**
 * NUTRILEVEL_RULES - satu entri per sumber aturan. 'thresholds' berisi
 * ambang batas [batas_A_ke_B, batas_B_ke_C, batas_C_ke_D] dalam GRAM per
 * 100 mL/g (garam dikonversi dari mg ke gram, /1000, supaya konsisten
 * dengan gula & lemak - lihat komentar di masing-masing).
 */
const NUTRILEVEL_COMBINE_WORST = 'worst'; // grade akhir = grade tertinggi (Kepmenkes)
const NUTRILEVEL_COMBINE_BEST = 'best';   // grade akhir = grade terendah (BPOM)

const NUTRILEVEL_RULES = [
    // Kepmenkes RI No. HK.01.07/MENKES/301/2026, Lampiran huruf A - untuk
    // makanan non-kemasan (estimasi TKPI). Kolom lemak = LEMAK JENUH.
    NUTRILEVEL_SOURCE_NONKEMASAN => [
        'fat_label' => 'lemak_jenuh_g',
        'combine' => NUTRILEVEL_COMBINE_WORST,
        'thresholds' => [
            'gula_g' => [1.0, 5.0, 10.0],
            'garam_g' => [0.005, 0.12, 0.5], // 5 / 120 / 500 mg
            'lemak_jenuh_g' => [0.7, 1.2, 2.8],
        ],
    ],
    // Peraturan BPOM No. 10 Tahun 2026, Lampiran V - untuk pangan olahan
    // kemasan. Kolom lemak = LEMAK TOTAL, ambang batas BEDA dari Kepmenkes,
    // dan arah penggabungan JUGA TERBALIK (lihat NUTRILEVEL_COMBINE_BEST).
    NUTRILEVEL_SOURCE_KEMASAN => [
        'fat_label' => 'lemak_total_g',
        'combine' => NUTRILEVEL_COMBINE_BEST,
        'thresholds' => [
            'gula_g' => [0.5, 6.0, 12.5],
            'garam_g' => [0.005, 0.12, 0.5], // 5 / 120 / 500 mg (sama dengan Kepmenkes)
            'lemak_total_g' => [0.5, 3.0, 17.0],
        ],
    ],
];

const NUTRILEVEL_GRADE = ['A', 'B', 'C', 'D']; // index 0-3

function _nutrilevel_level_for(float $value_g, array $cutoffs): int {
    $value_g = max($value_g, 0.0);
    $level = 0;
    foreach ($cutoffs as $cutoff) {
        if ($value_g > $cutoff) {
            $level += 1;
        } else {
            break;
        }
    }
    return min($level, 3);
}

/**
 * compute_nutri_level() - hitung grade Nutri-Level A-D.
 *
 * @param float $gula_g Kandungan gula per 100 mL/g (gram).
 * @param float $garam_g Kandungan garam/natrium per 100 mL/g (GRAM, bukan
 *   mg - kalau nilai asal dalam mg, bagi 1000 dulu sebelum panggil fungsi
 *   ini, konsisten dengan konvensi nutrient_parser.php).
 * @param float $lemak_g Kandungan lemak per 100 mL/g (gram) - ARTINYA
 *   BEDA tergantung $source: lemak JENUH untuk 'nonkemasan', lemak TOTAL
 *   untuk 'kemasan'. Lihat NUTRILEVEL_RULES[$source]['fat_label'].
 * @param string $source Salah satu NUTRILEVEL_SOURCE_NONKEMASAN /
 *   NUTRILEVEL_SOURCE_KEMASAN - menentukan set ambang batas mana yang
 *   dipakai. WAJIB diisi eksplisit oleh pemanggil (lihat api/nutri-level.php).
 * @return array{grade: string, worst_nutrient: string, combine: string,
 *   source: string, fat_label: string, is_normalized_100ml: bool,
 *   detail: array}
 */
function compute_nutri_level(
    float $gula_g,
    float $garam_g,
    float $lemak_g,
    string $source,
    bool $is_normalized_100ml = false
): array {
    if (!isset(NUTRILEVEL_RULES[$source])) {
        throw new InvalidArgumentException(
            "source Nutri-Level tidak dikenal: '$source' - harus '" .
            NUTRILEVEL_SOURCE_NONKEMASAN . "' atau '" . NUTRILEVEL_SOURCE_KEMASAN . "'"
        );
    }

    $rule = NUTRILEVEL_RULES[$source];
    $fat_label = $rule['fat_label'];
    $thresholds = $rule['thresholds'];
    $combine = $rule['combine'];

    $values = [
        'gula_g' => $gula_g,
        'garam_g' => $garam_g,
        $fat_label => $lemak_g,
    ];

    $detail = [];
    // Untuk combine='worst' (Kepmenkes): cari level TERTINGGI (paling
    // parah) -> mulai dari -1 supaya level 0 (A) pun bisa "menang" di
    // pembanding pertama. Untuk combine='best' (BPOM): cari level
    // TERENDAH (paling baik) -> mulai dari 4 (di luar rentang 0-3).
    $picked_level = ($combine === NUTRILEVEL_COMBINE_BEST) ? 4 : -1;
    $picked_nutrient = null;

    foreach ($values as $key => $value) {
        $level = _nutrilevel_level_for($value, $thresholds[$key]);
        $detail[$key] = [
            'value_g' => round($value, 3),
            'level' => $level,
            'grade' => NUTRILEVEL_GRADE[$level],
        ];
        $is_new_pick = ($combine === NUTRILEVEL_COMBINE_BEST)
            ? ($level < $picked_level)
            : ($level > $picked_level);
        if ($is_new_pick) {
            $picked_level = $level;
            $picked_nutrient = $key;
        }
    }

    return [
        'grade' => NUTRILEVEL_GRADE[$picked_level],
        // Nama field dipertahankan 'worst_nutrient' demi kompatibilitas
        // (dipakai luas di recommendation.php & Android) - untuk
        // 'kemasan' isinya nutrisi ber-grade TERBAIK (penentu grade akhir
        // BPOM), BUKAN literal "terburuk". Cek 'combine' kalau butuh tahu
        // arah mana yang berlaku.
        'worst_nutrient' => $picked_nutrient,
        'combine' => $combine,
        'source' => $source,
        'fat_label' => $fat_label,
        'is_normalized_100ml' => $is_normalized_100ml,
        'detail' => $detail,
    ];
}