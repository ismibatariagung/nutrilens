package com.nutrilens.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.network.TokenManager

/**
 * MealReminderWorker.kt - dijalankan WorkManager (dipicu MealAlarmReceiver
 * tepat di jam jadwal makan). Tugasnya: panggil
 * api/meal-recommendation.php (butuh login, rekomendasi disesuaikan sisa
 * GGL harian & kondisi kesehatan pengguna hari itu), lalu tampilkan
 * notifikasi. Pakai CoroutineWorker (bukan langsung network call di
 * BroadcastReceiver) supaya ada jaminan proses tidak dibunuh sistem
 * sebelum request selesai, dan otomatis dapat retry kalau gagal.
 */
class MealReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val tokenManager = TokenManager(applicationContext)
        if (!tokenManager.isLoggedIn()) {
            // Belum/tidak lagi login - tidak ada gunanya notifikasi rekomendasi
            // menu tanpa data pengguna. Tidak retry (bukan kegagalan sementara).
            return Result.success()
        }

        val mealKey = inputData.getString(KEY_MEAL) ?: return Result.failure()
        val meal = MealType.entries.find { it.key == mealKey } ?: return Result.failure()

        return try {
            val response = ApiClient.mealRecommendationApi.getMealRecommendation(mealKey)
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    NotificationHelper.showMealReminder(applicationContext, meal, body.title, body.body, body.menu_items)
                    Result.success()
                } else {
                    Result.retry()
                }
            } else {
                Result.retry()
            }
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_MEAL = "meal_key"
    }
}
