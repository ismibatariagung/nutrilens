package com.nutrilens.app.network

import com.nutrilens.app.data.model.DashboardResponse
import retrofit2.Response
import retrofit2.http.GET

interface DashboardApiService {
    @GET("api/dashboard.php")
    suspend fun getDashboard(): Response<DashboardResponse>
}
