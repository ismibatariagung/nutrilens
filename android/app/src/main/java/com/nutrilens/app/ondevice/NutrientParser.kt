package com.nutrilens.app.ondevice

object NutrientParser {

    private val SUGAR_SYNONYMS = listOf(
        "gula total", "total sugar", "gula pereduksi",
        "sukrosa", "sucrose", "laktosa", "lactose", "maltosa", "maltose",
        "gula", "sugars", "sugar",
    )

    private val FAT_SYNONYMS_SATURATED = listOf("lemak jenuh", "saturated fat")
    private val FAT_SYNONYMS_TOTAL = listOf("lemak total", "total fat", "lemak", "fat")
    private val FAT_EXCLUDE_IF_CONTAINS = listOf("jenuh", "saturated", "trans")

    private val SODIUM_SYNONYMS = listOf("natrium", "sodium")
    private const val SODIUM_TO_SALT_FACTOR = 0.0025
    private val VALUE_UNIT_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(mg|g|9)\b""", RegexOption.IGNORE_CASE)

    private fun normalizeUnit(raw: String): String {
        val u = raw.lowercase()
        return if (u == "9") "g" else u
    }

    data class NutrientValue(
        val rawText: String,
        val matchedKeyword: String,
        val value: Double,
        val originalValue: Double,
        val originalUnit: String,
        val isConvertedFromSodium: Boolean = false,
        val isSaturatedFat: Boolean = false,
        val isEstimated: Boolean = false
    )

    data class FatResult(val saturated: NutrientValue?, val total: NutrientValue?)

    data class ParsedLabel(
        val sugar: NutrientValue?,
        val salt: NutrientValue?,
        val fatSaturated: NutrientValue?,
        val fatTotal: NutrientValue?
    )

    private fun normalizeNumber(numStrRaw: String): Double {
        var numStr = numStrRaw.trim()
        if (numStr.contains(',') && numStr.contains('.')) {
            if (numStr.lastIndexOf(',') > numStr.lastIndexOf('.')) {
                numStr = numStr.replace(".", "").replace(",", ".")
            } else {
                numStr = numStr.replace(",", "")
            }
        } else {
            numStr = numStr.replace(",", ".")
        }
        return numStr.toDoubleOrNull() ?: 0.0
    }

    private fun findValueInLine(line: String): Triple<Double, Double, String>? {
        val m = VALUE_UNIT_REGEX.find(line) ?: return null
        val value = normalizeNumber(m.groupValues[1])
        val unit = normalizeUnit(m.groupValues[2])
        return Triple(value, value, unit)
    }

    private fun findValueAfter(text: String): FoundValue? {
        val m = VALUE_UNIT_REGEX.find(text) ?: return null
        val value = normalizeNumber(m.groupValues[1])
        val unit = normalizeUnit(m.groupValues[2])
        return FoundValue(value, value, unit, m.range.first)
    }

    private data class FoundValue(val value: Double, val originalValue: Double, val unit: String, val offset: Int)

    private fun searchKeywordAndValue(line: String, keywords: List<String>, exclude: List<String> = emptyList()): SearchResult? {
        val lineLower = line.lowercase()
        for (kw in keywords) {
            val idx = lineLower.indexOf(kw)
            if (idx == -1) continue
            val remainder = line.substring(idx + kw.length)
            val found = findValueAfter(remainder) ?: continue
            val gapText = remainder.substring(0, found.offset).lowercase()
            if (exclude.isNotEmpty() && exclude.any { gapText.contains(it) }) {
                continue
            }
            return SearchResult(kw, found.value, found.originalValue, found.unit)
        }
        return null
    }

    private data class SearchResult(val keyword: String, val value: Double, val originalValue: Double, val unit: String)

    private fun lineMatchesKeyword(line: String, keywords: List<String>, exclude: List<String> = emptyList()): String? {
        val lineLower = line.lowercase()
        if (exclude.any { lineLower.contains(it) }) return null
        return keywords.firstOrNull { lineLower.contains(it) }
    }

    fun parseSugar(lines: List<String>): NutrientValue? {
        for (line in lines) {
            val found = searchKeywordAndValue(line, SUGAR_SYNONYMS) ?: continue
            val valueG = if (found.unit == "mg") found.value / 1000 else found.value
            return NutrientValue(line, found.keyword, valueG, found.originalValue, found.unit)
        }
        return null
    }

    fun parseFatSaturated(lines: List<String>): NutrientValue? {
        for (line in lines) {
            val found = searchKeywordAndValue(line, FAT_SYNONYMS_SATURATED) ?: continue
            val valueG = if (found.unit == "mg") found.value / 1000 else found.value
            return NutrientValue(line, found.keyword, valueG, found.originalValue, found.unit, isSaturatedFat = true)
        }
        return null
    }

    fun parseFatTotal(lines: List<String>): NutrientValue? {
        for (line in lines) {
            val found = searchKeywordAndValue(line, FAT_SYNONYMS_TOTAL, FAT_EXCLUDE_IF_CONTAINS) ?: continue
            val valueG = if (found.unit == "mg") found.value / 1000 else found.value
            return NutrientValue(line, found.keyword, valueG, found.originalValue, found.unit)
        }
        return null
    }

    fun parseFat(lines: List<String>): FatResult {
        val saturatedRaw = parseFatSaturated(lines)
        val totalRaw = parseFatTotal(lines)

        var saturated = saturatedRaw
        var total = totalRaw

        if (saturated == null && total != null) {
            saturated = total.copy(isSaturatedFat = true, isEstimated = true)
        }

        if (total == null && saturated != null) {
            total = saturated.copy(isEstimated = true)
        }

        return FatResult(saturated, total)
    }

    fun parseSalt(lines: List<String>): NutrientValue? {
        for (line in lines) {
            val lineLower = line.lowercase()
            if (!lineLower.contains("garam") && !lineLower.contains("salt")) continue
            val found = findValueInLine(line) ?: continue
            val (value, originalValue, unit) = found
            val mentionsSodium = SODIUM_SYNONYMS.any { lineLower.contains(it) }

            if (mentionsSodium) {
                val sodiumMg = if (unit == "g") value * 1000 else value
                val saltG = sodiumMg * SODIUM_TO_SALT_FACTOR
                return NutrientValue(line, "garam (natrium)", saltG, originalValue, unit, isConvertedFromSodium = true)
            }
            val valueG = if (unit == "mg") value / 1000 else value
            return NutrientValue(line, "garam", valueG, originalValue, unit)
        }

        for (line in lines) {
            val kw = lineMatchesKeyword(line, SODIUM_SYNONYMS) ?: continue
            val found = findValueInLine(line) ?: continue
            val (value, originalValue, unit) = found
            val sodiumMg = if (unit == "g") value * 1000 else value
            val saltG = sodiumMg * SODIUM_TO_SALT_FACTOR
            return NutrientValue(line, kw, saltG, originalValue, unit, isConvertedFromSodium = true)
        }

        return null
    }

    /**
     * parseNutritionLabel() - entry point utama:
     * lines -> ParsedLabel(sugar, salt, fatSaturated, fatTotal)
     * (masing-masing bisa null kalau benar-benar tidak ada info sama sekali).
     */
    fun parseNutritionLabel(lines: List<String>): ParsedLabel {
        val fat = parseFat(lines)
        return ParsedLabel(
            sugar = parseSugar(lines),
            salt = parseSalt(lines),
            fatSaturated = fat.saturated,
            fatTotal = fat.total
        )
    }
}
