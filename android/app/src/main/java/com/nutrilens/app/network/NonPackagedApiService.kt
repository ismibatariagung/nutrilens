package com.nutrilens.app.network

import com.nutrilens.app.data.model.NonPackagedScanResponse
import com.nutrilens.app.data.model.PlateDetectResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

interface NonPackagedApiService {


    @Multipart
    @POST("api/nonpackaged-scan.php")
    suspend fun scan(
        @Part image: MultipartBody.Part,
        @Part("plate_center_x_ratio") centerXRatio: RequestBody,
        @Part("plate_center_y_ratio") centerYRatio: RequestBody,
        @Part("plate_radius_ratio") radiusRatio: RequestBody
    ): Response<NonPackagedScanResponse>


    @Multipart
    @POST("api/plate-detect.php")
    suspend fun detectPlate(@Part image: MultipartBody.Part): Response<PlateDetectResponse>
}
