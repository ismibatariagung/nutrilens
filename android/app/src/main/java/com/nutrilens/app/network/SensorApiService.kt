package com.nutrilens.app.network

import com.nutrilens.app.data.model.SensorReadingCreateResponse
import com.nutrilens.app.data.model.SensorReadingListResponse
import com.nutrilens.app.data.model.SensorReadingRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface SensorApiService {
    @POST("api/sensor-readings.php")
    suspend fun createReading(@Body request: SensorReadingRequest): Response<SensorReadingCreateResponse>

    @GET("api/sensor-readings.php")
    suspend fun listReadings(@Query("limit") limit: Int = 10): Response<SensorReadingListResponse>

    @GET("api/sensor-readings-latest.php")
    suspend fun getLatestPerMetric(): Response<com.nutrilens.app.data.model.LatestPerMetricResponse>
}
