package com.nutrilens.app.data.model

data class SensorReadingRequest(
    val gula_darah_mgdl: Double?,
    val tekanan_sistolik: Int?,
    val tekanan_diastolik: Int?,
    val kolesterol_total_mgdl: Double?
)

data class SensorReadingDto(
    val id: Int,
    val gula_darah_mgdl: Double?,
    val tekanan_sistolik: Int?,
    val tekanan_diastolik: Int?,
    val kolesterol_total_mgdl: Double?,
    val measured_at: String?
)

data class SensorReadingCreateResponse(
    val message: String,
    val reading: SensorReadingDto
)

data class SensorReadingListResponse(
    val readings: List<SensorReadingDto>
)

data class GulaDarahLatest(val value: Double, val measured_at: String)
data class TekananDarahLatest(val sistolik: Int, val diastolik: Int, val measured_at: String)
data class KolesterolLatest(val value: Double, val measured_at: String)

data class LatestPerMetricResponse(
    val gula_darah: GulaDarahLatest?,
    val tekanan_darah: TekananDarahLatest?,
    val kolesterol: KolesterolLatest?
)
