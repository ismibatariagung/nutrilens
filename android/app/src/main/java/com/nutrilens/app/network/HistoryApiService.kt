package com.nutrilens.app.network

import com.nutrilens.app.data.model.HistoryResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface HistoryApiService {
    @GET("api/food-diary-history.php")
    suspend fun getHistory(
        @Query("search") search: String? = null,
        @Query("range") range: String = "all",
        @Query("date") date: String? = null,
        @Query("before") before: String? = null,
        @Query("days_per_page") daysPerPage: Int = 5
    ): Response<HistoryResponse>
}
