package com.nutrilens.app.notifications

import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

/**
 * MealReminderSettingsDialog.kt - dialog pengaturan pengingat jadwal makan
 * (nyala/mati + jam sarapan/makan siang/makan malam), dibuka dari ikon
 * lonceng di header ChatFragment. Dibangun programatik (bukan layout XML
 * terpisah) - cukup ringan untuk 1 switch + 3 baris jam, dan menghindari
 * penambahan file layout baru untuk komponen sekecil ini.
 *
 * Setiap perubahan langsung disimpan ke MealReminderPrefs lalu memicu
 * MealReminderScheduler.rescheduleAll() supaya alarm langsung menyesuaikan
 * tanpa perlu restart app.
 */
object MealReminderSettingsDialog {

    fun show(context: Context) {
        val prefs = MealReminderPrefs(context)
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }

        val switchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val switchLabel = TextView(context).apply {
            text = "Aktifkan pengingat jadwal makan"
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val enableSwitch = Switch(context).apply { isChecked = prefs.isEnabled() }
        switchRow.addView(switchLabel)
        switchRow.addView(enableSwitch)
        root.addView(switchRow)

        val timeRows = mutableMapOf<MealType, TextView>()
        for (meal in MealType.entries) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val label = TextView(context).apply {
                text = meal.label
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val timeText = TextView(context).apply {
                text = formatTime(prefs.getHour(meal), prefs.getMinute(meal))
                textSize = 14f
                setTextColor(context.getColor(com.nutrilens.app.R.color.hijau_tua))
            }
            row.setOnClickListener {
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        prefs.setTime(meal, hour, minute)
                        timeText.text = formatTime(hour, minute)
                    },
                    prefs.getHour(meal),
                    prefs.getMinute(meal),
                    true
                ).show()
            }
            row.addView(label)
            row.addView(timeText)
            root.addView(row)
            timeRows[meal] = timeText
        }

        AlertDialog.Builder(context)
            .setTitle("Pengingat Jadwal Makan")
            .setView(root)
            .setPositiveButton("Simpan") { _, _ ->
                prefs.setEnabled(enableSwitch.isChecked)
                prefs.clearScheduledFlag()
                // try-catch DEFENSE-IN-DEPTH - MealReminderScheduler sendiri
                // sudah tidak melempar exception lagi ke luar (lihat catatan
                // panjang di sana), tapi tombol "Simpan" ini SENGAJA tetap
                // dibungkus supaya kalaupun ada kondisi tak terduga lain di
                // masa depan, dialog pengaturan ini tidak akan pernah bisa
                // menjatuhkan seluruh aplikasi - cukup gagal senyap dengan Toast.
                try {
                    MealReminderScheduler.rescheduleAll(context.applicationContext)
                } catch (e: Exception) {
                    android.widget.Toast.makeText(context, "Pengaturan tersimpan, tapi alarm belum berhasil dijadwalkan ulang.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun formatTime(hour: Int, minute: Int): String = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
}