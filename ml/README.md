# Machine Learning

| File | Isi |
|---|---|
| [`nonpackaged_food_segmentation_training.ipynb`](nonpackaged_food_segmentation_training.ipynb) | Training YOLO26n-seg (instance segmentation) untuk makanan non-kemasan di Google Colab |
| [`packaged_ocr_pipeline_prototype.ipynb`](packaged_ocr_pipeline_prototype.ipynb) | Prototipe pipeline kemasan: YOLO deteksi tabel → koreksi kemiringan → PaddleOCR → parsing GGL → Nutri-Level |

## Model

| Model | Status | File |
|---|---|---|
| Segmentasi makanan non-kemasan, **12 kelas** | **Dipakai di aplikasi** (on-device) | `android/app/src/main/assets/nonpackaged_seg.tflite` |
| Segmentasi makanan, 5 kelas (prototipe Juli 2026) | Riwayat | `nonpackaged_food_seg_yolo26n.pt` di GitHub Releases |
| Deteksi tabel gizi YOLOv8m, 1 kelas | Riwayat (diganti kotak panduan manual + ML Kit OCR) | `packaged_table_detect_yolov8m.pt` di GitHub Releases |

Kelas model final: `ayam_bakar`, `ayam_goreng`, `ikan_goreng`, `ikan_gulai`, `kangkung`, `nasi_putih`, `selada`, `tahu_goreng`, `telur_dadar`, `telur_rebus`, `tempe_goreng`, `timun`. Pemetaan nilai gizinya ada di `android/.../ondevice/TkpiData.kt`.

## Dataset
Dataset diambil dan dianotasi (polygon) di Roboflow dan **tidak disertakan** di repo, karena sebagian gambar berasal dari internet dengan hak cipta pihak lain.

Untuk menjalankan notebook training, atur API key Roboflow milik sendiri:

```python
import os
os.environ["ROBOFLOW_API_KEY"] = "..."  # atau lewat Colab Secrets
```
