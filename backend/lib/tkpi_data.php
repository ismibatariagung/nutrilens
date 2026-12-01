<?php
require_once __DIR__ . '/gemini_client.php';

/**
 * tkpi_data.php - port dari tkpi_data.py.
 *
 * PENTING: nilai-nilai di bawah ini MASIH DUMMY/ACAK, sama seperti versi
 * Python aslinya - BELUM data TKPI (Tabel Komposisi Pangan Indonesia) resmi
 * dari Kemenkes. Ganti sugar_rate/salt_rate/fat_rate/sat_fat_rate/
 * thickness_cm/density_g_cm3/packing_factor dengan data valid sebelum
 * dipakai produksi sungguhan.
 *
 * fat_rate      = LEMAK TOTAL per 100 g berat matang - dipakai untuk Sisa
 *                 Harian/Food Diary (limit lemak total harian).
 * sat_fat_rate  = LEMAK JENUH per 100 g berat matang - field BARU (revisi
 *                 mengikuti Kepmenkes 301/2026), dipakai KHUSUS untuk
 *                 grading Nutri-Level non-kemasan (lihat nutrition_calc.php
 *                 & api/nutri-level.php). Dummy di bawah diisi ~35-45% dari
 *                 fat_rate (rule of thumb kasar utk masakan rumahan
 *                 Indonesia) - GANTI dengan data TKPI resmi begitu tersedia,
 *                 JANGAN dipakai sebagai acuan gizi sungguhan.
 */

/**
 * DAFTAR KELAS: 6 kategori protein sesuai proposal (ayam, tempe, tahu,
 * telur, ikan, daging) x beberapa cara pengolahan yang umum & cukup beda
 * secara visual, plus nasi_putih (sudah ada dari sebelumnya, dipertahankan
 * sebagai pendamping).
 *
 * SEMUA nilai gizi di bawah MASIH DUMMY/PERKIRAAN KASAR (bukan dari TKPI
 * resmi) - HANYA untuk membedakan pola secara relatif (mis. versi goreng
 * dibuat lebih tinggi lemaknya daripada versi kukus/rebus, versi
 * bacem/semur/rendang dibuat lebih tinggi gula & garamnya) supaya sistem
 * "masuk akal" sambil menunggu data TKPI resmi. GANTI SEMUA sebelum dipakai
 * produksi sungguhan.
 */
const TKPI_DUMMY = [
    // ==== Ayam ====
    'ayam_goreng' => ['sugar_rate' => 0.5, 'salt_rate' => 0.9, 'fat_rate' => 18.0, 'sat_fat_rate' => 7.2, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.85, 'packing_factor' => 0.9],
    'ayam_bakar' => ['sugar_rate' => 1.2, 'salt_rate' => 1.0, 'fat_rate' => 12.0, 'sat_fat_rate' => 4.8, 'thickness_cm' => 2.3, 'density_g_cm3' => 0.85, 'packing_factor' => 0.88],
    'ayam_rebus' => ['sugar_rate' => 0.1, 'salt_rate' => 0.6, 'fat_rate' => 5.0, 'sat_fat_rate' => 2.0, 'thickness_cm' => 2.3, 'density_g_cm3' => 0.9, 'packing_factor' => 0.9],
    'ayam_semur' => ['sugar_rate' => 2.5, 'salt_rate' => 1.3, 'fat_rate' => 9.0, 'sat_fat_rate' => 3.6, 'thickness_cm' => 2.3, 'density_g_cm3' => 0.9, 'packing_factor' => 0.88],

    // ==== Tempe ====
    'tempe_goreng' => ['sugar_rate' => 0.3, 'salt_rate' => 0.6, 'fat_rate' => 15.0, 'sat_fat_rate' => 6.0, 'thickness_cm' => 1.2, 'density_g_cm3' => 0.6, 'packing_factor' => 0.85],
    'tempe_bacem' => ['sugar_rate' => 4.5, 'salt_rate' => 1.1, 'fat_rate' => 9.0, 'sat_fat_rate' => 3.6, 'thickness_cm' => 1.3, 'density_g_cm3' => 0.65, 'packing_factor' => 0.85],
    'tempe_orek' => ['sugar_rate' => 6.0, 'salt_rate' => 1.4, 'fat_rate' => 11.0, 'sat_fat_rate' => 4.4, 'thickness_cm' => 0.8, 'density_g_cm3' => 0.55, 'packing_factor' => 0.65],

    // ==== Tahu ====
    'tahu_goreng' => ['sugar_rate' => 0.2, 'salt_rate' => 0.5, 'fat_rate' => 12.0, 'sat_fat_rate' => 4.8, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.55, 'packing_factor' => 0.85],
    'tahu_bacem' => ['sugar_rate' => 4.0, 'salt_rate' => 1.0, 'fat_rate' => 6.0, 'sat_fat_rate' => 2.4, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.6, 'packing_factor' => 0.85],
    'tahu_kukus' => ['sugar_rate' => 0.1, 'salt_rate' => 0.3, 'fat_rate' => 2.5, 'sat_fat_rate' => 1.0, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.6, 'packing_factor' => 0.88],

    // ==== Telur ====
    'telur_dadar' => ['sugar_rate' => 0.4, 'salt_rate' => 0.7, 'fat_rate' => 10.0, 'sat_fat_rate' => 4.0, 'thickness_cm' => 1.5, 'density_g_cm3' => 0.95, 'packing_factor' => 0.95],
    'telur_ceplok' => ['sugar_rate' => 0.2, 'salt_rate' => 0.6, 'fat_rate' => 9.0, 'sat_fat_rate' => 3.6, 'thickness_cm' => 1.8, 'density_g_cm3' => 0.95, 'packing_factor' => 0.92],
    'telur_rebus' => ['sugar_rate' => 0.1, 'salt_rate' => 0.4, 'fat_rate' => 9.5, 'sat_fat_rate' => 3.8, 'thickness_cm' => 4.0, 'density_g_cm3' => 1.03, 'packing_factor' => 0.98],
    'telur_balado' => ['sugar_rate' => 1.5, 'salt_rate' => 1.2, 'fat_rate' => 10.5, 'sat_fat_rate' => 4.2, 'thickness_cm' => 4.0, 'density_g_cm3' => 1.0, 'packing_factor' => 0.95],

    // ==== Ikan ====
    'ikan_goreng' => ['sugar_rate' => 0.2, 'salt_rate' => 1.1, 'fat_rate' => 12.0, 'sat_fat_rate' => 4.8, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.9, 'packing_factor' => 0.9],
    'ikan_bakar' => ['sugar_rate' => 0.8, 'salt_rate' => 1.2, 'fat_rate' => 8.0, 'sat_fat_rate' => 3.2, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.9, 'packing_factor' => 0.88],
    'ikan_kukus' => ['sugar_rate' => 0.1, 'salt_rate' => 0.7, 'fat_rate' => 3.0, 'sat_fat_rate' => 1.2, 'thickness_cm' => 2.0, 'density_g_cm3' => 0.92, 'packing_factor' => 0.9],
    'ikan_pepes' => ['sugar_rate' => 0.5, 'salt_rate' => 1.0, 'fat_rate' => 4.5, 'sat_fat_rate' => 1.8, 'thickness_cm' => 2.2, 'density_g_cm3' => 0.9, 'packing_factor' => 0.85],

    // ==== Daging (sapi/kambing) ====
    'daging_goreng' => ['sugar_rate' => 0.4, 'salt_rate' => 0.9, 'fat_rate' => 16.0, 'sat_fat_rate' => 6.4, 'thickness_cm' => 2.0, 'density_g_cm3' => 1.0, 'packing_factor' => 0.9],
    'daging_bakar' => ['sugar_rate' => 1.0, 'salt_rate' => 1.0, 'fat_rate' => 14.0, 'sat_fat_rate' => 5.6, 'thickness_cm' => 2.0, 'density_g_cm3' => 1.0, 'packing_factor' => 0.88],
    'daging_rendang' => ['sugar_rate' => 2.0, 'salt_rate' => 1.3, 'fat_rate' => 22.0, 'sat_fat_rate' => 8.8, 'thickness_cm' => 2.0, 'density_g_cm3' => 1.0, 'packing_factor' => 0.85],
    'daging_semur' => ['sugar_rate' => 3.0, 'salt_rate' => 1.3, 'fat_rate' => 13.0, 'sat_fat_rate' => 5.2, 'thickness_cm' => 2.0, 'density_g_cm3' => 1.0, 'packing_factor' => 0.88],

    // ==== Pendamping ====
    'nasi_putih' => ['sugar_rate' => 0.1, 'salt_rate' => 0.05, 'fat_rate' => 0.3, 'sat_fat_rate' => 0.12, 'thickness_cm' => 3.0, 'density_g_cm3' => 0.75, 'packing_factor' => 0.7],
    'nasi_goreng' => ['sugar_rate' => 2.0, 'salt_rate' => 1.0, 'fat_rate' => 5.0, 'sat_fat_rate' => 2.0, 'thickness_cm' => 3.0, 'density_g_cm3' => 0.7, 'packing_factor' => 0.7],
    'mie_goreng' => ['sugar_rate' => 3.0, 'salt_rate' => 1.3, 'fat_rate' => 9.0, 'sat_fat_rate' => 3.6, 'thickness_cm' => 2.5, 'density_g_cm3' => 0.45, 'packing_factor' => 0.6],
];

// Nilai netral - HANYA dipakai sebagai fallback TERAKHIR untuk kelas
// BENAR-BENAR baru kalau estimasi Gemini (gemini_estimate_tkpi(), lihat
// _tkpi_estimate_or_fallback() di bawah) GAGAL dipanggil (mis. API key
// belum diisi, Gemini timeout/error) - supaya pipeline tetap jalan tanpa
// crash walau dengan angka 0 yang kurang ideal, bukan sengaja dipakai
// sebagai default utama seperti versi sebelumnya.
const TKPI_NEUTRAL_DEFAULT = [
    'sugar_rate' => 0.0, 'salt_rate' => 0.0, 'fat_rate' => 0.0, 'sat_fat_rate' => 0.0,
    'thickness_cm' => 2.0, 'density_g_cm3' => 0.8, 'packing_factor' => 0.8,
];

/**
 * _tkpi_clamp() - batasi satu angka hasil estimasi Gemini ke rentang wajar
 * secara fisik/gizi, supaya kalau Gemini "halusinasi" angka ekstrem (mis.
 * fat_rate 500), GGL yang dihitung tidak jadi rusak parah - estimasi tetap
 * boleh kasar, tapi tidak boleh di luar batas yang masuk akal.
 */
function _tkpi_clamp(float $value, float $min, float $max): float {
    return max($min, min($max, $value));
}

/**
 * _tkpi_sanitize_estimate() - validasi & clamp 6 field hasil
 * gemini_estimate_tkpi() ke rentang fisik/gizi wajar sebelum dipakai/
 * disimpan permanen. Rentang dipilih longgar (bukan ketat) - tujuannya
 * cuma jaring pengaman dari angka yang jelas tidak masuk akal, bukan
 * membatasi variasi estimasi yang wajar.
 */
function _tkpi_sanitize_estimate(array $params): array {
    $fat_rate = _tkpi_clamp($params['fat_rate'], 0.0, 90.0);
    // sat_fat_rate WAJIB <= fat_rate secara fisik (lemak jenuh adalah
    // sebagian dari lemak total) - clamp ke $fat_rate sebagai batas atas,
    // bukan cuma 90.0, supaya Gemini tidak bisa "halusinasi" lemak jenuh
    // lebih besar dari lemak total.
    $sat_fat_rate = _tkpi_clamp($params['sat_fat_rate'] ?? 0.0, 0.0, $fat_rate);
    return [
        'sugar_rate' => _tkpi_clamp($params['sugar_rate'], 0.0, 90.0),
        'salt_rate' => _tkpi_clamp($params['salt_rate'], 0.0, 20.0),
        'fat_rate' => $fat_rate,
        'sat_fat_rate' => $sat_fat_rate,
        'thickness_cm' => _tkpi_clamp($params['thickness_cm'], 0.2, 8.0),
        'density_g_cm3' => _tkpi_clamp($params['density_g_cm3'], 0.15, 1.5),
        'packing_factor' => _tkpi_clamp($params['packing_factor'], 0.3, 1.0),
    ];
}

/**
 * _tkpi_estimate_or_fallback() - coba minta estimasi Gemini untuk SATU
 * class_name baru (berbasis nama saja, lihat gemini_estimate_tkpi()).
 * Kalau gagal (API key kosong, error jaringan, response tidak valid),
 * fallback SENYAP ke TKPI_NEUTRAL_DEFAULT (nol) - pipeline tetap jalan,
 * cuma kelas itu tidak dapat estimasi awal (sama seperti perilaku lama).
 *
 * @return array{params: array, estimated: bool}
 */
function _tkpi_estimate_or_fallback(string $class_name): array {
    $result = gemini_estimate_tkpi($class_name);
    if ($result['ok'] && $result['params'] !== null) {
        return ['params' => _tkpi_sanitize_estimate($result['params']), 'estimated' => true];
    }
    return ['params' => TKPI_NEUTRAL_DEFAULT, 'estimated' => false];
}

const TKPI_AUTO_DISCOVERED_FILE = __DIR__ . '/tkpi_auto_discovered.php';

/**
 * &_tkpi_auto_cache() - cache in-memory (per-request) isi
 * tkpi_auto_discovered.php, dikembalikan BY REFERENCE supaya get_tkpi()
 * bisa langsung nambah entri baru ke cache ini tanpa baca ulang file -
 * penting untuk kasus 2 instance kelas baru yang SAMA di FOTO yang SAMA
 * (mis. 2x "sayur_lodeh" terdeteksi) - instance kedua harus lihat entri
 * yang baru saja ditambah instance pertama, bukan nulis file dua kali.
 */
function &_tkpi_auto_cache(): array {
    static $cache = null;
    if ($cache === null) {
        $loaded = file_exists(TKPI_AUTO_DISCOVERED_FILE) ? (include TKPI_AUTO_DISCOVERED_FILE) : [];
        $cache = is_array($loaded) ? $loaded : [];
    }
    return $cache;
}

/**
 * _tkpi_format_php_array() - format array asosiatif jadi teks kode PHP
 * gaya SAMA seperti TKPI_DUMMY di atas (satu baris per kelas, gampang
 * dibaca & diedit manual) - BUKAN var_export() bawaan yang formatnya
 * verbose/gaya array(...) lama.
 */
function _tkpi_format_php_array(array $data): string {
    $lines = ["["];
    foreach ($data as $class_name => $params) {
        $parts = [];
        foreach ($params as $k => $v) {
            $parts[] = "'$k' => " . var_export($v, true);
        }
        $lines[] = "    " . var_export($class_name, true) . " => [" . implode(', ', $parts) . "],";
    }
    $lines[] = "]";
    return implode("\n", $lines);
}

/**
 * _tkpi_persist_new_class() - tulis kelas baru ke tkpi_auto_discovered.php
 * supaya (1) scan berikutnya untuk kelas yang sama pakai nilai yang SAMA
 * persis, bukan di-generate ulang tiap kali, dan (2) developer bisa buka
 * & edit file itu kapan saja begitu data TKPI asli sudah ada.
 *
 * flock() EXCLUSIVE dipakai karena 2 request PHP bisa jalan bersamaan
 * (2 user scan di waktu hampir sama, masing-masing nemu kelas baru) -
 * tanpa lock, request kedua yang telat baca-tulis bisa menimpa balik
 * tulisan request pertama (lost update).
 *
 * Ditulis ke file SEMENTARA dulu baru rename() ke nama asli (atomic di
 * mayoritas filesystem Linux) - supaya kalau proses ini terhenti di
 * tengah jalan (mis. PHP timeout), file tkpi_auto_discovered.php yang
 * LAMA tidak jadi rusak/setengah-tertulis.
 *
 * Gagal menulis (mis. direktori read-only di hosting shared) SENGAJA
 * tidak menghentikan request - kelas itu tetap dapat nilai (estimasi atau
 * netral) untuk scan ini, cuma tidak tersimpan permanen (akan "ditemukan
 * ulang" & coba ditulis lagi di scan berikutnya). Konsisten dengan
 * filosofi gagal-senyap yang sudah dipakai di food_visualization.php soal
 * GD tidak aktif.
 *
 * @param bool $estimated true kalau $params berasal dari estimasi Gemini
 *   (gemini_estimate_tkpi()), false kalau fallback netral (nol) karena
 *   estimasi gagal dipanggil - disimpan sebagai field ke-7 'estimated' di
 *   file supaya developer tahu mana yang PERLU dicek/dikoreksi (baik yang
 *   masih netral MAUPUN yang sudah estimasi AI, keduanya belum data TKPI
 *   resmi) vs yang sudah pernah diedit manual (developer menghapus/ubah
 *   field 'estimated' saat mengedit, atau biarkan saja - field ini murni
 *   informatif, TIDAK dipakai untuk keputusan lain di get_tkpi()).
 */
function _tkpi_persist_new_class(string $class_name, array $params, bool $estimated): void {
    $lock_fp = @fopen(TKPI_AUTO_DISCOVERED_FILE . '.lock', 'c');
    if ($lock_fp === false || !flock($lock_fp, LOCK_EX)) {
        if ($lock_fp !== false) fclose($lock_fp);
        return;
    }

    // Baca ULANG dari disk (bukan cache in-memory) DI DALAM lock - kelas
    // ini mungkin barusan ditulis request lain persis saat kita menunggu
    // giliran lock, jadi cache in-memory kita bisa sudah basi.
    $current = file_exists(TKPI_AUTO_DISCOVERED_FILE) ? (include TKPI_AUTO_DISCOVERED_FILE) : [];
    if (!is_array($current)) {
        $current = [];
    }
    // Tulis kalau: (a) kelas ini BENAR-BENAR belum pernah ada, ATAU
    // (b) entri yang sudah ada masih kegagalan lama (nol, belum diedit
    // manual) DAN estimasi kali ini BERHASIL - timpa nol lama itu dengan
    // angka baru. Entri yang sudah pernah berhasil ATAU sudah diedit
    // manual developer TIDAK PERNAH ditimpa di sini.
    $shouldWrite = !isset($current[$class_name])
        || (_tkpi_is_stale_failed_estimate($current[$class_name]) && $estimated);
    if ($shouldWrite) {
        $current[$class_name] = $params + ['estimated' => $estimated];
        $php_code = "<?php\n"
            . "/**\n"
            . " * tkpi_auto_discovered.php - kelas makanan BARU yang ditemukan Gemini,\n"
            . " * di luar daftar kurasi manual di tkpi_data.php (TKPI_DUMMY). Nilai di\n"
            . " * bawah adalah ESTIMASI AWAL dari Gemini (berbasis nama kelas saja, lihat\n"
            . " * gemini_estimate_tkpi() di gemini_client.php) saat pertama kali kelas ini\n"
            . " * ditemukan - field 'estimated' => true menandai itu; 'estimated' => false\n"
            . " * berarti estimasi GAGAL dipanggil saat itu (fallback netral, semua 0).\n"
            . " * EDIT LANGSUNG angka-angkanya di sini begitu data TKPI resmi untuk kelas\n"
            . " * tsb sudah ada/dicek - boleh hapus atau biarkan field 'estimated', tidak\n"
            . " * berpengaruh ke perhitungan (murni informatif). TIDAK perlu ubah kode lain\n"
            . " * (get_tkpi() di tkpi_data.php baca file ini duluan sebelum minta estimasi\n"
            . " * baru). File ini di-generate/di-append otomatis oleh\n"
            . " * _tkpi_persist_new_class() - aman untuk di-commit ke git seperti file\n"
            . " * biasa, dan aman diedit manual kapan saja (formatnya array PHP biasa,\n"
            . " * sama seperti TKPI_DUMMY).\n"
            . " */\n"
            . "return " . _tkpi_format_php_array($current) . ";\n";

        $tmp_file = TKPI_AUTO_DISCOVERED_FILE . '.tmp';
        if (file_put_contents($tmp_file, $php_code) !== false) {
            rename($tmp_file, TKPI_AUTO_DISCOVERED_FILE);
        }
    }

    flock($lock_fp, LOCK_UN);
    fclose($lock_fp);
}

/**
 * _tkpi_is_stale_failed_estimate() - true kalau entri auto-discovered ini
 * MASIH hasil kegagalan estimasi Gemini yang PERTAMA KALI (belum pernah
 * berhasil, dan belum pernah diedit manual oleh developer) - layak dicoba
 * estimasi ulang. Dideteksi lewat DUA sinyal sekaligus (bukan cuma satu)
 * supaya tidak salah timpa data asli:
 * 1. Field 'estimated' MASIH ADA dan persis `false` - ini ditulis OTOMATIS
 *    oleh _tkpi_persist_new_class() cuma untuk kegagalan. Developer yang
 *    edit manual biasanya menghapus field ini (lihat catatan di
 *    tkpi_auto_discovered.php) - begitu field ini hilang, entri dianggap
 *    "sudah disentuh manusia" dan TIDAK akan pernah dicoba ulang lagi,
 *    apapun isi angkanya.
 * 2. KETIGA rate (sugar/salt/fat) masih persis 0.0 - ciri khas fallback
 *    netral (TKPI_NEUTRAL_DEFAULT). Makanan asli (baik hasil edit manual
 *    maupun hasil estimasi Gemini yang berhasil) nyaris tidak pernah
 *    punya ketiganya 0.0 sekaligus.
 */
function _tkpi_is_stale_failed_estimate(array $cached): bool {
    if (($cached['estimated'] ?? null) !== false) {
        return false;
    }
    return (float) ($cached['sugar_rate'] ?? 0) === 0.0
        && (float) ($cached['salt_rate'] ?? 0) === 0.0
        && (float) ($cached['fat_rate'] ?? 0) === 0.0;
}

/**
 * get_tkpi() - urutan pencarian nilai gizi untuk satu class_name:
 * 1. TKPI_DUMMY   - kurasi manual di file ini, PALING dipercaya (known=true).
 * 2. tkpi_auto_discovered.php - kelas yang PERNAH ditemukan sebelumnya DAN
 *    entrinya bukan kegagalan lama (lihat _tkpi_is_stale_failed_estimate())
 *    - entah masih estimasi Gemini apa adanya, atau sudah diedit developer
 *    dengan data TKPI asli (known TETAP false - file ini bukan kurasi
 *    manual di tkpi_data.php - tapi auto_discovered=true menandakan "sudah
 *    pernah dilihat sistem, cek/isi datanya di tkpi_auto_discovered.php").
 * 3. BENAR-BENAR baru (ATAU entri lama yang masih kegagalan/nol) - MINTA
 *    ESTIMASI ke Gemini (gemini_estimate_tkpi(), berbasis nama kelas)
 *    supaya langsung ada angka yang masuk akal untuk ditampilkan, bukan
 *    nol - fallback ke nilai netral kalau estimasi gagal dipanggil (lagi).
 *    Hasilnya SIMPAN ke (2) supaya scan berikutnya untuk kelas yang sama
 *    konsisten (tidak minta estimasi ulang, KECUALI kalau gagal lagi) &
 *    developer bisa temukan+koreksi di tkpi_auto_discovered.php kapan saja.
 */
function get_tkpi(string $class_name): array {
    if (isset(TKPI_DUMMY[$class_name])) {
        return TKPI_DUMMY[$class_name] + ['known' => true, 'auto_discovered' => false, 'estimated' => false];
    }

    $cache = &_tkpi_auto_cache();
    if (isset($cache[$class_name]) && !_tkpi_is_stale_failed_estimate($cache[$class_name])) {
        // Entri LAMA di tkpi_auto_discovered.php (ditulis sebelum revisi
        // sat_fat_rate ini) belum punya key ini sama sekali - fallback ke
        // 0.0 (bukan estimasi ke fat_rate, supaya jelas ketahuan di UI/log
        // sebagai "belum ada datanya" alih-alih angka yang seolah-olah
        // valid) sambil menunggu class ini di-refresh manual.
        return $cache[$class_name] + ['sat_fat_rate' => 0.0] + ['known' => false, 'auto_discovered' => true, 'estimated' => false];
    }

    // Entri belum ada SAMA SEKALI, ATAU sudah ada tapi masih kegagalan
    // lama (nol, belum pernah diedit) - coba minta estimasi Gemini
    // (lagi). Kalau kali ini berhasil, ini akan MENIMPA entri nol yang
    // lama - lihat _tkpi_persist_new_class().
    $estimate = _tkpi_estimate_or_fallback($class_name);
    $cache[$class_name] = $estimate['params'] + ['estimated' => $estimate['estimated']];
    _tkpi_persist_new_class($class_name, $estimate['params'], $estimate['estimated']);
    return $estimate['params'] + ['known' => false, 'auto_discovered' => true, 'estimated' => $estimate['estimated']];
}
