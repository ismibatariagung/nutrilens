package com.nutrilens.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nutrilens.app.network.TokenManager

/**
 * BootReceiver.kt - alarm exact SEKALI PAKAI (lihat MealReminderScheduler)
 * otomatis dibatalkan sistem setiap kali HP restart - tanpa ini,
 * pengingat jadwal makan akan berhenti selamanya begitu pengguna
 * me-restart HP-nya sampai mereka buka app lagi (MainActivity.onCreate()
 * baru menjadwalkan ulang saat itu).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!TokenManager(context).isLoggedIn()) return
        MealReminderScheduler.rescheduleAll(context.applicationContext)
    }
}
