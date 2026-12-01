<?php
require_once __DIR__ . '/../config.php';

/**
 * timeutils.php - setara timeutils.py. Semua timestamp di database disimpan
 * sebagai UTC naive (format 'Y-m-d H:i:s' tanpa info timezone), tapi
 * pengguna app ini di WITA (UTC+8). Fungsi di sini WAJIB dipakai setiap kali
 * butuh "hari ini" / batas tanggal kalender, supaya konsisten dengan versi
 * Python (lihat catatan panjang di timeutils.py asli soal kenapa ini penting).
 */

/** today_local() - tanggal kalender HARI INI menurut WITA, format 'Y-m-d'. */
function today_local(): string {
    $dt = new DateTime('now', new DateTimeZone('UTC'));
    $dt->setTimezone(new DateTimeZone(LOCAL_TZ_OFFSET));
    return $dt->format('Y-m-d');
}

/**
 * local_day_bounds_utc() - batas satu hari kalender WITA (00:00:00 -
 * 23:59:59), dikonversi & dikembalikan sebagai string UTC 'Y-m-d H:i:s'
 * supaya bisa langsung dipakai di WHERE ... BETWEEN pada kolom UTC naive.
 *
 * @param string $localDate format 'Y-m-d'
 * @return array{0: string, 1: string} [start_utc, end_utc]
 */
function local_day_bounds_utc(string $localDate): array {
    $start = new DateTime($localDate . ' 00:00:00', new DateTimeZone(LOCAL_TZ_OFFSET));
    $end = new DateTime($localDate . ' 23:59:59', new DateTimeZone(LOCAL_TZ_OFFSET));
    $start->setTimezone(new DateTimeZone('UTC'));
    $end->setTimezone(new DateTimeZone('UTC'));
    return [$start->format('Y-m-d H:i:s'), $end->format('Y-m-d H:i:s')];
}

/**
 * local_date_of() - tanggal kalender WITA dari sebuah datetime UTC naive
 * (mis. kolom scanned_at), format 'Y-m-d'.
 */
function local_date_of(string $utcDatetime): string {
    $dt = new DateTime($utcDatetime, new DateTimeZone('UTC'));
    $dt->setTimezone(new DateTimeZone(LOCAL_TZ_OFFSET));
    return $dt->format('Y-m-d');
}

/**
 * current_time_bucket_label() - [DIREKONSTRUKSI Des 2026, versi server
 * asli hilang] label waktu SAAT INI menurut WITA, dipakai
 * api/chat/greeting.php supaya sapaan proaktif Gemini sesuai waktu
 * (mis. ajakan sarapan di pagi hari). Rentang jam mengikuti default
 * jadwal pengingat makan di Android (MealReminderPrefs.kt: 07:00 / 12:00 /
 * 18:00).
 *
 * @return string mis. "pagi (waktu sarapan), pukul 07:15 WITA"
 */
function current_time_bucket_label(): string {
    $dt = new DateTime('now', new DateTimeZone('UTC'));
    $dt->setTimezone(new DateTimeZone(LOCAL_TZ_OFFSET));
    $hour = (int) $dt->format('G');

    if ($hour >= 4 && $hour < 10) {
        $bucket = 'pagi (waktu sarapan)';
    } elseif ($hour >= 10 && $hour < 15) {
        $bucket = 'siang (waktu makan siang)';
    } elseif ($hour >= 15 && $hour < 18) {
        $bucket = 'sore (waktu camilan sore)';
    } elseif ($hour >= 18 && $hour < 22) {
        $bucket = 'malam (waktu makan malam)';
    } else {
        $bucket = 'larut malam (sebaiknya tidak makan berat)';
    }

    return $bucket . ', pukul ' . $dt->format('H:i') . ' WITA';
}
