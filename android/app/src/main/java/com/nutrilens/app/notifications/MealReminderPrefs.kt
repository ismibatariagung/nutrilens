package com.nutrilens.app.notifications

import android.content.Context
import android.content.SharedPreferences

/**
 * MealReminderPrefs.kt - jadwal pengingat makan disimpan LOKAL di HP
 * (bukan di server/health_profile) - sengaja begitu supaya fitur ini
 * TIDAK memerlukan perubahan skema database sama sekali (health_profile
 * dkk tidak disentuh). Isi rekomendasi menu tetap dari server
 * (api/meal-recommendation.php, berbasis kondisi kesehatan & sisa GGL
 * harian pengguna) - yang lokal cuma JAM pengingatnya.
 */
enum class MealType(val key: String, val label: String, val defaultHour: Int, val defaultMinute: Int) {
    BREAKFAST("breakfast", "Sarapan", 7, 0),
    LUNCH("lunch", "Makan Siang", 12, 0),
    DINNER("dinner", "Makan Malam", 18, 0)
}

class MealReminderPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("nutrilens_meal_reminder", Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getHour(meal: MealType): Int = prefs.getInt(hourKey(meal), meal.defaultHour)
    fun getMinute(meal: MealType): Int = prefs.getInt(minuteKey(meal), meal.defaultMinute)

    fun setTime(meal: MealType, hour: Int, minute: Int) {
        prefs.edit()
            .putInt(hourKey(meal), hour)
            .putInt(minuteKey(meal), minute)
            .apply()
    }

    /** Ditandai true setelah alarm PERTAMA KALI dijadwalkan untuk sesi login ini -
     *  dipakai MainActivity supaya tidak menjadwalkan ulang di setiap onCreate(). */
    fun hasScheduledOnce(): Boolean = prefs.getBoolean(KEY_SCHEDULED_ONCE, false)
    fun markScheduledOnce() {
        prefs.edit().putBoolean(KEY_SCHEDULED_ONCE, true).apply()
    }

    /** Dipanggil setelah perubahan pengaturan (waktu/enabled) supaya
     *  MealReminderScheduler menjadwalkan ULANG di kesempatan berikutnya. */
    fun clearScheduledFlag() {
        prefs.edit().putBoolean(KEY_SCHEDULED_ONCE, false).apply()
    }

    /** Supaya dialog "kecualikan dari battery optimization" cuma ditanyakan
     *  SEKALI (di kesempatan berikutnya app dibuka, kalaupun pengguna
     *  menutup dialognya tanpa memilih apa-apa) - bukan setiap kali
     *  MainActivity dibuka, yang akan mengganggu. */
    fun hasAskedBatteryOptimization(): Boolean = prefs.getBoolean(KEY_ASKED_BATTERY_OPT, false)
    fun markAskedBatteryOptimization() {
        prefs.edit().putBoolean(KEY_ASKED_BATTERY_OPT, true).apply()
    }

    /** Sama seperti hasAskedBatteryOptimization(), untuk dialog permintaan
     *  izin SCHEDULE_EXACT_ALARM (lihat ExactAlarmPermissionHelper.kt). */
    fun hasAskedExactAlarmPermission(): Boolean = prefs.getBoolean(KEY_ASKED_EXACT_ALARM, false)
    fun markAskedExactAlarmPermission() {
        prefs.edit().putBoolean(KEY_ASKED_EXACT_ALARM, true).apply()
    }

    private fun hourKey(meal: MealType) = "hour_${meal.key}"
    private fun minuteKey(meal: MealType) = "minute_${meal.key}"

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_SCHEDULED_ONCE = "scheduled_once"
        private const val KEY_ASKED_BATTERY_OPT = "asked_battery_opt"
        private const val KEY_ASKED_EXACT_ALARM = "asked_exact_alarm"
    }
}