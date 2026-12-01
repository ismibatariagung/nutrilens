# Arsitektur Sistem

```mermaid
flowchart LR
    subgraph HP["Aplikasi Android (Kotlin)"]
        CAM[CameraX] --> PK[Scan Kemasan<br/>kotak panduan + ML Kit OCR]
        CAM --> NP[Scan Non-Kemasan<br/>YOLO26n-seg .tflite]
        NP --> TKPI[(Data TKPI<br/>on-device)]
        BT[Bluetooth Classic]
        CHAT[Chatbot]
        NOTIF[Pengingat Makan<br/>AlarmManager + WorkManager]
    end

    DEV["Nutrilens Device<br/>ESP32 + MAX30105"] -- JSON gula darah --> BT

    subgraph SRV["Backend PHP (REST + JWT)"]
        API[api/*.php]
        LIMIT[daily_limit.php<br/>batas GGL personal]
        NL[nutrilevel.php<br/>grade A–D]
        CTX[chat_context.php]
    end

    DB[(MySQL)]
    GEM[Gemini API]

    PK -- angka GGL --> API
    NP -- angka GGL --> API
    BT -- hasil ukur --> API
    CHAT --> API
    NOTIF --> API
    API --> DB
    API --> LIMIT --> NL
    API --> CTX --> GEM
    API -. fallback scan .-> GEM
```

## Komponen

| Komponen | Teknologi | Lokasi |
|---|---|---|
| Aplikasi mobile | Kotlin, XML Views, Retrofit, Coroutines, CameraX | [`android/`](../android) |
| Deteksi makanan non-kemasan | YOLO26n-seg (12 kelas) → TFLite, LiteRT | `android/app/src/main/assets/nonpackaged_seg.tflite`, `ondevice/NonPackagedSegModel.kt` |
| OCR tabel gizi | Google ML Kit Text Recognition (on-device) | `ondevice/OcrEngine.kt`, `NutrientParser.kt`, `ServingSize.kt` |
| Backend REST | PHP 8 (tanpa framework), PDO MySQL, JWT HS256 | [`backend/`](../backend) |
| AI generatif | Gemini API (chatbot, rekomendasi menu, fallback scan) | `backend/lib/gemini_*.php` |
| Medical device | ESP32, sensor MAX30105, OLED SSD1306, Bluetooth Classic | [`firmware/`](../firmware) |

## Alur utama

### 1. Scan makanan kemasan
1. Pengguna menggeser/mengubah ukuran kotak panduan tepat di tabel *Informasi Nilai Gizi*, lalu foto otomatis di-crop sesuai kotak.
2. **ML Kit OCR** membaca teks beserta koordinatnya. Kata-kata dikelompokkan per baris berdasarkan posisi agar struktur tabel terbentuk kembali.
3. `NutrientParser` mencari gula, garam (natrium) dan lemak dengan berbagai sinonim; `ServingSize` membaca takaran saji untuk normalisasi per 100 g/mL.
4. Angka dikirim ke `api/nutri-level.php` → grade Nutri-Level A–D (aturan BPOM 10/2026).

> Versi awal memakai model YOLOv8m untuk mendeteksi posisi tabel + PaddleOCR di server ([`ml/packaged_ocr_pipeline_prototype.ipynb`](../ml/packaged_ocr_pipeline_prototype.ipynb)). Pada versi final keduanya diganti kotak panduan manual + ML Kit agar lebih cepat dan bisa berjalan di HP.

### 2. Scan makanan non-kemasan
1. Pengguna memilih bentuk wadah (lingkaran/persegi panjang) dan menyesuaikan overlay ke tepi piring; foto di-crop sesuai wadah.
2. **YOLO26n-seg** (on-device) menghasilkan mask per objek makanan.
3. Luas mask (piksel) → luas nyata (cm²) dengan acuan diameter piring 26 cm → volume (× ketebalan × *packing factor*) → massa (× densitas) → massa yang dapat dimakan (× BDD).
4. Nilai GGL per 100 g diambil dari **TKPI** lalu dikalikan massa; semua objek dijumlahkan → grade Nutri-Level (aturan Kepmenkes 301/2026).
5. Jika model on-device ragu, aplikasi bisa memakai fallback Gemini di server.

### 3. Personalisasi lewat medical device
1. Nutrilens Device mengukur sinyal PPG (rasio cahaya merah/IR) selama 10 detik, memvalidasi bahwa yang diukur adalah jari asli, lalu mengestimasi gula darah: `GDS = 75,4 × R + 32,1`.
2. Hasil dikirim ke aplikasi lewat Bluetooth dalam format JSON lalu disimpan ke `sensor_readings`.
3. `daily_limit.php` menghitung ulang batas GGL harian (lihat [nutri-level.md](nutri-level.md#batas-ggl-harian-personal)).

### 4. Chatbot NutriLens Assistant
- `chat_context.php` merangkum data pengguna (profil, batas harian, konsumsi hari ini, rekap GGL 7 hari, hasil sensor) menjadi teks konteks — Gemini **tidak** mendapat akses database langsung.
- Pengguna bisa mengirim foto; Gemini mengklasifikasikannya (kemasan/non-kemasan), lalu tombol "Buka Hasil Scan" menjalankan pipeline scan yang sama dengan fitur Scan.
- Sapaan proaktif dibuat sekali per hari saat halaman chat dibuka, disesuaikan dengan waktu (sarapan/makan siang/makan malam) dan data pengguna.

### 5. Notifikasi pengingat makan
- `AlarmManager.setAlarmClock()` membangunkan aplikasi tepat di jam sarapan/makan siang/makan malam (default 07.00/12.00/18.00, bisa diubah).
- `MealReminderWorker` (WorkManager) memanggil `api/meal-recommendation.php` → Gemini membuat judul, pesan, dan 2–3 menu sesuai sisa batas GGL dan kondisi kesehatan.
- Jadwal dipasang ulang otomatis setelah HP restart (`BootReceiver`).

## Database
Lihat [`backend/schema.sql`](../backend/schema.sql): `users`, `health_profile`, `food_diary`, `sensor_readings`, `chat_messages`. Semua waktu disimpan dalam UTC dan dikonversi ke WITA di `lib/timeutils.php`.
