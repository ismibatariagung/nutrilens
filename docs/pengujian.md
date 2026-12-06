# Hasil Pengujian

Pengujian dilakukan pada Agustus–September 2026, menjelang final Hackathon KMIPN VIII.

## 1. Ekstraksi GGL makanan/minuman kemasan (OCR)

- **Data uji:** 50 foto label *Informasi Nilai Gizi* produk nyata
- **Kriteria benar:** selisih dengan ground truth ≤ 0,1 g. Evaluasi dilakukan **per field**, bukan per foto.

| Field | Detection rate | Akurasi | MAE (g) |
|---|---|---|---|
| Gula | 100% | 94% (47/50) | 0,32 |
| Garam (natrium) | 100% | 90% (45/50) | 0,21 |
| Lemak | 100% | 96% (48/50) | 0,08 |
| **Skor sistem (rata-rata)** | | **93,3%** | |

Sistem selalu menghasilkan angka untuk ketiga field. Kesalahan yang terjadi berupa nilai yang meleset, paling banyak pada garam (5 dari 50).

## 2. Deteksi objek makanan non-kemasan (YOLO26n-seg)

- **Data uji:** 30 foto piring makan nyata, berisi 132 objek makanan (ground truth)
- **Evaluasi:** per objek, memakai True Positive / False Negative / False Positive

| Metrik | Nilai |
|---|---|
| True Positive | 107 |
| False Negative (terlewat) | 25 |
| False Positive (halusinasi) | 3 |
| **Precision** | **97,3%** |
| **Recall** | **81,1%** |
| **F1-score** | **88,4%** |
| Rata-rata kelengkapan per foto | 81,4% |
| Foto terdeteksi lengkap / sebagian / gagal total | 14 / 13 / 0 |

Model sangat jarang salah ketika mendeteksi sesuatu (precision tinggi), tetapi masih ada objek kecil atau tertutup lauk lain yang terlewat (recall lebih rendah).

## 3. Black box testing
55 skenario fungsional mencakup onboarding, registrasi/login, home, scan kemasan & non-kemasan, food diary, riwayat, medical device, profil, dan navigasi. Semua skenario dinyatakan **sesuai**.

## 4. System Usability Scale (SUS)

| | Nilai |
|---|---|
| Responden | 30 |
| Skor rata-rata | **90,17** (kategori *excellent*) |
| Skor minimum / maksimum | 65 / 100 |

Data per responden tidak dipublikasikan karena berisi data pribadi.

## Catatan
- Pengujian chatbot dan notifikasi pengingat (ditambahkan saat final) belum diukur secara kuantitatif.
- Estimasi gula darah Nutrilens Device memakai regresi linear sederhana dari sinyal PPG dan **bukan alat medis tersertifikasi**. Hasilnya hanya dipakai untuk menyesuaikan batas konsumsi, bukan untuk diagnosis.
