package com.nutrilens.app.ondevice

/**
 * ServingSize.kt - port PERSIS dari lib/serving_size.php. Regex ketat saja
 * yang dipertahankan (SAMA seperti keputusan di versi PHP: lapisan
 * fuzzy-matching PaddleOCR versi Python sengaja TIDAK diikutkan, karena
 * baik Gemini (server) maupun ML Kit (on-device) membaca teks Indonesia
 * jauh lebih akurat daripada PaddleOCR lama). Kalau nanti ML Kit ternyata
 * masih suka salah baca frasa "Takaran Saji" di foto-foto tertentu
 * (miring/blur parah), lapisan fuzzy bisa ditambahkan lagi.
 */
object ServingSize {

    // PHP: '/takaran\s*saji.{0,40}?(\d+(?:[.,]\d+)?)\s*m\s*l/i' dst - identik di Java regex.
    private val TAKARAN_SAJI_ML_PATTERNS = listOf(
        Regex("""takaran\s*saji.{0,40}?(\d+(?:[.,]\d+)?)\s*m\s*l""", RegexOption.IGNORE_CASE),
        Regex("""per\s*(?:sajian)?\s*(\d+(?:[.,]\d+)?)\s*m\s*l""", RegexOption.IGNORE_CASE),
    )

    private val TAKARAN_SAJI_GRAM_PATTERNS = listOf(
        Regex("""takaran\s*saji.{0,40}?(\d+(?:[.,]\d+)?)\s*g(?:ram)?\b""", RegexOption.IGNORE_CASE),
        Regex("""per\s*(?:sajian)?\s*(\d+(?:[.,]\d+)?)\s*g(?:ram)?\b""", RegexOption.IGNORE_CASE),
    )

    private val SAJIAN_PER_KEMASAN_PATTERN =
        Regex("""sajian\s*per\s*kemasan.{0,20}?(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)

    private fun parseNumber(raw: String): Double = raw.replace(',', '.').toDoubleOrNull() ?: 0.0

    data class ServingSizeResult(val value: Double?, val unit: String?) // unit: "ml" | "g" | null

    /** extractServingSize() - cari takaran saji dari daftar baris teks. */
    fun extractServingSize(lines: List<String>): ServingSizeResult {
        val fullText = lines.joinToString(" \n ")

        for (pattern in TAKARAN_SAJI_ML_PATTERNS) {
            val m = pattern.find(fullText) ?: continue
            val value = parseNumber(m.groupValues[1])
            if (value > 0 && value <= 5000) return ServingSizeResult(value, "ml")
        }

        for (pattern in TAKARAN_SAJI_GRAM_PATTERNS) {
            val m = pattern.find(fullText) ?: continue
            val value = parseNumber(m.groupValues[1])
            if (value > 0 && value <= 5000) return ServingSizeResult(value, "g")
        }

        return ServingSizeResult(null, null)
    }

    /** extractServingsPerPackage() - cari "Jumlah Sajian per Kemasan". */
    fun extractServingsPerPackage(lines: List<String>): Double? {
        val fullText = lines.joinToString(" \n ")
        val m = SAJIAN_PER_KEMASAN_PATTERN.find(fullText) ?: return null
        val value = parseNumber(m.groupValues[1])
        return if (value > 0 && value <= 100) value else null
    }

    /** normalizeToPer100() - rumus resmi Kepmenkes: nilai_per_100 = nilai_per_sajian x (100/takaran_saji). */
    fun normalizeToPer100(valuePerServing: Double, servingAmount: Double): Double {
        if (servingAmount <= 0) return valuePerServing
        return valuePerServing * (100.0 / servingAmount)
    }
}
