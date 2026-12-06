package com.nutrilens.app.network

import com.nutrilens.app.data.model.HealthProfileRequest
import com.nutrilens.app.data.model.ProfileResponse
import com.nutrilens.app.data.model.ProfileUpdateResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

interface ProfileApiService {

    @GET("api/profile.php")
    suspend fun getProfile(): Response<ProfileResponse>

    @POST("api/profile.php")
    suspend fun createProfile(@Body request: HealthProfileRequest): Response<ProfileUpdateResponse>

    @PUT("api/profile.php")
    suspend fun updateProfile(@Body request: HealthProfileRequest): Response<ProfileUpdateResponse>
}
