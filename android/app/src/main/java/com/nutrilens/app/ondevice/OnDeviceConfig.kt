package com.nutrilens.app.ondevice

/**
 * OnDeviceConfig.kt - SAKLAR-SAKLAR untuk pilih jalur deteksi: on-device
 * (model .tflite lokal) atau Gemini API/server (kode lama, TIDAK dihapus -
 * lihat NonPackagedApiService.kt/PackagedApiService.kt, tetap utuh).
 *
 * Ganti flag terkait ke false kapan saja untuk kembali ke Gemini/server
 * tanpa perlu ubah kode lain sama sekali.
 *
 * CATATAN PENTING (non-kemasan): daftar kelas on-device (13, lihat
 * TkpiData.kt) BEDA dari daftar kelas Gemini (25, lihat
 * lib/gemini_client.php di server) - keduanya sengaja dibiarkan independen
 * karena berasal dari sumber training yang berbeda.
 *
 * CATATAN PENTING (kemasan): posisi tabel gizi SUDAH TIDAK dideteksi model
 * apa pun (TableDetectModel sudah dihapus total, per Agustus 2026) -
 * digantikan alur manual: user menggeser/resize kotak sendiri
 * (TableBoxOverlayView + TableBoxConfirmActivity) sebelum foto diambil/
 * dikonfirmasi, foto otomatis di-crop sesuai kotak itu, BARU masuk ke
 * OnDevicePackagedScanner (OCR ML Kit + NutrientParser/ServingSize, 100%
 * lokal). Perhitungan grade Nutri-Level A-D TETAP lewat panggilan jaringan
 * ke api/nutri-level.php (lihat OnDevicePackagedScanner.kt untuk
 * alasannya) - jadi "on-device" di sini bukan berarti 100% offline total.
 * CATATAN PENTING (non-kemasan - bentuk wadah): mulai Agustus 2026, foto
 * SELALU di-crop dulu sesuai wadah (lingkaran ATAU persegi panjang, pilihan
 * user di ScanCameraActivity) SEBELUM masuk ke model segmentasi - mirip
 * pola kemasan. Konsekuensinya, rasio posisi/ukuran overlay (dulu dikirim
 * terpisah sebagai plate_center_x_ratio dkk) SUDAH TIDAK RELEVAN LAGI buat
 * OnDeviceNonPackagedScanner - begitu foto di-crop, seluruh isi foto in
 * SUDAH PASTI wadahnya (lihat PlateGeometry.fromCroppedPhoto()). Untuk
 * fallback Gemini/server (yang API-nya masih circle-ratio-only), lihat
 * catatan CONTAINER_RECT_WIDTH_CM/HEIGHT_CM di bawah soal batasannya untuk
 * bentuk persegi panjang.
 */
object OnDeviceConfig {
    const val USE_ON_DEVICE_NON_PACKAGED = true
    const val USE_ON_DEVICE_PACKAGED = true
    const val PLATE_DIAMETER_CM = 26.0

    // Ukuran asumsi wadah PERSEGI PANJANG (cm) - dipakai kalau user pilih
    // bentuk RECTANGULAR. Placeholder/dugaan kasar (baki/piring lonjong
    // ukuran umum) - SAMA SEPERTI seluruh nilai dummy lain di app ini
    // (lihat TkpiData.kt), ganti sesuai kebutuhan nyata.
    //
    // KETERBATASAN: endpoint server (/api/nonpackaged-scan.php,
    // /api/plate-detect.php) HANYA memahami geometri LINGKARAN
    // (plate_center_x/y_ratio + plate_radius_ratio) - TIDAK ADA jalur untuk
    // kirim lebar x tinggi persegi panjang. Akibatnya, kalau bentuk
    // RECTANGULAR dipakai lalu terjadi fallback ke Gemini (hybrid fallback
    // ATAU USE_ON_DEVICE_NON_PACKAGED=false), estimasi LUAS WADAH di sisi
    // server TIDAK AKURAT (lihat komentar di ScanResultActivity bagian
    // callGeminiNonPackagedScanRaw). Kalau ini perlu diperbaiki (server
    // ikut mendukung wadah persegi panjang dengan akurat), lib/plate_geometry.php
    // & api/nonpackaged-scan.php perlu diperluas - beri tahu saya kalau itu diperlukan.
    const val CONTAINER_RECT_WIDTH_CM = 25.0
    const val CONTAINER_RECT_HEIGHT_CM = 18.0

    // Toggle debug: kalau true, OnDevicePackagedScanner mencetak baris hasil
    // rekonstruksi OCR ke Logcat (tag "NutriLensOCR") setiap kali scan
    // kemasan - supaya gampang didiagnosis tanpa tambah/hapus kode tiap
    // kali butuh debug. Set ke false untuk build produksi (sedikit lebih
    // hemat, walau dampaknya nyaris tidak terasa).
    const val DEBUG_LOG_PACKAGED_OCR = true
}
