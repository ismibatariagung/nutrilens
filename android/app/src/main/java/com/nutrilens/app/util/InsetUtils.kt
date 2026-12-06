package com.nutrilens.app.util

import android.app.Activity
import android.graphics.Color
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

object InsetUtils {

    /**
     * Paksa layar edge-to-edge (status bar transparan, konten digambar di
     * belakangnya) secara KONSISTEN di semua versi Android - PANGGIL SEKALI
     * di awal onCreate() setiap Activity, SEBELUM setContentView().
     *
     * Kenapa ini WAJIB ada secara eksplisit (bukan cukup andalkan
     * targetSdk=36 saja): Android 15+ memang MEMAKSA edge-to-edge untuk app
     * dengan targetSdk setinggi ini, tapi itu cuma berlaku kalau OS DI HP-NYA
     * juga Android 15+. Di HP dengan OS lebih lama (banyak beredar, termasuk
     * banyak device MIUI/Xiaomi yang masih Android 11-13), enforcement itu
     * TIDAK berlaku - window tetap non-edge-to-edge, sistem menggambar status
     * bar-nya SENDIRI pakai warna tema (colorPrimaryVariant Material3 baseline
     * yang TIDAK di-override di themes.xml -> jatuh ke UNGU default), bukan
     * hijau seperti header app. Manual override di sini menjamin perilaku
     * SAMA di semua versi Android, tidak bergantung device/OS pengguna.
     */
    fun setupEdgeToEdge(activity: Activity) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        @Suppress("DEPRECATION")
        activity.window.statusBarColor = Color.TRANSPARENT
    }

    /**
     * Tambahkan padding-top otomatis sebesar tinggi status bar HP ke [view].
     * Dipakai untuk header hijau yang nempel di tepi atas layar, supaya
     * kontennya tidak ketutup status bar (jam, sinyal, baterai, dll).
     *
     * CATATAN: fungsi ini HANYA mengatur padding kontennya - supaya status
     * bar-nya sendiri benar-benar transparan (bukan digambar ungu oleh
     * sistem), pastikan setupEdgeToEdge() SUDAH dipanggil duluan di
     * onCreate() Activity yang menaungi view ini.
     */
    fun applyStatusBarTopPadding(view: View) {
        val initialPaddingTop = view.paddingTop
        val initialPaddingLeft = view.paddingLeft
        val initialPaddingRight = view.paddingRight
        val initialPaddingBottom = view.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val statusBarInset = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            v.setPadding(
                initialPaddingLeft,
                initialPaddingTop + statusBarInset.top,
                initialPaddingRight,
                initialPaddingBottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    /**
     * Tambahkan padding-bottom otomatis sebesar tinggi navigation bar HP ke
     * [view]. WAJIB dipasang di root bottom nav (lihat MainActivity.kt) -
     * karena setupEdgeToEdge() bikin konten digambar SAMPAI KE BAWAH layar
     * (di belakang navigation bar sistem), tanpa ini bottom nav app (plus
     * tombol Scan mengambang) ketutup/ketimpa navigation bar sistem.
     *
     * Ukuran inset-nya BEDA-BEDA tergantung mode navigasi HP: gesture nav
     * modern cuma ~24dp (garis tipis), tapi navigation bar 3-tombol klasik
     * (kotak/lingkaran/segitiga) bisa ~48dp - makanya HARUS baca inset asli
     * dari sistem di sini, bukan angka dp tetap yang ditebak.
     */
    fun applyNavigationBarBottomPadding(view: View) {
        val initialPaddingTop = view.paddingTop
        val initialPaddingLeft = view.paddingLeft
        val initialPaddingRight = view.paddingRight
        val initialPaddingBottom = view.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val navBarInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(
                initialPaddingLeft,
                initialPaddingTop,
                initialPaddingRight,
                initialPaddingBottom + navBarInset.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    /**
     * Sama seperti applyNavigationBarBottomPadding(), TAPI juga ikut
     * memperhitungkan tinggi keyboard (IME) yang sedang terbuka - dipakai
     * KHUSUS untuk layar dengan field yang bisa terletak di bagian bawah
     * (mis. etFoodName di Hasil Scan, field di Login/Register/Profil) -
     * tanpa ini, keyboard menutupi field yang sedang diketik.
     *
     * Di app edge-to-edge (lihat setupEdgeToEdge()), begitu
     * decorFitsSystemWindows dimatikan, android:windowSoftInputMode=
     * "adjustResize" di manifest SAJA TIDAK CUKUP lagi seperti dulu -
     * sistem tidak lagi otomatis nge-resize/pan konten saat keyboard
     * muncul, appnya sendiri yang harus dengar inset IME dan menyesuaikan
     * padding secara manual, persis seperti ini.
     *
     * Pakai nilai YANG LEBIH BESAR antara inset navigation bar dan inset
     * IME (bukan dijumlah) - begitu keyboard muncul, ruang yang perlu
     * disisakan di bawah adalah tinggi keyboard itu sendiri (yang sudah
     * jauh lebih besar dari navigation bar dan sudah "menutupi" area
     * navigation bar itu juga), bukan keduanya ditumpuk.
     */
    fun applyImeAndNavigationBarBottomPadding(view: View) {
        val initialPaddingTop = view.paddingTop
        val initialPaddingLeft = view.paddingLeft
        val initialPaddingRight = view.paddingRight
        val initialPaddingBottom = view.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val navBarBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val bottomInset = maxOf(navBarBottom, imeBottom)
            v.setPadding(
                initialPaddingLeft,
                initialPaddingTop,
                initialPaddingRight,
                initialPaddingBottom + bottomInset
            )
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }
}