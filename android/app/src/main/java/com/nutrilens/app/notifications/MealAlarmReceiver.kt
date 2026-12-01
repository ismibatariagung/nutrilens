package com.nutrilens.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/**
 * MealAlarmReceiver.kt - dipicu AlarmManager PERSIS di jam jadwal makan
 * (lihat MealReminderScheduler, sekarang pakai setAlarmClock()). Cuma dua
 * tugas: (1) enqueue MealReminderWorker (network call + notifikasi
 * dilakukan di sana, BUKAN di sini - lihat catatan di worker), (2)
 * jadwalkan ULANG alarm meal yang sama untuk BESOK, karena setAlarmClock()
 * adalah alarm SEKALI PAKAI (bukan berulang) - lihat MealReminderScheduler.
 */
class MealAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val mealKey = intent.getStringExtra(EXTRA_MEAL_KEY) ?: return
        val meal = MealType.entries.find { it.key == mealKey } ?: return

        val workRequest = OneTimeWorkRequestBuilder<MealReminderWorker>()
            .setInputData(Data.Builder().putString(MealReminderWorker.KEY_MEAL, mealKey).build())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueue(workRequest)

        MealReminderScheduler.scheduleNext(context.applicationContext, meal)
    }

    companion object {
        const val EXTRA_MEAL_KEY = "extra_meal_key"
    }
}