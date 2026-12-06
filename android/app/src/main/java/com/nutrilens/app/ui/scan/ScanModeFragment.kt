package com.nutrilens.app.ui.scan

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.nutrilens.app.R
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.util.InsetUtils

/**
 * ScanModeFragment.kt - konversi dari ScanModeActivity.kt (dulu Activity
 * sendiri dengan Intent-nya sendiri, terpisah dari 4 tab utama). Sekarang
 * jadi layar PERTAMA dari alur Scan yang di-host MainActivity lewat
 * MainActivity.startScanFlow()/pushScanScreen() di scanContainer - SATU
 * Activity/Intent yang sama dengan Home/History/Device/Profile.
 *
 * Bottom nav SENGAJA ditampilkan lagi secara eksplisit di sini
 * (onViewCreated) - meski nav bar sendiri "milik" MainActivity
 * (activity_main.xml) dan bukan di-setup ulang per Fragment, ini
 * satu-satunya layar di alur Scan yang mau nav TETAP tampil.
 * Camera/Confirm/Result semua menyembunyikannya - lihat
 * MainActivity.setBottomNavVisible() dan catatan di ScanCameraFragment.
 */
class ScanModeFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_scan_mode, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        InsetUtils.applyStatusBarTopPadding(view.findViewById(R.id.headerContainer))

        // Nav bar TETAP tampil di layar pemilihan mode ini - satu-satunya
        // layar di alur Scan yang mau begitu (Camera/Confirm/Result semua
        // menyembunyikannya, lihat masing-masing onViewCreated). Pakai
        // panggilan eksplisit di sini (bukan cuma andalkan default) supaya
        // benar saat BALIK ke layar ini juga - baik lewat tombol Back dari
        // Camera, maupun lewat MainActivity.returnToScanMode() (tombol
        // "Tutup" di ScanResultFragment).
        (requireActivity() as MainActivity).setBottomNavVisible(true)

        view.findViewById<View>(R.id.cardScanKemasan).setOnClickListener {
            goToCamera(ScanMode.PACKAGED)
        }

        view.findViewById<View>(R.id.cardScanNonKemasan).setOnClickListener {
            goToCamera(ScanMode.NON_PACKAGED)
        }
    }

    private fun goToCamera(mode: ScanMode) {
        (requireActivity() as MainActivity).pushScanScreen(ScanCameraFragment.newInstance(mode))
    }
}

enum class ScanMode {
    PACKAGED,       // Scan Tabel Gizi
    NON_PACKAGED    // Scan Makanan Non-Kemasan
}
