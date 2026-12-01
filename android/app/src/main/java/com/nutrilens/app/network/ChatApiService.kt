package com.nutrilens.app.network

import com.nutrilens.app.data.model.ChatGreetingResponse
import com.nutrilens.app.data.model.ChatHistoryResponse
import com.nutrilens.app.data.model.ChatSendResponse
import com.nutrilens.app.data.model.MealRecommendationResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

/**
 * ChatApiService.kt - Retrofit service untuk fitur Chatbot Interaktif.
 * Dipisah dari PackagedApiService/NonPackagedApiService yang sudah ada
 * (tidak disentuh) - endpoint ini murni tambahan baru.
 */
interface ChatApiService {

    /** message boleh string kosong ("") kalau yang dikirim cuma foto. */
    @Multipart
    @POST("api/chat/send.php")
    suspend fun sendMessage(
        @Part("message") message: RequestBody,
        @Part image: MultipartBody.Part? = null
    ): Response<ChatSendResponse>

    @GET("api/chat/history.php")
    suspend fun getHistory(
        @Query("before_id") beforeId: Int? = null,
        @Query("limit") limit: Int = 30
    ): Response<ChatHistoryResponse>

    /** Hapus SELURUH riwayat chat milik user yang login - lihat api/chat/clear.php. */
    @DELETE("api/chat/clear.php")
    suspend fun clearHistory(): Response<Unit>

    /** Sapaan proaktif - lihat api/chat/greeting.php. Dipanggil setiap kali
     *  ChatFragment dibuka; server sendiri yang menentukan apakah perlu
     *  membuat sapaan baru (paling banyak sekali per hari kalender). */
    @GET("api/chat/greeting.php")
    suspend fun getGreeting(): Response<ChatGreetingResponse>
}

/** Dipanggil dari MealReminderWorker (notifications/) di background, bukan dari UI. */
interface MealRecommendationApiService {
    @GET("api/meal-recommendation.php")
    suspend fun getMealRecommendation(@Query("meal") meal: String): Response<MealRecommendationResponse>
}