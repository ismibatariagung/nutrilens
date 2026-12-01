<?php
/**
 * nutrient_parser.php - port PERSIS dari nutrient_parser.py (Python).
 * Semua aturan bisnis (prioritas lemak jenuh, konversi natrium->garam,
 * urutan sinonim dari yang paling spesifik) dipertahankan apa adanya -
 * TIDAK diserahkan ke Gemini, supaya kepatuhan Kepmenkes 301/2026 tetap
 * terjamin sama seperti versi yang sudah divalidasi di Python.
 *
 * Input: array baris teks (hasil ekstraksi Gemini, lihat gemini_client.php),
 * bukan lagi hasil PaddleOCR - tapi bentuknya (list of string per baris
 * tabel) sengaja dibuat identik, jadi fungsi-fungsi di bawah ini tidak
 * perlu tahu asal barisnya dari mana.
 */

const SUGAR_SYNONYMS = [
    'gula total',
    'total sugar',
    'gula',
    'sugars',
    'sugar',
];
const FAT_SYNONYMS_SATURATED = ['lemak jenuh', 'saturated fat'];
const FAT_SYNONYMS_TOTAL = ['lemak total', 'total fat', 'lemak', 'fat'];
const FAT_EXCLUDE_IF_CONTAINS = ['jenuh', 'saturated', 'trans'];

const SODIUM_SYNONYMS = ['natrium', 'sodium'];
const SODIUM_TO_SALT_FACTOR = 0.0025; // 2.5 / 1000 -- garam(g) = natrium(mg) * factor

const VALUE_UNIT_REGEX = '/(\d+(?:[.,]\d+)?)\s*(mg|g)\b/i';

function _npm_normalize_number(string $num_str): float {
    $num_str = trim($num_str);
    if (strpos($num_str, ',') !== false && strpos($num_str, '.') !== false) {
        if (strrpos($num_str, ',') > strrpos($num_str, '.')) {
            $num_str = str_replace('.', '', $num_str);
            $num_str = str_replace(',', '.', $num_str);
        } else {
            $num_str = str_replace(',', '', $num_str);
        }
    } else {
        $num_str = str_replace(',', '.', $num_str);
    }
    return (float) $num_str;
}

/** @return array{0: float, 1: float, 2: string}|null [value, original_value, unit] */
function _npm_find_value_in_line(string $line): ?array {
    if (!preg_match(VALUE_UNIT_REGEX, $line, $m)) {
        return null;
    }
    $value = _npm_normalize_number($m[1]);
    $unit = strtolower($m[2]);
    return [$value, $value, $unit];
}

/** @return array{0: float, 1: float, 2: string, 3: int}|null [value, original_value, unit, offset] */
function _npm_find_value_after(string $text): ?array {
    if (!preg_match(VALUE_UNIT_REGEX, $text, $m, PREG_OFFSET_CAPTURE)) {
        return null;
    }
    $value = _npm_normalize_number($m[1][0]);
    $unit = strtolower($m[2][0]);
    return [$value, $value, $unit, $m[0][1]];
}

/** @return array{0: string, 1: float, 2: float, 3: string}|null [kw, value, original_value, unit] */
function _npm_search_keyword_and_value(string $line, array $keywords, array $exclude = []): ?array {
    $line_lower = strtolower($line);
    foreach ($keywords as $kw) { // sudah terurut dari paling spesifik
        $idx = strpos($line_lower, $kw);
        if ($idx === false) {
            continue;
        }
        $remainder = substr($line, $idx + strlen($kw));
        $found = _npm_find_value_after($remainder);
        if ($found === null) {
            continue;
        }
        [$value, $original_value, $unit, $value_offset] = $found;
        $gap_text = strtolower(substr($remainder, 0, $value_offset));
        if ($exclude) {
            foreach ($exclude as $ex) {
                if (strpos($gap_text, $ex) !== false) {
                    continue 2; // kata terlarang di celah -> tolak, coba sinonim lain
                }
            }
        }
        return [$kw, $value, $original_value, $unit];
    }
    return null;
}

function _npm_line_matches_keyword(string $line, array $keywords, array $exclude = []): ?string {
    $line_lower = strtolower($line);
    foreach ($exclude as $ex) {
        if (strpos($line_lower, $ex) !== false) {
            return null;
        }
    }
    foreach ($keywords as $kw) {
        if (strpos($line_lower, $kw) !== false) {
            return $kw;
        }
    }
    return null;
}

function _npm_nutrient_value(string $raw_text, string $matched_keyword, float $value, float $original_value, string $original_unit, bool $is_converted_from_sodium = false, bool $is_saturated_fat = false, bool $is_estimated = false): array {
    return [
        'raw_text' => $raw_text,
        'matched_keyword' => $matched_keyword,
        'value' => $value,
        'original_value' => $original_value,
        'original_unit' => $original_unit,
        'is_converted_from_sodium' => $is_converted_from_sodium,
        'is_saturated_fat' => $is_saturated_fat,
        'is_estimated' => $is_estimated,
    ];
}

function parse_sugar(array $lines): ?array {
    foreach ($lines as $line) {
        $found = _npm_search_keyword_and_value($line, SUGAR_SYNONYMS);
        if ($found === null) {
            continue;
        }
        [$kw, $value, $original_value, $unit] = $found;
        $value_g = $unit === 'mg' ? $value / 1000 : $value;
        return _npm_nutrient_value($line, $kw, $value_g, $original_value, $unit);
    }
    return null;
}

/**
 * parse_fat_saturated() - cari HANYA baris "Lemak Jenuh"/"Saturated Fat".
 * Ini basis RESMI Nutri-Level per Kepmenkes 301/2026 Lampiran poin 7,
 * TIDAK BOLEH tercampur dengan Lemak Total.
 *
 * @return array{raw_text: string, matched_keyword: string, value: float, original_value: float, original_unit: string, is_converted_from_sodium: bool, is_saturated_fat: bool}|null
 */
function parse_fat_saturated(array $lines): ?array {
    foreach ($lines as $line) {
        $found = _npm_search_keyword_and_value($line, FAT_SYNONYMS_SATURATED);
        if ($found === null) {
            continue;
        }
        [$kw, $value, $original_value, $unit] = $found;
        $value_g = $unit === 'mg' ? $value / 1000 : $value;
        return _npm_nutrient_value($line, $kw, $value_g, $original_value, $unit, false, true);
    }
    return null;
}

/**
 * parse_fat_total() - cari HANYA baris "Lemak Total"/"Total Fat" (baris yang
 * mengandung kata "jenuh"/"saturated"/"trans" DIKECUALIKAN lewat
 * FAT_EXCLUDE_IF_CONTAINS, supaya tidak salah tangkap baris Lemak Jenuh/Trans
 * sebagai Lemak Total). Ini basis pengurangan batas harian 67g (lihat
 * daily_limit.php / dashboard.php) - BUKAN basis Nutri-Level.
 *
 * @return array{raw_text: string, matched_keyword: string, value: float, original_value: float, original_unit: string, is_converted_from_sodium: bool, is_saturated_fat: bool}|null
 */
function parse_fat_total(array $lines): ?array {
    foreach ($lines as $line) {
        $found = _npm_search_keyword_and_value($line, FAT_SYNONYMS_TOTAL, FAT_EXCLUDE_IF_CONTAINS);
        if ($found === null) {
            continue;
        }
        [$kw, $value, $original_value, $unit] = $found;
        $value_g = $unit === 'mg' ? $value / 1000 : $value;
        return _npm_nutrient_value($line, $kw, $value_g, $original_value, $unit, false, false);
    }
    return null;
}

/**
 * parse_fat() - deteksi Lemak Jenuh DAN Lemak Total secara TERPISAH dan
 * INDEPENDEN (dua pencarian sendiri-sendiri di keseluruhan baris label,
 * bukan satu nilai dengan fallback seperti versi lama). Keduanya dipakai
 * untuk keperluan yang BEDA di hilir:
 *   - 'total'     -> dipotong dari batas harian 67g (lib/daily_limit.php,
 *                     api/dashboard.php, Food Diary).
 *   - 'saturated' -> basis perhitungan Nutri-Level A-D (lib/nutrilevel.php).
 *
 * Label BPOM standar SELALU mencantumkan keduanya sebagai baris terpisah
 * ("Lemak Total" dan sub-baris "Lemak Jenuh"), jadi secara normal dua-duanya
 * akan berhasil ditemukan sendiri-sendiri oleh model/parser di atas.
 *
 * Fallback silang HANYA dipakai kalau salah satu benar-benar tidak
 * ditemukan di label (mis. label lama/asing yang cuma cantumkan salah
 * satu) - nilainya ditandai is_estimated=true supaya UI bisa kasih
 * disclaimer, dan TIDAK PERNAH menimpa nilai asli yang sudah berhasil
 * dideteksi.
 *
 * @return array{saturated: array|null, total: array|null}
 */
function parse_fat(array $lines): array {
    $saturated = parse_fat_saturated($lines);
    $total = parse_fat_total($lines);

    // Fallback: label cuma cantumkan Lemak Total -> pakai itu sebagai
    // ESTIMASI Lemak Jenuh (nilai ini adalah batas ATAS, karena Lemak
    // Jenuh <= Lemak Total pada kenyataannya).
    if ($saturated === null && $total !== null) {
        $saturated = _npm_nutrient_value(
            $total['raw_text'], $total['matched_keyword'], $total['value'],
            $total['original_value'], $total['original_unit'],
            $total['is_converted_from_sodium'], false, true
        );
    }

    // Fallback: label cuma cantumkan Lemak Jenuh -> pakai itu sebagai
    // ESTIMASI Lemak Total (nilai ini adalah batas BAWAH, karena
    // Lemak Total >= Lemak Jenuh pada kenyataannya).
    if ($total === null && $saturated !== null) {
        $total = _npm_nutrient_value(
            $saturated['raw_text'], $saturated['matched_keyword'], $saturated['value'],
            $saturated['original_value'], $saturated['original_unit'],
            $saturated['is_converted_from_sodium'], $saturated['is_saturated_fat'], true
        );
    }

    return ['saturated' => $saturated, 'total' => $total];
}

function parse_salt(array $lines): ?array {
    // Baris yang mengandung kata "garam"/"salt" - HARUS dicek juga apakah
    // menyebut natrium/sodium (angka yang tercetak kadang sebenarnya kadar
    // natrium, bukan garam murni -> perlu dikonversi, bukan dipakai apa adanya).
    foreach ($lines as $line) {
        $line_lower = strtolower($line);
        if (strpos($line_lower, 'garam') === false && strpos($line_lower, 'salt') === false) {
            continue;
        }
        $found = _npm_find_value_in_line($line);
        if ($found === null) {
            continue;
        }
        [$value, $original_value, $unit] = $found;
        $mentions_sodium = false;
        foreach (SODIUM_SYNONYMS as $s) {
            if (strpos($line_lower, $s) !== false) {
                $mentions_sodium = true;
                break;
            }
        }

        if ($mentions_sodium) {
            $sodium_mg = $unit === 'g' ? $value * 1000 : $value;
            $salt_g = $sodium_mg * SODIUM_TO_SALT_FACTOR;
            return _npm_nutrient_value($line, 'garam (natrium)', $salt_g, $original_value, $unit, true);
        }
        $value_g = $unit === 'mg' ? $value / 1000 : $value;
        return _npm_nutrient_value($line, 'garam', $value_g, $original_value, $unit);
    }

    // Fallback: tidak ada baris "garam" sama sekali, cari Natrium/Sodium murni.
    foreach ($lines as $line) {
        $kw = _npm_line_matches_keyword($line, SODIUM_SYNONYMS);
        if ($kw === null) {
            continue;
        }
        $found = _npm_find_value_in_line($line);
        if ($found === null) {
            continue;
        }
        [$value, $original_value, $unit] = $found;
        $sodium_mg = $unit === 'g' ? $value * 1000 : $value;
        $salt_g = $sodium_mg * SODIUM_TO_SALT_FACTOR;
        return _npm_nutrient_value($line, $kw, $salt_g, $original_value, $unit, true);
    }

    return null;
}

/**
 * parse_nutrition_label() - entry point utama:
 * lines -> ['sugar'=>, 'salt'=>, 'fat_saturated'=>, 'fat_total'=>]
 * (masing-masing bisa null kalau benar-benar tidak ada info sama sekali).
 *
 * 'fat_saturated' dan 'fat_total' SENGAJA dipisah (bukan satu field 'fat'
 * lagi) supaya pemanggil (api/packaged-scan.php) wajib menyalurkan tiap
 * nilai ke tujuan yang benar - lihat catatan di parse_fat().
 */
function parse_nutrition_label(array $lines): array {
    $fat = parse_fat($lines);
    return [
        'sugar' => parse_sugar($lines),
        'salt' => parse_salt($lines),
        'fat_saturated' => $fat['saturated'],
        'fat_total' => $fat['total'],
    ];
}
