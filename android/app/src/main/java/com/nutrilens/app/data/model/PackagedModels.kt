package com.nutrilens.app.data.model

data class PackagedScanResponse(
    val status: String,
    val detection: DetectionInfo?,
    val nutrients: NutrientsDetail,
    val ggl_summary: GglSummary,
    val ggl_summary_per_100ml: GglSummary,
    val serving_size: Double?,
    val serving_unit: String?,
    val is_normalized_100ml: Boolean,
    val servings_per_package: Double?,
    val ggl_consumption_estimate: GglSummary,
    val ocr_lines: List<String>?,
    val visualization_base64: String?,
    val preprocessed_crop_base64: String?
)

data class DetectionInfo(
    val confidence: Double,
    val bbox: List<Int>
)

data class NutrientsDetail(
    val sugar: NutrientDetailDto?,
    val salt: NutrientDetailDto?,
    val fat_saturated: NutrientDetailDto?,
    val fat_total: NutrientDetailDto?
)

data class NutrientDetailDto(
    val value_g: Double,
    val matched_keyword: String?,
    val raw_text: String?,
    val original_value: Double?,
    val original_unit: String?,
    val converted_from_sodium: Boolean,
    val is_saturated_fat: Boolean,
    val is_estimated: Boolean
)

data class GglSummary(
    val Gula: Double?,
    val Garam: Double?,
    val LemakJenuh: Double?,
    val LemakTotal: Double?
)
