package com.nutrilens.app.data.model

data class NutriLevelRequest(
    val gula_g: Double,
    val garam_g: Double,
    val lemak_g: Double,
    // "kemasan" (aturan BPOM No. 10/2026, lemak TOTAL) atau "nonkemasan"
    // (aturan Kepmenkes 301/2026, lemak JENUH) - WAJIB diisi, lihat
    // lib/nutrilevel.php di backend. Pakai konstanta di fetchNutriLevelAndShow().
    val sumber: String
)

data class NutrientLevelDetail(
    val value_g: Double,
    val level: Int,
    val grade: String
)

data class NutriLevelResponse(
    val grade: String,
    val worst_nutrient: String,
    val detail: Map<String, NutrientLevelDetail>,
    val recommendation: String
)

data class FoodDiaryItemDto(
    val name: String,
    val gula_g: Double,
    val garam_g: Double,
    val lemak_g: Double
)

data class FoodDiaryRequest(
    val food_name: String,
    val type: String,
    val gula_g: Double,
    val garam_g: Double,
    val lemak_g: Double,
    val nutri_level: String,
    val image_base64: String? = null,
    val items: List<FoodDiaryItemDto>? = null,
    val model_source: String? = null,
    val worst_nutrient: String? = null, // "gula_g"|"garam_g"|"lemak_jenuh_g"|"lemak_total_g" - lihat NutriLevelExplainer
    // Nutrisi ber-level TERTINGGI - KHUSUS diisi untuk kemasan (BPOM ambil
    // level TERENDAH sebagai grade, jadi worst_nutrient di atas bisa jadi
    // "menyelamatkan" grade, bukan yang bermasalah). Null untuk nonkemasan.
    val highest_nutrient: String? = null
)

data class FoodDiaryEntryDto(
    val id: Int,
    val food_name: String,
    val type: String,
    val gula_g: Double,
    val garam_g: Double,
    val lemak_g: Double,
    val nutri_level: String?,
    val image_base64: String? = null,
    val scanned_at: String?,
    val items: List<FoodDiaryItemDto>? = null,
    val model_source: String? = null,
    val worst_nutrient: String? = null, // null untuk entri lama sebelum field ini ada
    val highest_nutrient: String? = null // null untuk entri lama/nonkemasan - lihat FoodDiaryRequest
)

data class FoodDiaryCreateResponse(
    val message: String,
    val entry: FoodDiaryEntryDto
)

data class FoodDiaryListResponse(
    val entries: List<FoodDiaryEntryDto>
)