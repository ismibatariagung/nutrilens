<?php
require_once __DIR__ . '/daily_limit.php';
require_once __DIR__ . '/timeutils.php';

/**
 * chat_context.php - rangkum data pengguna (profil kesehatan, batas
 * harian, konsumsi hari ini, riwayat Food Diary terakhir, bacaan sensor
 * terbaru) jadi SATU blok teks yang disisipkan ke prompt Gemini (chat
 * teks & rekomendasi menu). Ini yang membuat chatbot bisa "menjawab
 * berdasarkan riwayat masing-masing pengguna" TANPA memberi Gemini akses
 * database langsung (retrieval dilakukan di PHP, bukan lewat tool-calling)
 * - lebih murah, lebih mudah diaudit, dan tidak butuh perubahan apapun
 * pada lib/gemini_client.php atau endpoint scan yang sudah ada.
 */
function build_user_nutrition_context(PDO $pdo, int $user_id): string {
    $lines = [];

    // ---- Profil kesehatan ----
    $stmt = $pdo->prepare('SELECT * FROM health_profile WHERE user_id = ?');
    $stmt->execute([$user_id]);
    $profile = $stmt->fetch();

    $stmt = $pdo->prepare('SELECT name FROM users WHERE id = ?');
    $stmt->execute([$user_id]);
    $user = $stmt->fetch();
    $lines[] = 'Nama pengguna: ' . ($user['name'] ?? '(tidak diketahui)');

    if ($profile) {
        $kondisi = [];
        if ($profile['has_diabetes']) $kondisi[] = 'riwayat diabetes';
        if ($profile['has_hipertensi']) $kondisi[] = 'riwayat hipertensi';
        if ($profile['has_kolesterol_tinggi']) $kondisi[] = 'riwayat kolesterol tinggi';
        if ($profile['has_penyakit_jantung']) $kondisi[] = 'riwayat penyakit jantung';
        $lines[] = 'Kondisi kesehatan (riwayat): ' . (!empty($kondisi) ? implode(', ', $kondisi) : 'tidak ada riwayat khusus tercatat');

        if ($profile['height_cm'] && $profile['weight_kg']) {
            $bmi = calculate_bmi((float) $profile['height_cm'], (float) $profile['weight_kg']);
            $lines[] = 'Tinggi/berat badan: ' . $profile['height_cm'] . ' cm / ' . $profile['weight_kg'] . ' kg' .
                ($bmi !== null ? ' (BMI ' . round($bmi, 1) . ')' : '');
        }
    } else {
        $lines[] = 'Kondisi kesehatan: profil kesehatan belum diisi pengguna.';
    }

    // ---- Bacaan sensor terbaru (per metrik, sama seperti daily_limit.php) ----
    $stmt = $pdo->prepare('SELECT gula_darah_mgdl, measured_at FROM sensor_readings WHERE user_id = ? AND gula_darah_mgdl IS NOT NULL ORDER BY measured_at DESC LIMIT 1');
    $stmt->execute([$user_id]);
    $gds = $stmt->fetch();
    if ($gds) {
        $lines[] = 'Gula darah terakhir diukur: ' . $gds['gula_darah_mgdl'] . ' mg/dL (pada ' . to_iso($gds['measured_at']) . ')';
    }
    $stmt = $pdo->prepare('SELECT tekanan_sistolik, tekanan_diastolik, measured_at FROM sensor_readings WHERE user_id = ? AND tekanan_sistolik IS NOT NULL ORDER BY measured_at DESC LIMIT 1');
    $stmt->execute([$user_id]);
    $td = $stmt->fetch();
    if ($td) {
        $lines[] = 'Tekanan darah terakhir diukur: ' . $td['tekanan_sistolik'] . '/' . $td['tekanan_diastolik'] . ' mmHg (pada ' . to_iso($td['measured_at']) . ')';
    }
    $stmt = $pdo->prepare('SELECT kolesterol_total_mgdl, measured_at FROM sensor_readings WHERE user_id = ? AND kolesterol_total_mgdl IS NOT NULL ORDER BY measured_at DESC LIMIT 1');
    $stmt->execute([$user_id]);
    $kol = $stmt->fetch();
    if ($kol) {
        $lines[] = 'Kolesterol total terakhir diukur: ' . $kol['kolesterol_total_mgdl'] . ' mg/dL (pada ' . to_iso($kol['measured_at']) . ')';
    }

    // ---- Batas harian + konsumsi hari ini ----
    $limit = get_daily_limit($pdo, $user_id);
    $today = today_local();
    [$start, $end] = local_day_bounds_utc($today);

    $stmt = $pdo->prepare('SELECT * FROM food_diary WHERE user_id = ? AND scanned_at BETWEEN ? AND ? ORDER BY scanned_at ASC');
    $stmt->execute([$user_id, $start, $end]);
    $today_entries = $stmt->fetchAll();

    $consumed = ['gula_g' => 0.0, 'garam_g' => 0.0, 'lemak_g' => 0.0];
    foreach ($today_entries as $e) {
        $consumed['gula_g'] += (float) $e['gula_g'];
        $consumed['garam_g'] += (float) $e['garam_g'];
        $consumed['lemak_g'] += (float) $e['lemak_g'];
    }

    $lines[] = sprintf(
        'Batas harian: gula %.1fg, garam %.1fg, lemak %.1fg.',
        $limit['gula_g'], $limit['garam_g'], $limit['lemak_g']
    );
    $lines[] = sprintf(
        'Sudah dikonsumsi HARI INI (%s): gula %.1fg (sisa %.1fg), garam %.1fg (sisa %.1fg), lemak %.1fg (sisa %.1fg).',
        $today,
        $consumed['gula_g'], max(0, $limit['gula_g'] - $consumed['gula_g']),
        $consumed['garam_g'], max(0, $limit['garam_g'] - $consumed['garam_g']),
        $consumed['lemak_g'], max(0, $limit['lemak_g'] - $consumed['lemak_g'])
    );

    if (!empty($limit['warnings'])) {
        $lines[] = 'Peringatan kesehatan aktif: ' . implode(' | ', $limit['warnings']);
    }

    if (empty($today_entries)) {
        $lines[] = 'Belum ada makanan yang di-scan/dicatat hari ini.';
    } else {
        $names = array_map(fn($e) => $e['food_name'] . ' (level ' . ($e['nutri_level'] ?? '?') . ')', $today_entries);
        $lines[] = 'Makanan yang sudah dicatat hari ini: ' . implode(', ', $names) . '.';
    }

    // ---- 5 entri Food Diary terakhir sebelum hari ini (riwayat singkat) ----
    $stmt = $pdo->prepare('SELECT food_name, nutri_level, scanned_at FROM food_diary WHERE user_id = ? AND scanned_at < ? ORDER BY scanned_at DESC LIMIT 5');
    $stmt->execute([$user_id, $start]);
    $recent = $stmt->fetchAll();
    if (!empty($recent)) {
        $recent_names = array_map(
            fn($e) => $e['food_name'] . ' (level ' . ($e['nutri_level'] ?? '?') . ', ' . local_date_of($e['scanned_at']) . ')',
            $recent
        );
        $lines[] = 'Riwayat makanan sebelum hari ini (terbaru dulu, maks 5): ' . implode(', ', $recent_names) . '.';
    }

    // ---- Rekap TOTAL konsumsi GGL per HARI, 7 hari terakhir SEBELUM hari
    // ini - INI YANG DIPAKAI untuk jawab pertanyaan semacam "kemarin gula
    // saya berlebih tidak?"/"hari Senin gimana?". Daftar nama makanan di
    // atas SAJA TIDAK CUKUP buat itu (model tidak boleh menjumlahkan
    // sendiri dari nama-nama makanan - rawan salah hitung/mengarang),
    // makanya PHP yang menjumlahkan di sini, per tanggal kalender lokal
    // (WITA), dan langsung dibandingkan ke batas harian supaya modelnya
    // tinggal MENYALIN status "aman"/"melebihi" yang sudah pasti benar.
    $eight_days_ago_start = gmdate('Y-m-d H:i:s', time() - 8 * 86400);
    $stmt = $pdo->prepare('SELECT scanned_at, gula_g, garam_g, lemak_g FROM food_diary WHERE user_id = ? AND scanned_at >= ? AND scanned_at < ? ORDER BY scanned_at ASC');
    $stmt->execute([$user_id, $eight_days_ago_start, $start]);

    $daily_totals = []; // 'Y-m-d' (lokal) => ['gula_g'=>, 'garam_g'=>, 'lemak_g'=>]
    foreach ($stmt->fetchAll() as $row) {
        $date = local_date_of($row['scanned_at']);
        if (!isset($daily_totals[$date])) {
            $daily_totals[$date] = ['gula_g' => 0.0, 'garam_g' => 0.0, 'lemak_g' => 0.0];
        }
        $daily_totals[$date]['gula_g'] += (float) $row['gula_g'];
        $daily_totals[$date]['garam_g'] += (float) $row['garam_g'];
        $daily_totals[$date]['lemak_g'] += (float) $row['lemak_g'];
    }

    if (!empty($daily_totals)) {
        $lines[] = sprintf(
            'Total konsumsi GGL per HARI, 7 hari terakhir SEBELUM hari ini (dibandingkan batas harian SAAT INI - gula %.1fg, garam %.1fg, lemak %.1fg; catatan: batas di tanggal tersebut bisa saja sedikit berbeda kalau kondisi kesehatan/hasil sensor berubah sejak itu, tapi ini rujukan terbaik yang ada):',
            $limit['gula_g'], $limit['garam_g'], $limit['lemak_g']
        );
        foreach (array_reverse($daily_totals, true) as $date => $totals) { // tanggal terbaru (kemarin) duluan
            $over = [];
            if ($totals['gula_g'] > $limit['gula_g']) $over[] = 'gula';
            if ($totals['garam_g'] > $limit['garam_g']) $over[] = 'garam';
            if ($totals['lemak_g'] > $limit['lemak_g']) $over[] = 'lemak';
            $status = empty($over) ? 'dalam batas aman' : ('MELEBIHI batas ' . implode(' & ', $over));
            $lines[] = sprintf(
                '- %s: gula %.1fg, garam %.1fg, lemak %.1fg (%s)',
                $date, $totals['gula_g'], $totals['garam_g'], $totals['lemak_g'], $status
            );
        }
    } else {
        $lines[] = 'Tidak ada data konsumsi tercatat 7 hari terakhir sebelum hari ini - kalau ditanya soal hari-hari itu, jawab jujur belum ada catatannya, jangan mengarang angka.';
    }

    return implode("\n", $lines);
}
