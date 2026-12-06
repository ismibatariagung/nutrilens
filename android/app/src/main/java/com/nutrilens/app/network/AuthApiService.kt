package com.nutrilens.app.network

import com.nutrilens.app.data.model.AuthResponse
import com.nutrilens.app.data.model.LoginRequest
import com.nutrilens.app.data.model.RegisterRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface AuthApiService {

    @POST("api/auth/register.php")
    suspend fun register(@Body request: RegisterRequest): Response<AuthResponse>

    @POST("api/auth/login.php")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>
}
