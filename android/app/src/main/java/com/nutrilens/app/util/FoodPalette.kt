package com.nutrilens.app.util

import android.graphics.Color

/**
 * FoodPalette.kt - SATU sumber warna dipakai bersama di 4 tempat, supaya
 * warna kelas makanan yang sama SELALU sama di mana pun ditampilkan:
 * 1. FoodVisualization.kt   - warna mask/poligon di gambar hasil deteksi (on-device)
 * 2. food_visualization.php - warna poligon di gambar hasil deteksi (server/Gemini)
 * 3. ScanResultActivity.kt  - kotak warna di baris "Rincian per Menu" (layar hasil scan)
 * 4. FoodDiaryDetailActivity.kt - kotak warna di baris "Rincian per Menu" (detail riwayat)
 *
 * Urutan & nilai RGB di sini HARUS SAMA PERSIS dengan FV_PALETTE di
 * food_visualization.php (server) - kalau salah satu diubah, ubah juga
 * yang lain, supaya warna gambar dari jalur Gemini/server tetap sinkron
 * dengan warna di rincian menu.
 *
 * Pemetaan warna->kelas dilakukan berdasarkan URUTAN KEMUNCULAN PERTAMA
 * tiap class_name (bukan index mentah per-instance deteksi) - lihat
 * FoodVisualization.draw() - supaya kelas yang sama (mis. 2 potong ayam
 * goreng terpisah) selalu dapat warna yang SAMA di gambar, dan warna itu
 * pula yang dipakai di rincian menu (yang memang sudah 1 baris per kelas,
 * lihat penggabungan di NutritionCalc.kt / nutrition_calc.php).
 */
object FoodPalette {
    val COLORS = intArrayOf(
        Color.rgb(255, 59, 48),   // merah
        Color.rgb(52, 199, 89),   // hijau
        Color.rgb(0, 122, 255),   // biru
        Color.rgb(255, 149, 0),   // oranye
        Color.rgb(175, 82, 222),  // ungu
        Color.rgb(255, 45, 85),   // pink
        Color.rgb(50, 173, 230),  // cyan
    )

    fun colorFor(index: Int): Int = COLORS[index % COLORS.size]
}
