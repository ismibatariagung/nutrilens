# Aturan Nutri-Level & Batas GGL Harian

Implementasi: [`backend/lib/nutrilevel.php`](../backend/lib/nutrilevel.php) dan [`backend/lib/daily_limit.php`](../backend/lib/daily_limit.php).

## Nutri-Level (A–D)

Semua nilai dinormalisasi dulu ke **per 100 g/mL**:

```
nilai per 100 = (nilai per sajian ÷ ukuran sajian) × 100
```

Ada dua sumber aturan karena regulasinya memang berbeda:

### Makanan non-kemasan — Kepmenkes No. HK.01.07/MENKES/301/2026

| Zat gizi (per 100 g) | A | B | C | D |
|---|---|---|---|---|
| Gula (g) | ≤ 1 | > 1 – 5 | > 5 – 10 | > 10 |
| Garam (mg) | ≤ 5 | > 5 – 120 | > 120 – 500 | > 500 |
| Lemak jenuh (g) | ≤ 0,7 | > 0,7 – 1,2 | > 1,2 – 2,8 | > 2,8 |

**Grade akhir = grade terburuk** di antara ketiganya.

### Makanan/minuman kemasan — Peraturan BPOM No. 10 Tahun 2026

| Zat gizi (per 100 mL/g) | A | B | C | D |
|---|---|---|---|---|
| Gula (g) | ≤ 0,5 | > 0,5 – 6 | > 6 – 12,5 | > 12,5 |
| Garam (mg) | ≤ 5 | > 5 – 120 | > 120 – 500 | > 500 |
| Lemak total (g) | ≤ 0,5 | > 0,5 – 3 | > 3 – 17 | > 17 |

**Grade akhir = level paling rendah** di antara ketiganya (Lampiran VI Diktum I.2: *"level yang paling rendah ditetapkan sebagai level Pangan Olahan"*).

### Contoh (non-kemasan)
Gula 0 g → A, garam 65,8 mg → B, lemak jenuh 0,53 g → A ⇒ **Grade B**, ditentukan oleh garam.

## Batas GGL harian personal

Batas dasar mengikuti anjuran Kemenkes: **gula 50 g, garam 5 g, lemak 67 g** per hari. Batas ini diperketat sesuai kondisi pengguna. Pengukuran terbaru dari medical device diutamakan; riwayat penyakit di profil hanya dipakai kalau pengguna belum pernah mengukur.

| Kondisi | Dampak |
|---|---|
| Gula darah sewaktu ≥ 140 mg/dL (atau riwayat diabetes) | Batas gula → **25 g**; ≥ 200 mg/dL disertai saran konsultasi dokter |
| Tekanan darah ≥ 130/80 mmHg (atau riwayat hipertensi / penyakit jantung) | Batas garam → **1,5 g** |
| Kolesterol total ≥ 200 mg/dL (atau riwayat kolesterol tinggi / penyakit jantung) | Peringatan: lemak jenuh < 13 g/hari |
| BMI ≥ 25 | Rekomendasi tambahan risiko metabolik, dislipidemia, dan hipertensi |

Pembacaan terbaru diambil **per metrik**, bukan per baris. Jadi mengukur tekanan darah tidak "menghapus" hasil gula darah sebelumnya.

## Indikator di aplikasi
Progres konsumsi harian ditampilkan dalam persen terhadap batas personal:
hijau = aman, oranye = mendekati batas, merah = mencapai/melebihi batas (disertai popup peringatan).
