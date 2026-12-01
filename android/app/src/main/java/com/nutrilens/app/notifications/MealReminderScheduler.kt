package com.nutrilens.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * MealReminderScheduler.kt - penjadwal alarm pengingat jadwal makan.
 *
 * DESAIN: pakai AlarmManager.setAlarmClock() KALAU diizinkan (izin
 * SCHEDULE_EXACT_ALARM - lihat ExactAlarmPermissionHelper.kt) - level
 * TERTINGGI alarm presisi di Android, dikecualikan TOTAL dari Doze & App
 * Standby (sama seperti alarm di app Jam bawaan HP), sehingga notifikasi
 * pengingat makan tetap muncul TEPAT WAKTU walau aplikasi sudah ditutup
 * total.
 *
 * KOREKSI dari versi sebelumnya: setAlarmClock() TERNYATA TETAP butuh izin
 * SCHEDULE_EXACT_ALARM di Android 12+ (bukan dikecualikan seperti asumsi
 * awal) - dan sejak Android 13/14 izin ini TIDAK otomatis diberikan ke
 * app baru. Memanggil setAlarmClock() tanpa izin ini melempar
 * SecurityException yang TIDAK ditangkap di versi sebelumnya -> app
 * crash. Sekarang SELALU dicek dulu lewat canScheduleExactAlarms():
 * - Kalau diizinkan -> setAlarmClock() (presisi, kebal Doze).
 * - Kalau BELUM diizinkan -> fallback ke alarm.set() biasa (tetap
 *   terkirim, cuma mungkin meleset beberapa menit/tidak kebal Doze),
 *   BUKAN membiarkan app crash.
 * - SecurityException tetap ditangkap sebagai jaring pengaman TERAKHIR
 *   (mis. custom ROM yang perilakunya beda dari AOSP standar) - kalau
 *   sampai itu pun masih terjadi, alarm untuk meal itu cukup dilewati,
 *   TIDAK menjatuhkan seluruh aplikasi.
 *
 * Konsekuensi setAlarmClock() (WAJAR & disengaja): selama alarm masih
 * menunggu, sistem menampilkan ikon jam kecil di status bar - PERSIS
 * seperti alarm di app Jam. Bukan bug.
 *
 * Alarm SEKALI PAKAI dibersihkan sistem saat reboot HP - lihat
 * BootReceiver.kt untuk penjadwalan ulang otomatis setelah reboot. Setiap
 * kali alarm berbunyi, MealAlarmReceiver menjadwalkan ULANG alarm meal
 * yang sama untuk 24 jam berikutnya (scheduleNext()) - pola
 * "self-rescheduling alarm".
 */
object MealReminderScheduler {

    /** ensureScheduled() - dipanggil MainActivity.onCreate() (idempotent,
     *  aman dipanggil berkali-kali - lihat MealReminderPrefs.hasScheduledOnce()). */
    fun ensureScheduled(context: Context) {
        val prefs = MealReminderPrefs(context)
        if (prefs.hasScheduledOnce()) return
        rescheduleAll(context)
        prefs.markScheduledOnce()
    }

    /** rescheduleAll() - dipanggil ensureScheduled(), BootReceiver, dan
     *  MealReminderSettingsDialog setelah pengguna mengubah jam/on-off. */
    fun rescheduleAll(context: Context) {
        val prefs = MealReminderPrefs(context)
        for (meal in MealType.entries) {
            cancel(context, meal)
            if (prefs.isEnabled()) {
                scheduleNext(context, meal)
            }
        }
    }

    /** scheduleNext() - jadwalkan SATU kejadian berikutnya untuk satu meal
     *  (hari ini kalau jamnya belum lewat, besok kalau sudah lewat). TIDAK
     *  PERNAH melempar exception ke pemanggil - kegagalan apapun (izin
     *  belum diberikan, ROM custom yang aneh, dst) ditangani di dalam,
     *  supaya tombol "Simpan" di pengaturan pengingat tidak pernah bisa
     *  menjatuhkan aplikasi. */
    fun scheduleNext(context: Context, meal: MealType) {
        val prefs = MealReminderPrefs(context)
        if (!prefs.isEnabled()) return

        val hour = prefs.getHour(meal)
        val minute = prefs.getMinute(meal)
        val triggerAt = nextOccurrenceMillis(hour, minute)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val operation = buildOperationPendingIntent(context, meal)

        try {
            if (ExactAlarmPermissionHelper.canSchedule(context)) {
                // showIntent - dibuka kalau pengguna MENEKAN ikon jam kecil
                // di status bar (bukan notifikasinya - lihat NotificationHelper).
                val showIntent = PendingIntent.getActivity(
                    context,
                    meal.ordinal,
                    com.nutrilens.app.ui.main.MainActivity.newIntent(context, com.nutrilens.app.ui.main.MainActivity.Tab.CHAT),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showIntent), operation)
            } else {
                // Izin SCHEDULE_EXACT_ALARM belum diberikan pengguna - jangan
                // sampai fitur ini benar-benar mati/crash, cukup turun ke
                // alarm TIDAK presisi (tetap terkirim, cuma bisa meleset/
                // ditunda sistem saat Doze). MainActivity sudah menawarkan
                // dialog untuk minta izin ini - lihat requestExactAlarmPermissionIfNeeded().
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            }
        } catch (e: SecurityException) {
            // Jaring pengaman TERAKHIR - kalau tetap gagal (custom ROM di
            // luar kebiasaan AOSP), lewati meal ini saja, jangan jatuhkan app.
        }
    }

    fun cancel(context: Context, meal: MealType) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(buildOperationPendingIntent(context, meal))
    }

    private fun buildOperationPendingIntent(context: Context, meal: MealType): PendingIntent {
        val intent = Intent(context, MealAlarmReceiver::class.java).apply {
            putExtra(MealAlarmReceiver.EXTRA_MEAL_KEY, meal.key)
        }
        // requestCode BEDA per meal (pakai ordinal 0/1/2) - WAJIB, supaya
        // ketiga PendingIntent ini dianggap Android sebagai alarm yang
        // BERBEDA (bukan saling menimpa satu sama lain).
        return PendingIntent.getBroadcast(
            context,
            meal.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun nextOccurrenceMillis(hour: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }
}