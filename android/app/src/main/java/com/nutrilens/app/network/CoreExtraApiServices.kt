package com.nutrilens.app.network

import com.nutrilens.app.data.model.FoodDiaryCreateResponse
import com.nutrilens.app.data.model.FoodDiaryListResponse
import com.nutrilens.app.data.model.FoodDiaryRequest
import com.nutrilens.app.data.model.NutriLevelRequest
import com.nutrilens.app.data.model.NutriLevelResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface NutriLevelApiService {
    @POST("api/nutri-level.php")
    suspend fun getNutriLevel(@Body request: NutriLevelRequest): Response<NutriLevelResponse>
}

interface FoodDiaryApiService {
    @POST("api/food-diary.php")
    suspend fun createEntry(@Body request: FoodDiaryRequest): Response<FoodDiaryCreateResponse>

    @GET("api/food-diary.php")
    suspend fun listEntries(@Query("date") date: String? = null): Response<FoodDiaryListResponse>
}
