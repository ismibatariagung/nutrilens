package com.nutrilens.app.notifications

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * BatteryOptimizationHelper.kt - TAMBAHAN pelengkap AlarmManager.setAlarmClock()
 * di MealReminderScheduler.kt.
 *
 * setAlarmClock() sudah kebal dari Doze/App Standby STANDAR Android, TAPI
 * beberapa OEM (Xiaomi/MIUI, Oppo/ColorOS, Vivo/FuntouchOS, dst) punya
 * manajer baterai TAMBAHAN di LUAR standar Android yang bisa membatasi
 * proses app "tidak aktif" (termasuk kadang ikut membatasi kemampuan
 * background worker menampilkan notifikasi) kalau app dianggap "boros
 * baterai" - ini yang biasanya jadi sumber laporan "notifikasi tidak
 * muncul kalau app ditutup" di HP Android non-stock.
 *
 * Meminta pengecualian dari Battery Optimization standar Android (lewat
 * dialog resmi ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) membantu
 * SEBAGIAN BESAR kasus (termasuk semua HP Android stock/Samsung/Pixel).
 * Untuk MIUI dkk, ini TIDAK BISA sepenuhnya diotomatisasi dari kode -
 * pengguna tetap perlu mengizinkan "Autostart"/mengunci app di recents
 * SECARA MANUAL lewat pengaturan khusus OEM tersebut (di luar API standar
 * Android, tidak ada Intent resmi untuk itu).
 */
object BatteryOptimizationHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Buka dialog sistem resmi untuk minta app dikecualikan dari Battery
     *  Optimization. Pengguna tetap bisa menolak - fitur pengingat tetap
     *  berjalan (lebih rentan ditunda di sebagian HP), jadi ini TIDAK
     *  wajib diterima, cuma disarankan. */
    fun requestIgnoreBatteryOptimizations(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // Beberapa custom ROM tidak menyediakan layar ini - diamkan,
            // bukan kegagalan fatal buat fitur pengingatnya sendiri.
        }
    }
}
