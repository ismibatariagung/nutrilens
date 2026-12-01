package com.nutrilens.app.data.model

data class HistoryGroup(
    val date: String,
    val entries: List<FoodDiaryEntryDto>
)

data class HistoryResponse(
    val groups: List<HistoryGroup>,
    val next_before: String?,
    val has_more: Boolean
)
