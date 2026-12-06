package com.nutrilens.app

import android.app.Application
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.notifications.NotificationHelper

class NutriLensApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ApiClient.init(this)
        // TAMBAHAN - fitur Notifikasi Pengingat Jadwal Makan. Aman dipanggil
        // di setiap start app (no-op kalau channel sudah pernah dibuat).
        NotificationHelper.createChannel(this)
    }
}
