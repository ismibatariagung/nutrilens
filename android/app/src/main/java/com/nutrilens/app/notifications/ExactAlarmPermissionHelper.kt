package com.nutrilens.app.notifications

import android.R.attr.data
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * ExactAlarmPermissionHelper.kt - cek & minta izin SCHEDULE_EXACT_ALARM.
 *
 * KOREKSI PENTING (lihat catatan panjang di AndroidManifest.xml): izin ini
 * TERNYATA WAJIB untuk AlarmManager.setAlarmClock() juga di Android 12+ -
 * bukan cuma untuk setExact()/setExactAndAllowWhileIdle() seperti yang
 * sempat diasumsikan sebelumnya. Tanpa izin ini (dan sejak Android 13/14,
 * izin ini TIDAK otomatis diberikan ke app baru), memanggil
 * setAlarmClock() melempar SecurityException - itu sebabnya app sempat
 * crash begitu MealReminderScheduler mencoba menjadwalkan alarm (mis. saat
 * tombol "Simpan" di pengaturan pengingat ditekan).
 *
 * Di bawah Android 12 (API < 31), izin ini tidak berlaku sama sekali
 * (selalu dianggap "diizinkan") - canSchedule() menangani itu.
 */
object ExactAlarmPermissionHelper {

    fun canSchedule(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    /** Buka halaman sistem resmi "Alarm & pengingat" untuk app ini, supaya
     *  pengguna bisa mengizinkan secara manual. Tidak ada dialog izin
     *  runtime standar untuk ini (beda dari POST_NOTIFICATIONS) - satu-
     *  satunya cara adalah lewat halaman Settings ini. */
    fun requestPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // Beberapa custom ROM tidak menyediakan layar ini - diamkan,
            // MealReminderScheduler tetap punya fallback alarm tidak-presisi.
        }
    }
}
