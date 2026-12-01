<?php
/**
 * tkpi_auto_discovered.php - kelas makanan BARU yang ditemukan Gemini,
 * di luar daftar kurasi manual di tkpi_data.php (TKPI_DUMMY). Nilai di
 * bawah adalah ESTIMASI AWAL dari Gemini (berbasis nama kelas saja, lihat
 * gemini_estimate_tkpi() di gemini_client.php) saat pertama kali kelas ini
 * ditemukan - field 'estimated' => true menandai itu; 'estimated' => false
 * berarti estimasi GAGAL dipanggil saat itu (fallback netral, semua 0).
 * EDIT LANGSUNG angka-angkanya di sini begitu data TKPI resmi untuk kelas
 * tsb sudah ada/dicek - boleh hapus atau biarkan field 'estimated', tidak
 * berpengaruh ke perhitungan (murni informatif). TIDAK perlu ubah kode lain
 * (get_tkpi() di tkpi_data.php baca file ini duluan sebelum minta estimasi
 * baru). File ini di-generate/di-append otomatis oleh
 * _tkpi_persist_new_class() - aman untuk di-commit ke git seperti file
 * biasa, dan aman diedit manual kapan saja (formatnya array PHP biasa,
 * sama seperti TKPI_DUMMY).
 *
 * CATATAN REVISI (penambahan sat_fat_rate/lemak jenuh): entri di bawah
 * ditulis SEBELUM field sat_fat_rate ada, jadi nilainya di-BACKFILL kasar
 * = 40% dari fat_rate (rule of thumb, BUKAN hasil estimasi Gemini
 * sungguhan) supaya tidak tiba-tiba 0. Perlakukan sama seperti nilai
 * dummy lain - ganti dengan data asli begitu sempat.
 */
return [
    'tumis_kangkung' => ['sugar_rate' => 0.6, 'salt_rate' => 0.31, 'fat_rate' => 0.6, 'sat_fat_rate' => 0.24, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8],
    'sambal_tomat' => ['sugar_rate' => 6.0, 'salt_rate' => 0.5, 'fat_rate' => 0.3, 'sat_fat_rate' => 0.12, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8],
    'mie_kering' => ['sugar_rate' => 0.2, 'salt_rate' => 0.5, 'fat_rate' => 1.2, 'sat_fat_rate' => 0.48, 'thickness_cm' => 2.2, 'density_g_cm3' => 0.7, 'packing_factor' => 0.8, 'estimated' => true],
    'cumi_bakar' => ['sugar_rate' => 3.5, 'salt_rate' => 1.2, 'fat_rate' => 5.0, 'sat_fat_rate' => 2.0, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.85, 'packing_factor' => 0.8, 'estimated' => true],
    'timun_segar' => ['sugar_rate' => 1.5, 'salt_rate' => 0.01, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 0.8, 'density_g_cm3' => 0.65, 'packing_factor' => 0.75, 'estimated' => true],
    'lalapan' => ['sugar_rate' => 1.8, 'salt_rate' => 0.02, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.4, 'packing_factor' => 0.55, 'estimated' => true],
    'kol_mentah' => ['sugar_rate' => 3.2, 'salt_rate' => 0.05, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.35, 'packing_factor' => 0.55, 'estimated' => true],
    'timun_mentah' => ['sugar_rate' => 1.5, 'salt_rate' => 0.01, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 0.8, 'density_g_cm3' => 0.9, 'packing_factor' => 0.75, 'estimated' => true],
    'kue_pukis_cokelat' => ['sugar_rate' => 18.0, 'salt_rate' => 0.4, 'fat_rate' => 10.0, 'sat_fat_rate' => 4.0, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.45, 'packing_factor' => 0.75, 'estimated' => true],
    'kue_pukis_keju' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'sambal_cabai' => ['sugar_rate' => 3.5, 'salt_rate' => 2.5, 'fat_rate' => 12.0, 'sat_fat_rate' => 4.8, 'thickness_cm' => 0.6, 'density_g_cm3' => 0.95, 'packing_factor' => 0.95, 'estimated' => true],
    'selada_segar' => ['sugar_rate' => 0.2, 'salt_rate' => 0.01, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.3, 'packing_factor' => 0.5, 'estimated' => true],
    'kacang_goreng' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'sambal' => ['sugar_rate' => 5.5, 'salt_rate' => 2.2, 'fat_rate' => 11.5, 'sat_fat_rate' => 4.6, 'thickness_cm' => 0.6, 'density_g_cm3' => 0.95, 'packing_factor' => 0.95, 'estimated' => true],
    'ikan_teri_goreng' => ['sugar_rate' => 0.1, 'salt_rate' => 5.5, 'fat_rate' => 20.0, 'sat_fat_rate' => 8.0, 'thickness_cm' => 1.0, 'density_g_cm3' => 0.45, 'packing_factor' => 0.75, 'estimated' => true],
    'timun' => ['sugar_rate' => 1.5, 'salt_rate' => 0.01, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 0.8, 'density_g_cm3' => 0.95, 'packing_factor' => 0.75, 'estimated' => true],
    'daun_kemangi' => ['sugar_rate' => 0.2, 'salt_rate' => 0.02, 'fat_rate' => 0.3, 'sat_fat_rate' => 0.12, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.25, 'packing_factor' => 0.5, 'estimated' => true],
    'bawang_goreng' => ['sugar_rate' => 4.0, 'salt_rate' => 0.8, 'fat_rate' => 40.0, 'sat_fat_rate' => 16.0, 'thickness_cm' => 0.5, 'density_g_cm3' => 0.35, 'packing_factor' => 0.5, 'estimated' => true],
    'ayam_goreng_saus' => ['sugar_rate' => 5.2, 'salt_rate' => 1.3, 'fat_rate' => 16.5, 'sat_fat_rate' => 6.6, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.88, 'packing_factor' => 0.85, 'estimated' => true],
    'ayam_balado' => ['sugar_rate' => 2.0, 'salt_rate' => 1.3, 'fat_rate' => 17.5, 'sat_fat_rate' => 7.0, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.85, 'packing_factor' => 0.88, 'estimated' => true],
    'perkedel_goreng' => ['sugar_rate' => 0.3, 'salt_rate' => 1.0, 'fat_rate' => 10.0, 'sat_fat_rate' => 4.0, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.8, 'packing_factor' => 0.85, 'estimated' => true],
    'tumis_sayur' => ['sugar_rate' => 1.2, 'salt_rate' => 0.7, 'fat_rate' => 5.0, 'sat_fat_rate' => 2.0, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.5, 'packing_factor' => 0.65, 'estimated' => true],
    'tahu_bulat' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'perkedel_kentang' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'urap_sayur' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'kerupuk' => ['sugar_rate' => 0.5, 'salt_rate' => 1.8, 'fat_rate' => 25.0, 'sat_fat_rate' => 10.0, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.2, 'packing_factor' => 0.55, 'estimated' => true],
    'buah_semangka' => ['sugar_rate' => 6.2, 'salt_rate' => 0.01, 'fat_rate' => 0.15, 'sat_fat_rate' => 0.06, 'thickness_cm' => 3.0, 'density_g_cm3' => 0.95, 'packing_factor' => 0.85, 'estimated' => true],
    'nasi_kuning' => ['sugar_rate' => 0.1, 'salt_rate' => 0.5, 'fat_rate' => 3.5, 'sat_fat_rate' => 1.4, 'thickness_cm' => 3.0, 'density_g_cm3' => 0.75, 'packing_factor' => 0.75, 'estimated' => true],
    'tumis_labu_siam' => ['sugar_rate' => 1.0, 'salt_rate' => 0.8, 'fat_rate' => 4.5, 'sat_fat_rate' => 1.8, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.55, 'packing_factor' => 0.75, 'estimated' => true],
    'ayam_suwir_balado' => ['sugar_rate' => 2.0, 'salt_rate' => 1.2, 'fat_rate' => 10.5, 'sat_fat_rate' => 4.2, 'thickness_cm' => 1.8, 'density_g_cm3' => 0.7, 'packing_factor' => 0.8, 'estimated' => true],
    'tumis_bayam' => ['sugar_rate' => 0.3, 'salt_rate' => 0.8, 'fat_rate' => 4.0, 'sat_fat_rate' => 1.6, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.5, 'packing_factor' => 0.65, 'estimated' => true],
    'sate_bakar' => ['sugar_rate' => 5.5, 'salt_rate' => 1.2, 'fat_rate' => 14.0, 'sat_fat_rate' => 5.6, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.85, 'packing_factor' => 0.7, 'estimated' => true],
    'udang_goreng' => ['sugar_rate' => 0.2, 'salt_rate' => 1.1, 'fat_rate' => 12.0, 'sat_fat_rate' => 4.8, 'thickness_cm' => 1.2, 'density_g_cm3' => 0.85, 'packing_factor' => 0.8, 'estimated' => true],
    'sayur_lalapan' => ['sugar_rate' => 1.5, 'salt_rate' => 0.02, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.35, 'packing_factor' => 0.55, 'estimated' => true],
    'cumi_hitam' => ['sugar_rate' => 1.5, 'salt_rate' => 1.2, 'fat_rate' => 8.0, 'sat_fat_rate' => 3.2, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.85, 'packing_factor' => 0.8, 'estimated' => true],
    'bakwan_jagung' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'buah_pisang' => ['sugar_rate' => 12.2, 'salt_rate' => 0.01, 'fat_rate' => 0.3, 'sat_fat_rate' => 0.12, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.9, 'packing_factor' => 0.85, 'estimated' => true],
    'susu_kemasan' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'telur_semur' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'abon_daging' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'timun_iris' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'mie_bakso' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'lontong' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'singkong_goreng' => ['sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8, 'estimated' => false],
    'kol_segar' => ['sugar_rate' => 3.2, 'salt_rate' => 0.05, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.35, 'packing_factor' => 0.55, 'estimated' => true],
    'kol' => ['sugar_rate' => 3.2, 'salt_rate' => 0.05, 'fat_rate' => 0.1, 'sat_fat_rate' => 0.04, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.4, 'packing_factor' => 0.6, 'estimated' => true],
    'kacang_panjang' => ['sugar_rate' => 1.2, 'salt_rate' => 0.05, 'fat_rate' => 0.2, 'sat_fat_rate' => 0.08, 'thickness_cm' => 1.2, 'density_g_cm3' => 0.55, 'packing_factor' => 0.65, 'estimated' => true],
];
