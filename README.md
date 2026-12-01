<div align="center">

# NutriLens

**Kenali Makananmu, Jaga Masa Depanmu.**

Aplikasi Android berbasis *multi-task computer vision* untuk menganalisis kandungan **Gula, Garam, dan Lemak (GGL)** pada makanan kemasan maupun non-kemasan, terintegrasi dengan *medical device* untuk personalisasi batas konsumsi harian.

🏆 **Juara 1 Hackathon — KMIPN VIII 2026** (Kompetisi Mahasiswa Informatika Politeknik Nasional)

![Kotlin](https://img.shields.io/badge/Kotlin-Android-7F52FF?logo=kotlin&logoColor=white)
![PHP](https://img.shields.io/badge/PHP-8-777BB4?logo=php&logoColor=white)
![YOLO](https://img.shields.io/badge/YOLO26n--seg-on--device-00FFFF)
![ML Kit](https://img.shields.io/badge/ML%20Kit-OCR-4285F4?logo=google&logoColor=white)
![Gemini](https://img.shields.io/badge/Gemini-API-8E75B2?logo=googlegemini&logoColor=white)
![ESP32](https://img.shields.io/badge/ESP32-Bluetooth-E7352C?logo=espressif&logoColor=white)

</div>

> **English summary** — NutriLens is an Android app that estimates sugar, salt, and fat (GGL) intake from photos. It reads nutrition-fact tables on packaged food with on-device OCR, and segments unpackaged dishes with an on-device YOLO26n-seg model combined with plate-based portion estimation and the Indonesian Food Composition Table (TKPI). Daily limits are personalised from a custom ESP32 blood-glucose device over Bluetooth, and the app includes a Gemini-powered nutrition chatbot and meal reminders. Winner of the KMIPN VIII 2026 Hackathon (1st place).

---

## Latar belakang
Penyakit tidak menular (diabetes, hipertensi, penyakit jantung) menyumbang sekitar 75% kematian di Indonesia, dan konsumsi GGL berlebih adalah salah satu pemicu utamanya. Kemenkes menetapkan batas harian **50 g gula, 5 g garam, 67 g lemak**. Namun informasi nilai gizi pada kemasan sulit dipahami dengan cepat, sementara makanan non-kemasan yang dikonsumsi hampir semua rumah tangga sama sekali tidak memiliki label gizi.

NutriLens menjawab dua celah tersebut dalam satu aplikasi: memindai **kemasan** dan **non-kemasan**, mencatat konsumsi harian, lalu menyesuaikan batasnya dengan **kondisi kesehatan pengguna** yang diukur langsung lewat alat.

## Fitur

| | Fitur | Cara kerja |
|---|---|---|
| 🏷️ | **Scan Tabel Gizi** (kemasan) | Kotak panduan → crop → OCR ML Kit di HP → parsing GGL & takaran saji → Nutri-Level A–D |
| 🍛 | **Scan Makanan Non-Kemasan** | Segmentasi YOLO26n-seg di HP → luas mask → estimasi massa (acuan diameter piring) → nilai gizi TKPI |
| 🔤 | **Label Nutri-Level** | Aturan Kepmenkes 301/2026 (non-kemasan) & PerBPOM 10/2026 (kemasan) |
| 📊 | **Food Diary & GGL Tracker** | Progres harian hijau/oranye/merah + popup peringatan saat batas terlampaui |
| 🩸 | **Integrasi Medical Device** | Alat ESP32 + sensor PPG mengukur gula darah → Bluetooth → batas GGL dipersonalisasi |
| 💬 | **NutriLens Assistant** | Chatbot Gemini yang menjawab berdasarkan riwayat & kondisi pengguna, bisa menerima foto |
| ⏰ | **Pengingat Jadwal Makan** | Notifikasi sarapan/siang/malam berisi rekomendasi menu sesuai sisa batas GGL |

## Tampilan

| Home | Peringatan | Scan kemasan | Hasil kemasan |
|---|---|---|---|
| <img src="docs/screenshots/05-home.jpg" width="200"> | <img src="docs/screenshots/06-peringatan-batas.jpg" width="200"> | <img src="docs/screenshots/08-scan-kemasan.jpg" width="200"> | <img src="docs/screenshots/09-hasil-kemasan.jpg" width="200"> |

| Scan non-kemasan | Hasil non-kemasan | Medical device | Riwayat pengukuran |
|---|---|---|---|
| <img src="docs/screenshots/10-scan-non-kemasan.jpg" width="200"> | <img src="docs/screenshots/11-hasil-non-kemasan.jpg" width="200"> | <img src="docs/screenshots/14-device-terhubung.png" width="200"> | <img src="docs/screenshots/13-device-riwayat.jpg" width="200"> |

| Home + asisten | NutriLens Assistant | Notifikasi pengingat makan |
|---|---|---|
| <img src="docs/screenshots/15-home-asisten.jpg" width="200"> | <img src="docs/screenshots/16-chatbot.jpg" width="200"> | <img src="docs/screenshots/17-notifikasi-pengingat.jpg" width="300"> |

Screenshot lainnya ada di [`docs/screenshots/`](docs/screenshots).

🎬 **[Tonton video demo](https://drive.google.com/file/d/14Y1RDRTU5KyAo2vkW68I0Hk25LC7KtR3/view)**

## Arsitektur

```mermaid
flowchart LR
    DEV["Nutrilens Device<br/>ESP32 + MAX30105"] -- Bluetooth --> APP
    subgraph APP["Android (Kotlin)"]
        OCR[ML Kit OCR]
        SEG[YOLO26n-seg TFLite]
    end
    APP -- REST + JWT --> API["Backend PHP"]
    API --> DB[(MySQL)]
    API --> GEM[Gemini API]
```

Penjelasan lengkap: [`docs/arsitektur.md`](docs/arsitektur.md) · Aturan Nutri-Level & batas harian: [`docs/nutri-level.md`](docs/nutri-level.md)

## Hasil pengujian

| Pengujian | Hasil |
|---|---|
| Ekstraksi GGL kemasan (50 label) | **93,3%** akurasi (gula 94%, garam 90%, lemak 96%) |
| Deteksi makanan non-kemasan (30 foto, 132 objek) | Precision **97,3%**, Recall **81,1%**, F1 **88,4%** |
| Black box (55 skenario) | Semua sesuai |
| System Usability Scale (30 responden) | **90,17** (*excellent*) |

Detail: [`docs/pengujian.md`](docs/pengujian.md)

## Struktur repo

```
├── android/    Aplikasi Android (Kotlin) - inferensi model & OCR on-device
├── backend/    REST API PHP: auth, food diary, Nutri-Level, batas harian, chatbot
├── firmware/   Kode ESP32 alat ukur gula darah (Arduino)
├── ml/         Notebook training segmentasi & prototipe pipeline OCR
└── docs/       Arsitektur, aturan Nutri-Level, hasil pengujian, screenshot
```

## Menjalankan secara lokal

> Server produksi yang dipakai saat kompetisi sudah tidak aktif. Untuk mencoba aplikasi secara penuh, jalankan backend sendiri.

### Backend (PHP 8 + MySQL 8 / MariaDB 10.4+)
```bash
# 1. Buat database & tabel
mysql -u root -p -e "CREATE DATABASE nutrilens CHARACTER SET utf8mb4"
mysql -u root -p nutrilens < backend/schema.sql

# 2. Konfigurasi
cp backend/config.local.example.php backend/config.local.php
#    isi DB_*, JWT_SECRET, dan GEMINI_API_KEY (https://aistudio.google.com/apikey)

# 3. Jalankan
php -S 0.0.0.0:8000 -t backend
curl http://localhost:8000/health.php
```

### Android
1. Buka folder `android/` di Android Studio.
2. Tambahkan URL backend di `android/local.properties`:
   ```properties
   nutrilens.baseUrl=http://10.0.2.2:8000/
   ```
   (`10.0.2.2` = localhost laptop dari emulator; build *debug* mengizinkan HTTP ke alamat ini.)
3. Run ▶️. Scan non-kemasan dan OCR kemasan berjalan di HP; login, food diary, Nutri-Level, dan chatbot membutuhkan backend.

### Firmware
Buka `firmware/nutrilens_device.ino` di Arduino IDE (board ESP32). Library: Adafruit SSD1306, Adafruit GFX, SparkFun MAX3010x, ArduinoJson.

### Bobot model
File `.pt` hasil training tersedia di halaman **Releases**. Dataset tidak disertakan (lihat [`ml/README.md`](ml/README.md)).

## Kontribusi saya
- Mengembangkan **semua mode pemindaian**:
  - *Scan Tabel Gizi* untuk makanan/minuman kemasan (OCR, parsing gula/garam/lemak & takaran saji, Nutri-Level)
  - *Scan Makanan Non-Kemasan* (segmentasi YOLO26n-seg, estimasi porsi berbasis piring, data TKPI)
- Mengembangkan **aplikasi NutriLens**: Food Diary & GGL Tracker, integrasi medical device, chatbot NutriLens Assistant, dan notifikasi pengingat jadwal makan.

## Tim
Dikembangkan oleh tim **PHOENIX-HACKELTY** — Politeknik Negeri Ujung Pandang.

## Disclaimer
NutriLens adalah proyek kompetisi/riset. Estimasi gizi dan gula darah bersifat perkiraan, **bukan pengganti diagnosis atau saran tenaga medis**. Nutrilens Device bukan perangkat medis tersertifikasi.
