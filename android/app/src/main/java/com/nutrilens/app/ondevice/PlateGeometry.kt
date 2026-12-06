package com.nutrilens.app.ondevice

import com.nutrilens.app.data.model.PlateInfo
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * PlateGeometry.kt - port dari plate_geometry.php. Overlay yang
 * DIKONFIRMASI USER (digeser/diresize manual di layar konfirmasi) tetap
 * sumber kebenaran utama, sama seperti jalur server - konsisten di seluruh
 * app baik lewat Gemini maupun on-device.
 */
object PlateGeometry {

    fun fromClientOverride(width: Int, height: Int, centerXRatio: Double, centerYRatio: Double, radiusRatio: Double): PlateInfo? {
        if (width <= 0 || height <= 0) return null
        if (centerXRatio < 0.0 || centerXRatio > 1.0 || centerYRatio < 0.0 || centerYRatio > 1.0) return null
        if (radiusRatio < 0.05 || radiusRatio > 1.0) return null

        val minDim = min(width, height)
        val cx = (centerXRatio * width).roundToInt()
        val cy = (centerYRatio * height).roundToInt()
        val r = (radiusRatio * minDim).roundToInt()
        if (r <= 0) return null

        return PlateInfo(
            area_px = PI * r * r,
            diameter_cm_assumed = 0.0, // diisi si pemanggil (konstanta PLATE_DIAMETER_CM)
            method = "client_confirmed",
            radius_px = r.toDouble(),
            center_x_ratio = cx.toDouble() / width,
            center_y_ratio = cy.toDouble() / height,
            radius_ratio = r.toDouble() / minDim
        )
    }

    /**
     * fromCroppedPhoto() - geometri wadah untuk foto yang SUDAH DI-CROP
     * pas mengikuti bentuk wadahnya (lihat ScanCameraActivity/
     * TableBoxOverlayView) - TIDAK BUTUH rasio posisi/ukuran lagi sama
     * sekali, karena begitu foto di-crop, SELURUH ISI FOTO itulah wadahnya:
     * - RECTANGULAR: wadah = seluruh foto (area_px = width x height).
     * - ROUND: crop selalu berupa BUJUR SANGKAR pembatas lingkaran (foto
     *   tidak bisa berbentuk lingkaran), jadi wadah = lingkaran yang
     *   terinskripsi tepat di tengah foto persegi itu (radius = separuh
     *   sisi terpendek foto).
     */
    fun fromCroppedPhoto(shape: com.nutrilens.app.ui.scan.ContainerShape, width: Int, height: Int): PlateInfo {
        return when (shape) {
            com.nutrilens.app.ui.scan.ContainerShape.ROUND -> {
                val r = min(width, height) / 2.0
                PlateInfo(
                    area_px = PI * r * r,
                    diameter_cm_assumed = 0.0, // diisi si pemanggil
                    method = "cropped_round",
                    radius_px = r,
                    center_x_ratio = 0.5,
                    center_y_ratio = 0.5,
                    radius_ratio = 0.5
                )
            }
            com.nutrilens.app.ui.scan.ContainerShape.RECTANGULAR -> {
                PlateInfo(
                    area_px = width.toDouble() * height.toDouble(),
                    diameter_cm_assumed = 0.0, // tidak relevan untuk persegi panjang, lihat GglNonPackaged
                    method = "cropped_rectangular",
                    radius_px = 0.0,
                    center_x_ratio = 0.5,
                    center_y_ratio = 0.5,
                    radius_ratio = 0.0
                )
            }
        }
    }

    /** heuristic() - fallback kalau tidak ada overlay dari user: lingkaran di tengah foto, radius 45% sisi terpendek. */
    fun heuristic(width: Int, height: Int): PlateInfo {
        val minDim = min(width, height)
        val r = (minDim * 0.45).roundToInt()
        val cx = width / 2
        val cy = height / 2
        return PlateInfo(
            area_px = PI * r * r,
            diameter_cm_assumed = 0.0,
            method = "fallback_heuristic",
            radius_px = r.toDouble(),
            center_x_ratio = cx.toDouble() / width,
            center_y_ratio = cy.toDouble() / height,
            radius_ratio = r.toDouble() / minDim
        )
    }
}
