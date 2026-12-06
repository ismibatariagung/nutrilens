package com.nutrilens.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nutrilens.app.R
import com.nutrilens.app.ui.main.MainActivity

/**
 * NotificationHelper.kt - satu tempat untuk channel + tampilan notifikasi
 * pengingat jadwal makan. createChannel() dipanggil sekali dari
 * NutriLensApp.onCreate() (aman dipanggil berkali-kali - no-op kalau
 * channel sudah ada).
 */
object NotificationHelper {

    const val CHANNEL_ID = "meal_reminder_channel"
    private const val CHANNEL_NAME = "Pengingat Jadwal Makan"
    private const val CHANNEL_DESC = "Notifikasi pengingat sarapan, makan siang, dan makan malam beserta rekomendasi menu."

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = CHANNEL_DESC
        }
        manager.createNotificationChannel(channel)
    }

    fun showMealReminder(context: Context, meal: MealType, title: String, body: String, menuItems: List<String>) {
        val fullBody = if (menuItems.isNotEmpty()) {
            body + "\n\nSaran menu: " + menuItems.joinToString(" / ")
        } else {
            body
        }

        // Tekan notifikasi -> buka MainActivity langsung ke tab Chat, supaya
        // pengguna bisa lanjut tanya-jawab soal menu yang direkomendasikan.
        val contentIntent = MainActivity.newIntent(context, MainActivity.Tab.CHAT)
        val pendingIntent = android.app.PendingIntent.getActivity(
            context,
            meal.ordinal,
            contentIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fullBody))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        // notificationId = ordinal meal (0/1/2) - notifikasi hari berikutnya
        // untuk waktu makan yang SAMA akan MENGGANTI (bukan menumpuk)
        // notifikasi lama yang belum dibuka, supaya notification tray tidak
        // penuh dengan pengingat sarapan kemarin-kemarin.
        try {
            NotificationManagerCompat.from(context).notify(meal.ordinal, notification)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS belum diizinkan pengguna (Android 13+) - diamkan,
            // MealReminderScheduler tidak memaksa minta izin lewat sini.
        }
    }
}
