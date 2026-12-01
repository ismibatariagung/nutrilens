package com.nutrilens.app.data.model

data class NutrientAmounts(
    val gula_g: Double,
    val garam_g: Double,
    val lemak_g: Double
)

data class NutrientPercentages(
    val gula_g: Double,
    val garam_g: Double,
    val lemak_g: Double
)

data class DashboardBannerItem(
    val nutrient: String,
    val percent: Double,
    val tier: String
)

data class DashboardBanner(
    val items: List<DashboardBannerItem>,
    val worst_tier: String,
    val message: String
)

data class DashboardResponse(
    val daily_limit: NutrientAmounts,
    val consumed_today: NutrientAmounts,
    val percentage: NutrientPercentages,
    val banner: DashboardBanner?,
    val bmi: Double?,
    val health_warnings: List<String>,
    val health_recommendations: List<String>,
    val food_diary_today: List<FoodDiaryEntryDto>
)
