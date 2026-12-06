package com.nutrilens.app.util

import kotlin.random.Random

/**
 * SIMULASI hasil ukur sensor kesehatan (GDS, Kolesterol, Tekanan Darah).
 * Device custom belum terintegrasi (lihat roadmap Phase 8), jadi nilai
 * di-generate acak dengan distribusi yang realistis: mayoritas normal,
 * sesekali "waspada"/tinggi - supaya alur & personalisasi Daily Limit bisa
 * didemokan end-to-end tanpa hardware asli.
 *
 * GANTI file ini nanti dengan pembacaan BLE asli - signature fungsi
 * generate() sengaja dibuat mengembalikan bentuk yang sama seperti yang
 * akan dikirim ke API, supaya caller (SensorMeasureActivity) tidak perlu
 * berubah banyak saat nanti diganti ke device sungguhan.
 */
object SensorSimulator {

    data class Result(
        val gulaDarahMgdl: Double,
        val tekananSistolik: Int,
        val tekananDiastolik: Int,
        val kolesterolMgdl: Double
    )

    fun generate(): Result {
        val (sistolik, diastolik) = generateBloodPressure()
        return Result(
            gulaDarahMgdl = generateGds(),
            tekananSistolik = sistolik,
            tekananDiastolik = diastolik,
            kolesterolMgdl = generateCholesterol()
        )
    }

    /** GDS (Gula Darah Sewaktu): 70% normal, 20% waspada, 10% tinggi. */
    fun generateGds(): Double {
        val roll = Random.nextInt(100)
        return when {
            roll < 70 -> Random.nextInt(80, 131).toDouble()   // normal
            roll < 90 -> Random.nextInt(140, 200).toDouble()  // waspada
            else -> Random.nextInt(200, 251).toDouble()        // tinggi
        }
    }

    /** Kolesterol Total: 70% normal, 20% borderline, 10% tinggi. */
    fun generateCholesterol(): Double {
        val roll = Random.nextInt(100)
        return when {
            roll < 70 -> Random.nextInt(150, 200).toDouble()
            roll < 90 -> Random.nextInt(200, 240).toDouble()
            else -> Random.nextInt(240, 281).toDouble()
        }
    }

    /** Tekanan Darah (sistolik, diastolik): 70% normal, 20% waspada, 10% tinggi. */
    fun generateBloodPressure(): Pair<Int, Int> {
        val roll = Random.nextInt(100)
        return when {
            roll < 70 -> Random.nextInt(100, 120) to Random.nextInt(60, 80)
            roll < 90 -> Random.nextInt(120, 136) to Random.nextInt(75, 89)
            else -> Random.nextInt(136, 161) to Random.nextInt(89, 101)
        }
    }
}
