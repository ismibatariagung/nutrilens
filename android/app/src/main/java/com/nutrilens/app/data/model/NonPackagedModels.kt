package com.nutrilens.app.data.model

data class NonPackagedScanResponse(
    val detections_count: Int,
    val ggl: GglNonPackaged,
    val plate: PlateInfo,
    val visualization_base64: String?
)

data class GglNonPackaged(
    val items: List<FoodItemDto>,
    val total_mass_g: Double,
    val total_sugar_g: Double,
    val total_salt_g: Double,
    val total_fat_g: Double, // lemak TOTAL - dipakai untuk Sisa Harian/Food Diary
    val total_sat_fat_g: Double, // lemak JENUH - dipakai KHUSUS untuk grading Nutri-Level (Kepmenkes)
    val plate_area_real_cm2: Double,
    val plate_diameter_cm_assumed: Double
)

data class FoodItemDto(
    val class_name: String,
    val confidence: Double,
    val area_px: Double,
    val ratio_to_plate: Double,
    val area_real_cm2: Double,
    val volume_cm3: Double,
    val mass_g: Double,
    val sugar_g: Double,
    val salt_g: Double,
    val fat_g: Double, // lemak total
    val sat_fat_g: Double, // lemak jenuh
    val tkpi_known: Boolean,
    val auto_discovered: Boolean = false
)

data class PlateInfo(
    val area_px: Double,
    val diameter_cm_assumed: Double,
    val method: String,
    val radius_px: Double,
    val center_x_ratio: Double = 0.0,
    val center_y_ratio: Double = 0.0,
    val radius_ratio: Double = 0.0
)

data class PlateDetectResponse(
    val method: String,
    val center_x_ratio: Double,
    val center_y_ratio: Double,
    val radius_ratio: Double
)
