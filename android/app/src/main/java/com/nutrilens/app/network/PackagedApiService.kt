package com.nutrilens.app.network

import com.nutrilens.app.data.model.PackagedScanResponse
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

interface PackagedApiService {
    @Multipart
    @POST("api/packaged-scan.php")
    suspend fun scan(@Part image: MultipartBody.Part): Response<PackagedScanResponse>
}
