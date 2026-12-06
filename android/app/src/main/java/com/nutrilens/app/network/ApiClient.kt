package com.nutrilens.app.network

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    // Diatur lewat "nutrilens.baseUrl" di local.properties - lihat app/build.gradle.kts.
    private val BASE_URL_CORE = com.nutrilens.app.BuildConfig.BASE_URL

    private var tokenManager: TokenManager? = null

    fun init(context: Context) {
        tokenManager = TokenManager(context.applicationContext)
    }

    // PENTING sebelum rilis ke Play Store: level BODY mencatat SELURUH isi
    // request/response ke Logcat, termasuk password saat login, JWT token,
    // dan data kesehatan (Food Diary, hasil scan, dsb) - itu bisa dibaca
    // siapa pun yang punya akses adb ke HP (mis. lewat USB debugging).
    // SENGAJA cuma aktif di build debug - build release (yang di-upload ke
    // Play Store) levelnya NONE, tidak mencatat apa pun.
    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (com.nutrilens.app.BuildConfig.DEBUG) {
            HttpLoggingInterceptor.Level.BODY
        } else {
            HttpLoggingInterceptor.Level.NONE
        }
    }

    private fun buildClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(240, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(loggingInterceptor)

        tokenManager?.let { builder.addInterceptor(AuthInterceptor(it)) }

        return builder.build()
    }

    private fun buildRetrofit(baseUrl: String): Retrofit {
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(buildClient())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val authApi: AuthApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(AuthApiService::class.java)
    }

    val profileApi: ProfileApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(ProfileApiService::class.java)
    }

    val nutriLevelApi: NutriLevelApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(NutriLevelApiService::class.java)
    }

    val foodDiaryApi: FoodDiaryApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(FoodDiaryApiService::class.java)
    }

    val dashboardApi: DashboardApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(DashboardApiService::class.java)
    }

    val historyApi: HistoryApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(HistoryApiService::class.java)
    }

    val sensorApi: SensorApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(SensorApiService::class.java)
    }

    val nonPackagedApi: NonPackagedApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(NonPackagedApiService::class.java)
    }

    val packagedApi: PackagedApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(PackagedApiService::class.java)
    }

    // ==== TAMBAHAN untuk fitur Chatbot Interaktif + Notifikasi Pengingat
    // Jadwal Makan - satu-satunya perubahan di file ini, semua yang di
    // atas TIDAK diubah. ====
    val chatApi: ChatApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(ChatApiService::class.java)
    }

    val mealRecommendationApi: MealRecommendationApiService by lazy {
        buildRetrofit(BASE_URL_CORE).create(MealRecommendationApiService::class.java)
    }
}
