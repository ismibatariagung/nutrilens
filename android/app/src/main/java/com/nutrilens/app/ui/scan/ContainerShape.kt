package com.nutrilens.app.ui.scan

/**
 * ContainerShape.kt - bentuk wadah makanan untuk mode Scan Makanan
 * Non-Kemasan. Dipilih user di ScanCameraActivity sebelum memotret,
 * menentukan overlay panduan mana yang ditampilkan (lingkaran vs kotak)
 * dan bagaimana luas wadah dihitung (lihat PlateGeometry.kt).
 */
enum class ContainerShape {
    ROUND,
    RECTANGULAR
}
