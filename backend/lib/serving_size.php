<?php
/**
 * serving_size.php - port dari serving_size.py, TAPI disederhanakan:
 * hanya regex KETAT yang dipertahankan. Fallback fuzzy-matching (difflib +
 * normalisasi O/Q/D/l/I -> 0/1) di versi Python sengaja dibuat untuk
 * mengatasi PaddleOCR yang dikonfigurasi lang="en" sering salah baca frasa
 * Indonesia "Takaran Saji" jadi acak-acakan. Gemini membaca teks Indonesia
 * jauh lebih akurat, jadi lapisan kompensasi itu seharusnya tidak
 * diperlukan lagi. KALAU nanti di uji coba ternyata Gemini masih suka
 * salah baca frasa ini di foto-foto tertentu (miring/blur parah), lapisan
 * fuzzy bisa ditambahkan lagi - beri tahu saya kalau itu terjadi.
 */

const TAKARAN_SAJI_ML_PATTERNS = [
    '/takaran\s*saji.{0,40}?(\d+(?:[.,]\d+)?)\s*m\s*l/i',
    '/per\s*(?:sajian)?\s*(\d+(?:[.,]\d+)?)\s*m\s*l/i',
];

const TAKARAN_SAJI_GRAM_PATTERNS = [
    '/takaran\s*saji.{0,40}?(\d+(?:[.,]\d+)?)\s*g(?:ram)?\b/i',
    '/per\s*(?:sajian)?\s*(\d+(?:[.,]\d+)?)\s*g(?:ram)?\b/i',
];

const SAJIAN_PER_KEMASAN_PATTERN = '/sajian\s*per\s*kemasan.{0,20}?(\d+(?:[.,]\d+)?)/i';

function _ss_parse_number(string $raw): float {
    return (float) str_replace(',', '.', $raw);
}

/**
 * extract_serving_size() - cari takaran saji dari daftar baris teks.
 * @return array{0: ?float, 1: ?string} [value, "ml"|"g"] atau [null, null]
 */
function extract_serving_size(array $lines): array {
    $full_text = implode(" \n ", $lines);

    foreach (TAKARAN_SAJI_ML_PATTERNS as $pattern) {
        if (preg_match($pattern, $full_text, $m)) {
            $value = _ss_parse_number($m[1]);
            if ($value > 0 && $value <= 5000) {
                return [$value, 'ml'];
            }
        }
    }

    foreach (TAKARAN_SAJI_GRAM_PATTERNS as $pattern) {
        if (preg_match($pattern, $full_text, $m)) {
            $value = _ss_parse_number($m[1]);
            if ($value > 0 && $value <= 5000) {
                return [$value, 'g'];
            }
        }
    }

    return [null, null];
}

/** extract_servings_per_package() - cari 'Jumlah Sajian per Kemasan'. */
function extract_servings_per_package(array $lines): ?float {
    $full_text = implode(" \n ", $lines);
    if (preg_match(SAJIAN_PER_KEMASAN_PATTERN, $full_text, $m)) {
        $value = _ss_parse_number($m[1]);
        if ($value > 0 && $value <= 100) {
            return $value;
        }
    }
    return null;
}

/** normalize_to_per_100() - rumus resmi Kepmenkes: nilai_per_100 = nilai_per_sajian x (100/takaran_saji). */
function normalize_to_per_100(float $value_per_serving, float $serving_amount): float {
    if ($serving_amount <= 0) {
        return $value_per_serving;
    }
    return $value_per_serving * (100.0 / $serving_amount);
}
