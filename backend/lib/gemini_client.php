<?php
require_once __DIR__ . '/../gemini_config.php';

/**
 * gemini_client.php - panggil Gemini API untuk membaca tabel Informasi
 * Nilai Gizi dari foto label kemasan, dan kembalikan sebagai ARRAY BARIS
 * TEKS (bukan angka gula/garam/lemak langsung).
 *
 * KENAPA begini (bukan minta Gemini langsung hitung gula/garam/lemak):
 * supaya business logic yang sudah divalidasi (prioritas Lemak Jenuh,
 * konversi Natrium->Garam, dst - lihat nutrient_parser.php) tetap yang
 * menentukan hasil akhir, bukan "penilaian" Gemini yang sulit diaudit.
 * Gemini di sini murni berperan sebagai OCR yang jauh lebih baik dari
 * PaddleOCR lama, terutama untuk teks Indonesia.
 */

const GEMINI_OCR_PROMPT = <<<PROMPT
Kamu bertugas membaca tabel "INFORMASI NILAI GIZI" (Nutrition Facts) dari foto label kemasan makanan/minuman Indonesia.

ATURAN PENTING:
1. Baca SETIAP baris tabel gizi apa adanya, PERSIS seperti tercetak. JANGAN menerjemahkan, membulatkan, mengoreksi, atau menghitung ulang angka apapun.
2. Setiap baris output harus menggabungkan nama nutrisi DAN nilainya dalam satu string, seperti tercetak berdampingan di label, contoh: "Lemak Total 7 g 10%", "Natrium 65 mg 3%", "Gula 15 g".
3. Sertakan SEMUA baris yang relevan: Gula/Sugar, Garam/Salt, Natrium/Sodium, Lemak Total/Total Fat, Lemak Jenuh/Saturated Fat, Lemak Trans/Trans Fat.
4. WAJIB sertakan juga baris/teks yang menyebutkan "Takaran Saji" (serving size, biasanya dalam ml atau gram) dan "Jumlah Sajian per Kemasan" (servings per package) kalau ada terlihat di foto - biasanya di bagian atas tabel.
5. Pertahankan format angka PERSIS seperti di foto (misal "2,5" tetap "2,5", jangan diubah jadi "2.5").
6. Kalau foto TIDAK menunjukkan tabel informasi nilai gizi sama sekali (foto makanan biasa, foto acak, dll), kembalikan array "lines" KOSONG.
7. Jangan menambahkan baris yang tidak benar-benar terlihat di foto. Jangan menebak nilai yang terpotong/tidak terbaca jelas - lebih baik lewati baris itu daripada menebak salah.
PROMPT;

function _gemini_response_schema(): array {
    return [
        'type' => 'OBJECT',
        'properties' => [
            'lines' => [
                'type' => 'ARRAY',
                'description' => 'Setiap elemen adalah satu baris dari tabel informasi nilai gizi, apa adanya seperti tercetak di foto.',
                'items' => ['type' => 'STRING'],
            ],
            'table_detected' => [
                'type' => 'BOOLEAN',
                'description' => 'true kalau tabel informasi nilai gizi terlihat di foto, false kalau tidak ada sama sekali.',
            ],
        ],
        'required' => ['lines', 'table_detected'],
    ];
}

/**
 * gemini_extract_nutrition_lines() - kirim foto ke Gemini, kembalikan
 * baris-baris teks tabel gizi.
 *
 * @return array{ok: bool, lines: string[], table_detected: bool, error: ?string}
 */
function gemini_extract_nutrition_lines(string $image_base64, string $mime_type): array {
    if (GEMINI_API_KEY === 'GANTI_dengan_API_key_Gemini_kamu') {
        return ['ok' => false, 'lines' => [], 'table_detected' => false, 'error' => 'GEMINI_API_KEY belum diisi di gemini_config.php'];
    }

    $url = GEMINI_API_BASE . GEMINI_MODEL . ':generateContent';

    $body = [
        'contents' => [[
            'parts' => [
                ['inline_data' => ['mime_type' => $mime_type, 'data' => $image_base64]],
                ['text' => GEMINI_OCR_PROMPT],
            ],
        ]],
        'generationConfig' => [
            'responseMimeType' => 'application/json',
            'responseSchema' => _gemini_response_schema(),
            'temperature' => 0, // deterministik - ini tugas baca teks, bukan tugas kreatif
        ],
    ];

    $ch = curl_init($url);
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_HTTPHEADER => [
            'Content-Type: application/json',
            'x-goog-api-key: ' . GEMINI_API_KEY,
        ],
        CURLOPT_POSTFIELDS => json_encode($body),
        CURLOPT_TIMEOUT => 120,
    ]);
    $response = curl_exec($ch);
    $http_code = curl_getinfo($ch, CURLINFO_HTTP_CODE);
    $curl_error = curl_error($ch);
    curl_close($ch);

    if ($response === false) {
        return ['ok' => false, 'lines' => [], 'table_detected' => false, 'error' => 'Gagal menghubungi Gemini API: ' . $curl_error];
    }
    if ($http_code !== 200) {
        return ['ok' => false, 'lines' => [], 'table_detected' => false, 'error' => "Gemini API mengembalikan HTTP $http_code: " . substr($response, 0, 500)];
    }

    $decoded = json_decode($response, true);
    if ($decoded === null) {
        return ['ok' => false, 'lines' => [], 'table_detected' => false, 'error' => 'Response Gemini bukan JSON valid: ' . substr($response, 0, 500)];
    }

    $text = $decoded['candidates'][0]['content']['parts'][0]['text'] ?? null;
    if ($text === null) {
        // Kemungkinan diblokir safety filter, atau struktur response beda dari dugaan.
        $finish_reason = $decoded['candidates'][0]['finishReason'] ?? 'unknown';
        return ['ok' => false, 'lines' => [], 'table_detected' => false, 'error' => "Tidak ada teks di response Gemini (finishReason: $finish_reason). Raw: " . substr($response, 0, 500)];
    }

    $parsed = json_decode($text, true);
    if ($parsed === null || !isset($parsed['lines'])) {
        return ['ok' => false, 'lines' => [], 'table_detected' => false, 'error' => 'Gagal parse structured output dari Gemini: ' . substr($text, 0, 500)];
    }

    return [
        'ok' => true,
        'lines' => $parsed['lines'],
        'table_detected' => $parsed['table_detected'] ?? !empty($parsed['lines']),
        'error' => null,
    ];
}

/**
 * ===========================================================================
 * DETEKSI MAKANAN NON-KEMASAN (Tahap 5-6) - gantikan YOLO-Seg lama.
 * ===========================================================================
 * Gemini diminta memberi POLIGON (bukan cuma bounding box) per porsi
 * makanan, supaya luas area (area_px) yang dihitung PHP nanti (rumus
 * shoelace) cukup dekat dengan luas mask asli dari YOLO-Seg - bukan cuma
 * kotak pembungkus yang jauh lebih besar dari bentuk makanan sebenarnya.
 *
 * KOSAKATA KELAS TERBUKA (BUKAN whitelist lagi): GEMINI_FOOD_CLASSES di
 * bawah cuma daftar kelas yang SUDAH dikurasi manual di tkpi_data.php
 * (TKPI_DUMMY) - dipakai di prompt sebagai ciri visual RUJUKAN & supaya
 * Gemini pakai nama PERSIS yang sama kalau memang cocok salah satunya
 * (bukan bikin nama baru untuk makanan yang sama). Makanan LAIN yang tidak
 * cocok daftar ini TETAP dideteksi (bukan diabaikan seperti versi lama) -
 * Gemini akan bikinkan nama class_name baru sendiri (format snake_case
 * konsisten). Kelas baru itu otomatis dapat entri nilai gizi NETRAL di
 * tkpi_data.php (lihat _tkpi_persist_new_class()) supaya bisa disesuaikan
 * developer kapan saja data TKPI aslinya sudah ada - lihat lib/
 * tkpi_auto_discovered.php.
 */

const GEMINI_FOOD_CLASSES = [
    'ayam_goreng', 'ayam_bakar', 'ayam_rebus', 'ayam_semur',
    'tempe_goreng', 'tempe_bacem', 'tempe_orek',
    'tahu_goreng', 'tahu_bacem', 'tahu_kukus',
    'telur_dadar', 'telur_ceplok', 'telur_rebus', 'telur_balado',
    'ikan_goreng', 'ikan_bakar', 'ikan_kukus', 'ikan_pepes',
    'daging_goreng', 'daging_bakar', 'daging_rendang', 'daging_semur',
    'nasi_putih', 'nasi_goreng', 'mie_goreng',
];

const GEMINI_FOOD_DETECTION_PROMPT = <<<PROMPT
Kamu bertugas mendeteksi SEMUA porsi makanan/lauk-pauk pada piring dari sebuah foto.

Ciri visual berikut membantumu MENGENALI & MENAMAI dengan benar kelas-kelas yang SUDAH dikurasi (kalau makanan di foto cocok salah satu ini, WAJIB pakai nama class PERSIS seperti tertulis - JANGAN membuat nama baru untuk makanan yang sebenarnya sama):

AYAM (potongan daging ayam):
- ayam_goreng: digoreng kering, permukaan coklat keemasan/kecoklatan merata, kering
- ayam_bakar: dibakar, ada bercak/garis kehitaman bekas panggangan (grill marks), permukaan biasanya diolesi bumbu/kecap
- ayam_rebus: direbus polos, warna PUCAT/putih-kekuningan, permukaan basah/lembab, TIDAK kecoklatan
- ayam_semur: berkuah/bersaus coklat gelap kental (kecap), tampak basah mengilap

TEMPE:
- tempe_goreng: digoreng kering, potongan persegi/persegi panjang, coklat keemasan, kering
- tempe_bacem: coklat gelap/kemerahan mengilap (manis, bekas rendaman gula-kecap), permukaan agak basah
- tempe_orek: dipotong kecil-kecil/serutan, dimasak dengan sambal/kecap kental berwarna coklat-merah, tampak basah & berminyak

TAHU:
- tahu_goreng: digoreng, kulit luar kuning-coklat kering, bagian dalam putih
- tahu_bacem: coklat gelap mengilap (manis, bekas rendaman gula-kecap)
- tahu_kukus: putih polos/pucat, permukaan halus & basah, TIDAK digoreng

TELUR:
- telur_dadar: digoreng dadar/orak-arik, bentuk PIPIH melebar, kuning-kecoklatan
- telur_ceplok: digoreng utuh tanpa diaduk (mata sapi/sunny-side up), putih telur mengelilingi kuning telur bulat di tengah
- telur_rebus: telur rebus utuh (bentuk bulat/oval telur utuh), sudah dikupas, putih bersih TIDAK digoreng
- telur_balado: telur (biasanya rebus, dibelah) berlumur sambal/saus merah pedas

IKAN (utuh atau potongan):
- ikan_goreng: digoreng kering, permukaan kecoklatan/keemasan, kering
- ikan_bakar: dibakar, ada bercak kehitaman bekas panggangan, sering diolesi bumbu
- ikan_kukus: dikukus polos, warna pucat/putih, permukaan basah, TIDAK kecoklatan
- ikan_pepes: dibungkus daun pisang ATAU tampak berbumbu hijau/kuning basah menyelimuti ikan (khas pepes)

DAGING (sapi/kambing, potongan):
- daging_goreng: digoreng kering, permukaan coklat, kering
- daging_bakar: dibakar, ada bercak kehitaman bekas panggangan
- daging_rendang: coklat GELAP PEKAT hampir kehitaman, kering-mengilap (khas rendang bersantan lama dimasak)
- daging_semur: berkuah/bersaus coklat gelap kental (kecap), tampak basah mengilap

PENDAMPING:
- nasi_putih: nasi putih polos (butiran nasi putih, TIDAK digoreng/tidak berbumbu/tidak berwarna kuning-orange seperti nasi goreng)
- nasi_goreng: nasi digoreng dengan bumbu/kecap, warna kekuningan-kecoklatan (BUKAN putih polos), sering ada potongan telur/sayuran tercampur
- mie_goreng: mie digoreng dengan bumbu/kecap, bentuk untaian panjang khas mie, warna coklat-kekuningan mengilap

MAKANAN LAIN DI LUAR DAFTAR DI ATAS (sayur, sambal, kerupuk, tumisan, buah, dll):
JANGAN diabaikan - tetap deteksi seperti item lainnya. Beri class_name BARU sendiri, dengan format SAMA seperti contoh di atas: huruf kecil semua, snake_case, deskriptif "bahan_carapengolahan" (contoh: "sayur_lodeh", "tumis_kangkung", "sambal_terasi", "kerupuk", "capcay", "buah_pisang"). Kalau kamu lihat lebih dari satu porsi makanan sejenis ini di foto yang sama, PAKAI NAMA CLASS YANG SAMA PERSIS untuk semuanya (jangan bikin variasi nama untuk makanan yang identik).

ATURAN PENTING:
1. Deteksi SEMUA porsi/lauk yang ada di piring, termasuk yang tidak masuk daftar kurasi di atas (lihat bagian "MAKANAN LAIN" di atas) - JANGAN mengabaikan makanan hanya karena tidak dikenal. HANYA abaikan benda yang jelas BUKAN makanan (piring, sendok/garpu, gelas, taplak, tangan, dll).
2. Kalau ragu antara beberapa cara pengolahan untuk bahan yang sama (misal antara ayam_goreng vs ayam_bakar), pilih yang PALING SESUAI dengan ciri visual di atas - jangan asal pilih salah satu.
3. Untuk SETIAP porsi/potongan terpisah yang terdeteksi, buat SATU deteksi sendiri (misal 2 potong ayam goreng terpisah di piring = 2 deteksi class_name "ayam_goreng", BUKAN digabung jadi satu).
4. Untuk tiap deteksi, berikan POLIGON yang mengikuti bentuk ASLI porsi makanan itu (BUKAN kotak/persegi pembungkus) - minimal 8 titik mengelilingi tepi bentuknya, lebih banyak titik untuk bentuk yang tidak beraturan supaya luasnya akurat.
5. Koordinat titik poligon dalam SKALA 0-1000 (bukan piksel asli), dinormalisasi terhadap lebar (x) dan tinggi (y) foto. Titik kiri-atas foto = {"x":0,"y":0}, kanan-bawah = {"x":1000,"y":1000}.
6. confidence: angka 0.0-1.0 seberapa yakin identifikasi jenis makanan DAN cara pengolahannya benar.
7. Kalau BENAR-BENAR TIDAK ADA makanan apapun di foto (piring kosong, foto acak, dll), kembalikan array "detections" KOSONG - jangan memaksakan deteksi yang meragukan.
PROMPT;

function _gemini_food_detection_schema(): array {
    return [
        'type' => 'OBJECT',
        'properties' => [
            'detections' => [
                'type' => 'ARRAY',
                'items' => [
                    'type' => 'OBJECT',
                    'properties' => [
                        'class_name' => [
                            'type' => 'STRING',
                            // SENGAJA TANPA 'enum' (beda dari versi lama) - supaya Gemini
                            // bisa bikin nama class baru sendiri untuk makanan di luar
                            // daftar kurasi manual, bukan cuma dibatasi 24 kelas TKPI_DUMMY.
                            'description' => 'Format snake_case huruf kecil, "bahan_carapengolahan" (mis. "ayam_goreng"). WAJIB pakai nama PERSIS dari daftar kelas terkurasi di prompt kalau memang cocok. Kalau tidak cocok satupun, buat nama baru format sama - pakai nama yang SAMA PERSIS untuk instance makanan yang identik di foto yang sama.',
                        ],
                        'confidence' => ['type' => 'NUMBER'],
                        'polygon' => [
                            'type' => 'ARRAY',
                            'description' => 'Titik-titik poligon mengelilingi bentuk makanan, skala 0-1000, minimal 8 titik.',
                            'items' => [
                                'type' => 'OBJECT',
                                'properties' => ['x' => ['type' => 'INTEGER'], 'y' => ['type' => 'INTEGER']],
                                'required' => ['x', 'y'],
                            ],
                        ],
                    ],
                    'required' => ['class_name', 'confidence', 'polygon'],
                ],
            ],
        ],
        'required' => ['detections'],
    ];
}

/**
 * gemini_detect_food_items() - kirim foto ke Gemini, kembalikan deteksi
 * makanan (5 kelas dikenal) beserta poligonnya (skala 0-1000).
 *
 * @return array{ok: bool, detections: array, error: ?string}
 */
/**
 * ===========================================================================
 * ESTIMASI TKPI AWAL UNTUK KELAS BARU (bukan lagi netral/nol) - dipanggil
 * dari get_tkpi() di tkpi_data.php SEKALI SAJA per kelas baru yang benar-
 * benar belum pernah ditemukan (bukan tiap scan - hasilnya di-cache/
 * disimpan permanen ke tkpi_auto_discovered.php oleh
 * _tkpi_persist_new_class(), sama seperti alur lama).
 *
 * KENAPA minta Gemini "menebak" nilai TKPI (bukan cuma 0 seperti dulu):
 * supaya begitu kelas baru terdeteksi, developer (Fattt) langsung lihat
 * ESTIMASI gula/garam/lemak yang masuk akal di app - bukan 0 g yang
 * menyesatkan (seolah makanan itu bebas GGL) - lalu tinggal dikoreksi ke
 * data TKPI Kemenkes asli begitu sempat, bukan mengisi dari nol.
 *
 * Estimasi ini SENGAJA hanya berbasis NAMA kelas (bukan foto) - kelas
 * sudah menyatakan bahan+cara masak (format "bahan_carapengolahan"), dan
 * ini dipanggil hanya SATU KALI per kelas (bukan per foto), jadi tidak
 * ekonomis mengirim ulang gambarnya di sini.
 */
const GEMINI_TKPI_ESTIMATE_PROMPT_TEMPLATE = <<<PROMPT
Kamu bertugas memberi ESTIMASI KASAR kandungan gizi untuk SATU jenis makanan Indonesia, berdasarkan nama kelasnya saja, untuk dipakai SEMENTARA di sebuah sistem (NutriLens) sebelum data TKPI (Tabel Komposisi Pangan Indonesia) resmi dari Kemenkes diisi manual oleh developer.

Nama kelas (format "bahan_carapengolahan"): "%s"

Berikan 7 angka, mengikuti definisi PERSIS berikut (dipakai untuk rumus luas->volume->massa->gizi dari foto piring):
- sugar_rate: estimasi gula per 100 gram berat MATANG siap makan (gram/100g)
- salt_rate: estimasi garam (setara natrium yang dikonversi ke garam) per 100 gram berat matang (gram/100g)
- fat_rate: estimasi LEMAK TOTAL per 100 gram berat matang (gram/100g)
- sat_fat_rate: estimasi LEMAK JENUH (bagian dari fat_rate di atas, harus <= fat_rate) per 100 gram berat matang (gram/100g) - masakan bersantan kental/digoreng dengan minyak kelapa sawit/berlemak hewani cenderung proporsi jenuhnya lebih tinggi (~50-70% dari fat_rate) dibanding masakan berminyak nabati biasa (~25-40% dari fat_rate)
- thickness_cm: perkiraan ketebalan RATA-RATA porsi makanan ini di piring kalau dilihat dari atas (cm) - dipakai untuk estimasi volume dari luas area di foto
- density_g_cm3: perkiraan massa jenis makanan ini (gram/cm3) - makanan berongga/renggang (sayur berkuah, kerupuk) lebih rendah (~0.3-0.6), makanan padat (daging, nasi) lebih tinggi (~0.7-1.1)
- packing_factor: perkiraan seberapa padat porsi ini mengisi area yang terlihat dari atas (0.0-1.0) - makanan yang menumpuk rapat/menutup penuh area (~0.85-0.95), makanan yang renggang/berongga/banyak celah (mis. sayur daun, kerupuk) lebih rendah (~0.5-0.7)

Berikut contoh kelas yang SUDAH punya data (dikurasi manual dari referensi TKPI) sebagai KALIBRASI SKALA - pakai ini sebagai rujukan relatif, JANGAN disalin persis kecuali memang kelasnya sama:
- ayam_goreng: sugar_rate=0.5, salt_rate=0.9, fat_rate=18.0, sat_fat_rate=7.2, thickness_cm=2.5, density_g_cm3=0.85, packing_factor=0.9
- tempe_bacem: sugar_rate=4.5, salt_rate=1.1, fat_rate=9.0, sat_fat_rate=3.6, thickness_cm=1.3, density_g_cm3=0.65, packing_factor=0.85
- ikan_kukus: sugar_rate=0.1, salt_rate=0.7, fat_rate=3.0, sat_fat_rate=1.2, thickness_cm=2.0, density_g_cm3=0.92, packing_factor=0.9
- nasi_putih: sugar_rate=0.1, salt_rate=0.05, fat_rate=0.3, sat_fat_rate=0.1, thickness_cm=3.0, density_g_cm3=0.75, packing_factor=0.7

ATURAN:
1. Ini ESTIMASI SEMENTARA, bukan data final - boleh berupa perkiraan wajar berdasarkan pengetahuan umum gizi makanan Indonesia, TIDAK PERLU sangat presisi.
2. Kalau nama kelasnya menyiratkan cara masak berminyak/digoreng/bersantan kental, beri fat_rate lebih tinggi. Kalau menyiratkan manis/berkuah kecap/gula, beri sugar_rate lebih tinggi. Kalau menyiratkan asin/berkuah santan gurih/sambal, beri salt_rate lebih tinggi.
3. sat_fat_rate WAJIB <= fat_rate (lemak jenuh adalah bagian dari lemak total, tidak mungkin lebih besar).
4. Semua 7 angka WAJIB diisi (jangan kosong/null), masing-masing berupa angka wajar sesuai definisi di atas.
PROMPT;

function _gemini_tkpi_estimate_schema(): array {
    return [
        'type' => 'OBJECT',
        'properties' => [
            'sugar_rate' => ['type' => 'NUMBER'],
            'salt_rate' => ['type' => 'NUMBER'],
            'fat_rate' => ['type' => 'NUMBER'],
            'sat_fat_rate' => ['type' => 'NUMBER'],
            'thickness_cm' => ['type' => 'NUMBER'],
            'density_g_cm3' => ['type' => 'NUMBER'],
            'packing_factor' => ['type' => 'NUMBER'],
        ],
        'required' => ['sugar_rate', 'salt_rate', 'fat_rate', 'sat_fat_rate', 'thickness_cm', 'density_g_cm3', 'packing_factor'],
    ];
}

/**
 * gemini_estimate_tkpi() - minta Gemini menebak 6 parameter TKPI untuk
 * SATU class_name baru (cuma berbasis nama, tanpa foto - lihat catatan di
 * atas). Dipanggil sekali per kelas baru, hasilnya di-cache oleh pemanggil.
 *
 * @return array{ok: bool, params: ?array, error: ?string}
 */
function gemini_estimate_tkpi(string $class_name): array {
    if (GEMINI_API_KEY === 'GANTI_dengan_API_key_Gemini_kamu') {
        return ['ok' => false, 'params' => null, 'error' => 'GEMINI_API_KEY belum diisi di gemini_config.php'];
    }

    $url = GEMINI_API_BASE . GEMINI_MODEL . ':generateContent';
    $prompt = sprintf(GEMINI_TKPI_ESTIMATE_PROMPT_TEMPLATE, $class_name);

    $body = [
        'contents' => [[
            'parts' => [['text' => $prompt]],
        ]],
        'generationConfig' => [
            'responseMimeType' => 'application/json',
            'responseSchema' => _gemini_tkpi_estimate_schema(),
            'temperature' => 0, // deterministik - kelas yang sama harus dapat estimasi yang sama tiap dipanggil
        ],
    ];

    $ch = curl_init($url);
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_HTTPHEADER => [
            'Content-Type: application/json',
            'x-goog-api-key: ' . GEMINI_API_KEY,
        ],
        CURLOPT_POSTFIELDS => json_encode($body),
        CURLOPT_TIMEOUT => 60, // lebih pendek dari deteksi/OCR - prompt teks saja, tanpa gambar
    ]);
    $response = curl_exec($ch);
    $http_code = curl_getinfo($ch, CURLINFO_HTTP_CODE);
    $curl_error = curl_error($ch);
    curl_close($ch);

    if ($response === false) {
        return ['ok' => false, 'params' => null, 'error' => 'Gagal menghubungi Gemini API: ' . $curl_error];
    }
    if ($http_code !== 200) {
        return ['ok' => false, 'params' => null, 'error' => "Gemini API mengembalikan HTTP $http_code: " . substr($response, 0, 500)];
    }

    $decoded = json_decode($response, true);
    if ($decoded === null) {
        return ['ok' => false, 'params' => null, 'error' => 'Response Gemini bukan JSON valid: ' . substr($response, 0, 500)];
    }

    $text = $decoded['candidates'][0]['content']['parts'][0]['text'] ?? null;
    if ($text === null) {
        $finish_reason = $decoded['candidates'][0]['finishReason'] ?? 'unknown';
        return ['ok' => false, 'params' => null, 'error' => "Tidak ada teks di response Gemini (finishReason: $finish_reason). Raw: " . substr($response, 0, 500)];
    }

    $parsed = json_decode($text, true);
    if ($parsed === null) {
        return ['ok' => false, 'params' => null, 'error' => 'Gagal parse structured output dari Gemini: ' . substr($text, 0, 500)];
    }

    $required = ['sugar_rate', 'salt_rate', 'fat_rate', 'sat_fat_rate', 'thickness_cm', 'density_g_cm3', 'packing_factor'];
    foreach ($required as $key) {
        if (!isset($parsed[$key]) || !is_numeric($parsed[$key])) {
            return ['ok' => false, 'params' => null, 'error' => "Field '$key' hilang/bukan angka di response Gemini"];
        }
    }

    return [
        'ok' => true,
        'params' => [
            'sugar_rate' => (float) $parsed['sugar_rate'],
            'salt_rate' => (float) $parsed['salt_rate'],
            'fat_rate' => (float) $parsed['fat_rate'],
            'sat_fat_rate' => (float) $parsed['sat_fat_rate'],
            'thickness_cm' => (float) $parsed['thickness_cm'],
            'density_g_cm3' => (float) $parsed['density_g_cm3'],
            'packing_factor' => (float) $parsed['packing_factor'],
        ],
        'error' => null,
    ];
}

function gemini_detect_food_items(string $image_base64, string $mime_type): array {
    if (GEMINI_API_KEY === 'GANTI_dengan_API_key_Gemini_kamu') {
        return ['ok' => false, 'detections' => [], 'error' => 'GEMINI_API_KEY belum diisi di gemini_config.php'];
    }

    $url = GEMINI_API_BASE . GEMINI_MODEL . ':generateContent';

    $body = [
        'contents' => [[
            'parts' => [
                ['inline_data' => ['mime_type' => $mime_type, 'data' => $image_base64]],
                ['text' => GEMINI_FOOD_DETECTION_PROMPT],
            ],
        ]],
        'generationConfig' => [
            'responseMimeType' => 'application/json',
            'responseSchema' => _gemini_food_detection_schema(),
            'temperature' => 0,
        ],
    ];

    $ch = curl_init($url);
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POST => true,
        CURLOPT_HTTPHEADER => [
            'Content-Type: application/json',
            'x-goog-api-key: ' . GEMINI_API_KEY,
        ],
        CURLOPT_POSTFIELDS => json_encode($body),
        CURLOPT_TIMEOUT => 120,
    ]);
    $response = curl_exec($ch);
    $http_code = curl_getinfo($ch, CURLINFO_HTTP_CODE);
    $curl_error = curl_error($ch);
    curl_close($ch);

    if ($response === false) {
        return ['ok' => false, 'detections' => [], 'error' => 'Gagal menghubungi Gemini API: ' . $curl_error];
    }
    if ($http_code !== 200) {
        return ['ok' => false, 'detections' => [], 'error' => "Gemini API mengembalikan HTTP $http_code: " . substr($response, 0, 500)];
    }

    $decoded = json_decode($response, true);
    if ($decoded === null) {
        return ['ok' => false, 'detections' => [], 'error' => 'Response Gemini bukan JSON valid: ' . substr($response, 0, 500)];
    }

    $text = $decoded['candidates'][0]['content']['parts'][0]['text'] ?? null;
    if ($text === null) {
        $finish_reason = $decoded['candidates'][0]['finishReason'] ?? 'unknown';
        return ['ok' => false, 'detections' => [], 'error' => "Tidak ada teks di response Gemini (finishReason: $finish_reason). Raw: " . substr($response, 0, 500)];
    }

    $parsed = json_decode($text, true);
    if ($parsed === null || !isset($parsed['detections'])) {
        return ['ok' => false, 'detections' => [], 'error' => 'Gagal parse structured output dari Gemini: ' . substr($text, 0, 500)];
    }

    return ['ok' => true, 'detections' => $parsed['detections'], 'error' => null];
}
