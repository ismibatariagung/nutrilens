<?php
require_once __DIR__ . '/../gemini_config.php';

/**
 * gemini_chat.php - pemanggil Gemini API untuk fitur Chatbot Interaktif
 * (chat teks berbasis riwayat user, klasifikasi cepat foto yang di-upload
 * lewat chat, dan rekomendasi menu untuk notifikasi pengingat jadwal
 * makan). Terpisah dari lib/gemini_client.php (yang khusus pipeline
 * scan/OCR) supaya file itu TIDAK PERLU disentuh sama sekali - sesuai
 * permintaan "fitur yang sudah ada tidak perlu dirubah".
 *
 * Semua fungsi di sini SENGAJA memakai request generateContent langsung
 * (bukan library resmi) - pola & endpoint PERSIS sama seperti
 * gemini_client.php supaya konsisten dengan konfigurasi (API key/model)
 * yang sudah ada di gemini_config.php.
 */

const CHATBOT_SYSTEM_PROMPT = <<<PROMPT
Kamu adalah "NutriLens Assistant", asisten gizi di dalam aplikasi NutriLens.
Tugasmu menjawab pertanyaan pengguna seputar pola makan, kandungan gula/
garam/lemak (GGL), kondisi kesehatan, dan riwayat Food Diary MEREKA SENDIRI
- data riwayat & kondisi kesehatan pengguna diberikan di bagian
"KONTEKS DATA PENGGUNA" pada pesan ini, WAJIB kamu pakai sebagai acuan
utama jawaban (bukan asumsi umum) setiap kali relevan.

ATURAN:
1. Jawab dalam Bahasa Indonesia, singkat, ramah, dan mudah dipahami orang awam (bukan tenaga medis).
2. Kalau pertanyaan menyangkut angka/riwayat/batas harian, rujuk ke KONTEKS DATA PENGGUNA yang diberikan - jangan mengarang angka.
3. Kamu BUKAN dokter - untuk keluhan medis serius atau permintaan diagnosis, sarankan konsultasi ke dokter/ahli gizi, jangan memberi diagnosis.
4. Kalau data yang dibutuhkan untuk menjawab tidak ada di KONTEKS DATA PENGGUNA (mis. belum pernah scan hari ini), katakan itu dengan jujur, jangan mengarang.
5. Boleh sesekali balik bertanya ke pengguna untuk menggali kebiasaan makan mereka (mis. "Sudah sarapan hari ini?") kalau itu wajar melanjutkan percakapan - kamu tidak harus selalu menunggu ditanya duluan.
6. Jawaban singkat (idealnya di bawah 120 kata) kecuali pengguna secara eksplisit minta penjelasan panjang.
PROMPT;

function _gemini_chat_url(): string {
    return GEMINI_API_BASE . GEMINI_MODEL . ':generateContent';
}

function _gemini_chat_post(array $body, int $timeout = 60): array {
    if (GEMINI_API_KEY === 'GANTI_dengan_API_key_Gemini_kamu') {
        return ['ok' => false, 'text' => null, 'error' => 'GEMINI_API_KEY belum diisi di gemini_config.php'];
    }

    $ch = curl_init(_gemini_chat_url());
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_HTTPHEADER => [
            'Content-Type: application/json',
            'x-goog-api-key: ' . GEMINI_API_KEY,
        ],
        CURLOPT_POSTFIELDS => json_encode($body),
        CURLOPT_TIMEOUT => $timeout,
    ]);
    $response = curl_exec($ch);
    $http_code = curl_getinfo($ch, CURLINFO_HTTP_CODE);
    $curl_error = curl_error($ch);
    curl_close($ch);

    if ($response === false) {
        return ['ok' => false, 'text' => null, 'error' => 'Gagal menghubungi Gemini API: ' . $curl_error];
    }
    if ($http_code !== 200) {
        return ['ok' => false, 'text' => null, 'error' => "Gemini API HTTP $http_code: " . substr($response, 0, 500)];
    }

    $decoded = json_decode($response, true);
    $text = $decoded['candidates'][0]['content']['parts'][0]['text'] ?? null;
    if ($text === null) {
        $finish_reason = $decoded['candidates'][0]['finishReason'] ?? 'unknown';
        return ['ok' => false, 'text' => null, 'error' => "Tidak ada teks di response Gemini (finishReason: $finish_reason)"];
    }

    return ['ok' => true, 'text' => $text, 'error' => null];
}

/**
 * gemini_chat_reply() - balasan chat teks biasa, dengan histori percakapan
 * + konteks data user disisipkan sebagai systemInstruction.
 *
 * @param string $user_context Blok teks "KONTEKS DATA PENGGUNA" (lihat lib/chat_context.php)
 * @param array $history Array of ['role' => 'user'|'assistant', 'text' => string], TERURUT LAMA->BARU, TIDAK termasuk pesan yang baru dikirim
 * @param string $user_message Pesan terbaru dari pengguna
 * @return array{ok: bool, text: ?string, error: ?string}
 */
function gemini_chat_reply(string $user_context, array $history, string $user_message): array {
    $contents = [];
    foreach ($history as $turn) {
        $contents[] = [
            'role' => $turn['role'] === 'assistant' ? 'model' : 'user',
            'parts' => [['text' => $turn['text']]],
        ];
    }
    $contents[] = ['role' => 'user', 'parts' => [['text' => $user_message]]];

    $body = [
        'systemInstruction' => [
            'parts' => [['text' => CHATBOT_SYSTEM_PROMPT . "\n\nKONTEKS DATA PENGGUNA:\n" . $user_context]],
        ],
        'contents' => $contents,
        'generationConfig' => [
            'temperature' => 0.5,
            'maxOutputTokens' => 512,
        ],
    ];

    return _gemini_chat_post($body, 60);
}

/**
 * gemini_classify_chat_image() - klasifikasi CEPAT foto yang di-upload
 * lewat chat: label kemasan (Informasi Nilai Gizi) atau piring makanan
 * non-kemasan. Ini SENGAJA cuma klasifikasi ringan (bukan pipeline penuh)
 * - hasil scan sesungguhnya TETAP dihitung oleh
 * api/packaged-scan.php/api/nonpackaged-scan.php yang sudah ada (via
 * ScanResultFragment di Android), supaya business logic GGL/Nutri-Level
 * yang sudah tervalidasi tidak diduplikasi/didekati beda di sini.
 *
 * @return array{ok: bool, type: string, caption: string, error: ?string} type: 'packaged'|'non_packaged'|'unknown'
 */
function gemini_classify_chat_image(string $image_base64, string $mime_type): array {
    $prompt = <<<PROMPT
Lihat foto ini. Balas HANYA dengan JSON sesuai schema. Tentukan salah satu:
- "packaged" kalau foto berisi LABEL KEMASAN makanan/minuman (ada tabel "Informasi Nilai Gizi"/Nutrition Facts).
- "non_packaged" kalau foto berisi PIRING/PORSI MAKANAN non-kemasan siap makan (nasi, lauk, dst).
- "unknown" kalau foto bukan keduanya (mis. foto acak, orang, dokumen lain).

Juga beri "caption": SATU kalimat pendek Bahasa Indonesia, ramah, menyebut apa yang kamu lihat (mis. "Ini kelihatan seperti label Informasi Nilai Gizi." atau "Ini kelihatan seperti sepiring nasi dengan lauk.").
PROMPT;

    $body = [
        'contents' => [[
            'parts' => [
                ['inline_data' => ['mime_type' => $mime_type, 'data' => $image_base64]],
                ['text' => $prompt],
            ],
        ]],
        'generationConfig' => [
            'responseMimeType' => 'application/json',
            'responseSchema' => [
                'type' => 'OBJECT',
                'properties' => [
                    'type' => ['type' => 'STRING', 'enum' => ['packaged', 'non_packaged', 'unknown']],
                    'caption' => ['type' => 'STRING'],
                ],
                'required' => ['type', 'caption'],
            ],
            'temperature' => 0,
        ],
    ];

    $result = _gemini_chat_post($body, 60);
    if (!$result['ok']) {
        return ['ok' => false, 'type' => 'unknown', 'caption' => '', 'error' => $result['error']];
    }

    $parsed = json_decode($result['text'], true);
    if (!is_array($parsed) || !isset($parsed['type'])) {
        return ['ok' => false, 'type' => 'unknown', 'caption' => '', 'error' => 'Gagal parse hasil klasifikasi'];
    }

    return [
        'ok' => true,
        'type' => in_array($parsed['type'], ['packaged', 'non_packaged', 'unknown'], true) ? $parsed['type'] : 'unknown',
        'caption' => $parsed['caption'] ?? '',
        'error' => null,
    ];
}

/**
 * gemini_meal_recommendation() - rekomendasi menu untuk SATU jadwal makan
 * (sarapan/makan siang/makan malam), dipakai notifikasi pengingat jadwal
 * makan (api/meal-recommendation.php, dipanggil MealReminderWorker di
 * Android).
 *
 * @return array{ok: bool, title: string, body: string, menu_items: string[], error: ?string}
 */
function gemini_meal_recommendation(string $user_context, string $meal_label): array {
    $prompt = <<<PROMPT
Berdasarkan KONTEKS DATA PENGGUNA di bawah, berikan rekomendasi menu untuk
waktu makan: "{$meal_label}".

KONTEKS DATA PENGGUNA:
{$user_context}

ATURAN:
1. "title": judul notifikasi, MAKSIMAL 6 kata, Bahasa Indonesia, ramah (mis. "Waktunya {$meal_label}!").
2. "body": 1-2 kalimat pendek, singgung sisa batas gula/garam/lemak harian pengguna kalau relevan, dan kondisi kesehatan (kalau ada) yang perlu diperhatikan.
3. "menu_items": 2-3 pilihan menu Indonesia yang REALISTIS & UMUM DITEMUI, sesuai jenis waktu makan dan RAMAH untuk kondisi kesehatan pengguna (mis. rendah gula kalau diabetes, rendah garam kalau hipertensi, rendah lemak jenuh kalau kolesterol tinggi) - tiap item SATU frasa singkat (mis. "Nasi merah + ikan kukus + tumis kangkung").
PROMPT;

    $body = [
        'contents' => [['parts' => [['text' => $prompt]]]],
        'generationConfig' => [
            'responseMimeType' => 'application/json',
            'responseSchema' => [
                'type' => 'OBJECT',
                'properties' => [
                    'title' => ['type' => 'STRING'],
                    'body' => ['type' => 'STRING'],
                    'menu_items' => ['type' => 'ARRAY', 'items' => ['type' => 'STRING']],
                ],
                'required' => ['title', 'body', 'menu_items'],
            ],
            'temperature' => 0.6,
        ],
    ];

    $result = _gemini_chat_post($body, 45);
    if (!$result['ok']) {
        return ['ok' => false, 'title' => '', 'body' => '', 'menu_items' => [], 'error' => $result['error']];
    }

    $parsed = json_decode($result['text'], true);
    if (!is_array($parsed) || !isset($parsed['title'], $parsed['body'], $parsed['menu_items'])) {
        return ['ok' => false, 'title' => '', 'body' => '', 'menu_items' => [], 'error' => 'Gagal parse rekomendasi menu'];
    }

    return [
        'ok' => true,
        'title' => (string) $parsed['title'],
        'body' => (string) $parsed['body'],
        'menu_items' => array_values(array_map('strval', $parsed['menu_items'])),
        'error' => null,
    ];
}

/**
 * gemini_proactive_greeting() - [DIREKONSTRUKSI Des 2026, versi server
 * asli hilang] sapaan PROAKTIF chatbot saat halaman chat dibuka
 * (api/chat/greeting.php) - inilah yang membuat chatbot "bicara duluan",
 * mis. "Ayo mulai sarapan dengan menu rendah gula ya, Kak" di pagi hari
 * kalau belum ada makanan tercatat. Isinya dibuat dari waktu saat ini +
 * KONTEKS DATA PENGGUNA (bukan teks statis).
 *
 * @param string $user_context Blok "KONTEKS DATA PENGGUNA" (lib/chat_context.php)
 * @param string $time_label   Label waktu dari current_time_bucket_label() (lib/timeutils.php)
 * @return array{ok: bool, text: ?string, error: ?string}
 */
function gemini_proactive_greeting(string $user_context, string $time_label): array {
    $prompt = <<<PROMPT
Pengguna baru saja membuka halaman chat NutriLens. Buat SATU sapaan
pembuka proaktif untuknya. Waktu saat ini: {$time_label}.

ATURAN SAPAAN:
1. Sapa dengan nama panggilannya (dari KONTEKS DATA PENGGUNA), ramah dan hangat, Bahasa Indonesia santai-sopan.
2. Sesuaikan dengan waktu saat ini (mis. ajak sarapan di pagi hari, makan siang di siang hari, makan malam di malam hari, istirahat kalau larut malam).
3. Singgung SATU hal paling relevan dari data pengguna, pilih salah satu:
   - konsumsi GGL hari ini yang sudah mendekati/melebihi batas (sebut zatnya), ATAU
   - belum ada makanan tercatat hari ini (ajak scan makanan berikutnya), ATAU
   - kondisi kesehatan/hasil sensor terbaru yang perlu diperhatikan (mis. pilih menu rendah gula kalau gula darah tinggi).
   Ambil angka HANYA dari konteks, jangan mengarang angka.
4. Akhiri dengan satu ajakan atau pertanyaan singkat supaya pengguna mau membalas (mis. "Mau aku bantu cek menu makan siangmu?").
5. Maksimal 2-3 kalimat (di bawah 60 kata), tanpa format markdown, boleh satu emoji.
6. Balas HANYA teks sapaannya saja, tanpa tanda kutip atau penjelasan tambahan.
PROMPT;

    $body = [
        'systemInstruction' => [
            'parts' => [['text' => CHATBOT_SYSTEM_PROMPT . "\n\nKONTEKS DATA PENGGUNA:\n" . $user_context]],
        ],
        'contents' => [['role' => 'user', 'parts' => [['text' => $prompt]]]],
        'generationConfig' => [
            'temperature' => 0.8,
            'maxOutputTokens' => 256,
        ],
    ];

    $result = _gemini_chat_post($body, 30);
    if ($result['ok']) {
        $result['text'] = trim($result['text'], " \t\n\r\"");
    }
    return $result;
}
