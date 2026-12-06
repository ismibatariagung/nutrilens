package com.nutrilens.app.ui.scan

import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import com.nutrilens.app.R
import com.nutrilens.app.data.model.FoodDiaryRequest
import com.nutrilens.app.data.model.NutriLevelRequest
import com.nutrilens.app.data.model.NutriLevelResponse
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.util.InsetUtils
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Locale
import kotlin.math.round

/**
 * ScanResultFragment.kt - konversi dari ScanResultActivity.kt (dulu
 * Activity terpisah). Sekarang layar TERAKHIR di alur Scan - lihat
 * ScanModeFragment/MainActivity untuk bagaimana alur ini di-host.
 *
 * Logika pipeline scan (on-device/hybrid/server, hitung GGL, Nutri-Level,
 * submit ke Food Diary) TIDAK DIUBAH sama sekali dari versi Activity -
 * hanya cara akses Context/lifecycle/navigasi yang disesuaikan ke Fragment.
 */

// Sama persis dengan NUTRILEVEL_SOURCE_KEMASAN/NONKEMASAN di
// lib/nutrilevel.php (backend) - menentukan aturan mana yang dipakai:
// "kemasan" = BPOM No. 10/2026 (lemak TOTAL), "nonkemasan" = Kepmenkes
// 301/2026 (lemak JENUH). String literalnya harus PERSIS sama dengan
// backend, endpoint menolak nilai selain dua ini (lihat api/nutri-level.php).
private const val NUTRILEVEL_SOURCE_KEMASAN = "kemasan"
private const val NUTRILEVEL_SOURCE_NONKEMASAN = "nonkemasan"

class ScanResultFragment : Fragment() {

    private lateinit var ivFoto: ShapeableImageView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatusLoading: TextView
    private lateinit var llHasil: LinearLayout
    private lateinit var llPackagedPanel: LinearLayout
    private lateinit var llPackagedRows: LinearLayout
    private lateinit var llNonPackagedPanel: LinearLayout
    private lateinit var llNonPackagedRows: LinearLayout
    private lateinit var pillSisaGula: TextView
    private lateinit var pillSisaGaram: TextView
    private lateinit var pillSisaLemak: TextView
    private lateinit var tvRecommendation: TextView
    private lateinit var tvNormalizationNote: TextView
    private lateinit var etFoodName: EditText
    private lateinit var tvErrorDiary: TextView
    private lateinit var btnTambahDiary: MaterialButton
    private lateinit var btnTutup: MaterialButton
    private lateinit var ivBack: ImageView
    private lateinit var tvErrorState: TextView
    private lateinit var nutriLevelPill: com.nutrilens.app.ui.common.NutriLevelPillView
    private lateinit var tvGradeExplanation: TextView

    private lateinit var mode: ScanMode
    private lateinit var imagePath: String
    // Bentuk wadah untuk mode non-kemasan (default ROUND). Foto yang
    // diterima di imagePath SUDAH DI-CROP sesuai bentuk ini (lihat
    // ScanCameraFragment/PlateConfirmFragment).
    private var containerShape: ContainerShape = ContainerShape.ROUND

    private var finalGulaG: Double = 0.0
    // Foto hasil gambar server (poligon + label makanan) untuk mode
    // non-kemasan - inilah yang disimpan ke Food Diary, BUKAN foto polos.
    // Null kalau server gagal generate - fallback ke foto asli.
    private var nonPackagedVisualizationBase64: String? = null
    // Rincian GGL per-menu hasil deteksi non-kemasan - disimpan di sini
    // supaya bisa ikut dikirim ke Food Diary saat submitToFoodDiary().
    private var nonPackagedItemsForDiary: List<com.nutrilens.app.data.model.FoodDiaryItemDto> = emptyList()
    private var finalGaramG: Double = 0.0
    private var finalLemakG: Double = 0.0
    private var finalGrade: String = "-"
    // "gula_g" | "garam_g" | "lemak_g" - dari NutriLevelResponse.worst_nutrient,
    // dipakai NutriLevelExplainer buat kalimat "kenapa dapat level ini" dan
    // dikirim ke Food Diary supaya detail riwayat bisa tampilkan hal sama.
    // Daftar key ("gula_g"/"garam_g"/"lemak_g") yang grade-nya SAMA dengan
    // grade akhir - bisa lebih dari satu kalau seri (lihat computeWorstNutrients()).
    // Disimpan sebagai CSV ("gula_g,lemak_g") saat kirim ke Food Diary.
    private var finalWorstNutrients: List<String> = emptyList()

    // Nutrisi dengan level TERTINGGI (bisa beda dari finalWorstNutrients
    // untuk kemasan, karena grade BPOM = level TERENDAH - lihat
    // NutriLevelExplainer.explainPackaged()). Tidak dikirim ke Food Diary
    // (cuma dipakai penjelasan di layar ini), jadi tidak perlu disimpan
    // permanen seperti finalWorstNutrients.
    private var finalHighestNutrients: List<String> = emptyList()

    // "on_device" | "gemini" - dari mana hasil analisis kali ini benar-benar
    // datang, ditentukan tepat di handleNonPackagedScan()/handlePackagedScan()
    // (termasuk kasus hybrid fallback on-device -> Gemini untuk non-kemasan).
    // Dikirim ke server saat submitToFoodDiary(), ditampilkan lagi nanti di
    // FoodDiaryDetailActivity.
    private var modelSource: String = "on_device"

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_scan_result, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Nav bar disembunyikan di halaman hasil deteksi ini juga - lihat
        // catatan lengkap di ScanCameraFragment.onViewCreated(). Dikembalikan
        // lagi di onDestroyView().
        (requireActivity() as MainActivity).setBottomNavVisible(false)

        InsetUtils.applyStatusBarTopPadding(view.findViewById(R.id.topbarContainer))
        // WAJIB - lihat catatan panjang di InsetUtils.applyImeAndNavigationBarBottomPadding().
        // etFoodName ada di bagian bawah layar ini - tanpa ini, keyboard
        // yang muncul saat mengetik nama makanan menutupinya.
        InsetUtils.applyImeAndNavigationBarBottomPadding(view.findViewById(R.id.scrollContent))

        val path = arguments?.getString(ARG_IMAGE_PATH)
        if (path == null) {
            parentFragmentManager.popBackStack()
            return
        }
        imagePath = path
        mode = ScanMode.valueOf(arguments?.getString(ARG_MODE) ?: ScanMode.NON_PACKAGED.name)
        if (mode == ScanMode.NON_PACKAGED) {
            containerShape = ContainerShape.valueOf(
                arguments?.getString(ARG_CONTAINER_SHAPE) ?: ContainerShape.ROUND.name
            )
        }

        ivFoto = view.findViewById(R.id.ivFoto)
        progressBar = view.findViewById(R.id.progressBar)
        tvStatusLoading = view.findViewById(R.id.tvStatusLoading)
        llHasil = view.findViewById(R.id.llHasil)
        llPackagedPanel = view.findViewById(R.id.llPackagedPanel)
        llPackagedRows = view.findViewById(R.id.llPackagedRows)
        llNonPackagedPanel = view.findViewById(R.id.llNonPackagedPanel)
        llNonPackagedRows = view.findViewById(R.id.llNonPackagedRows)
        pillSisaGula = view.findViewById(R.id.pillSisaGula)
        pillSisaGaram = view.findViewById(R.id.pillSisaGaram)
        pillSisaLemak = view.findViewById(R.id.pillSisaLemak)
        tvRecommendation = view.findViewById(R.id.tvRecommendation)
        tvNormalizationNote = view.findViewById(R.id.tvNormalizationNote)
        etFoodName = view.findViewById(R.id.etFoodName)
        tvErrorDiary = view.findViewById(R.id.tvErrorDiary)
        btnTambahDiary = view.findViewById(R.id.btnTambahDiary)
        btnTutup = view.findViewById(R.id.btnTutup)
        ivBack = view.findViewById(R.id.ivBack)
        tvErrorState = view.findViewById(R.id.tvErrorState)

        nutriLevelPill = view.findViewById(R.id.nutriLevelPill)
        tvGradeExplanation = view.findViewById(R.id.tvGradeExplanation)

        // Padding IME (InsetUtils.applyImeAndNavigationBarBottomPadding di
        // atas) CUMA menyediakan RUANG kosong ekstra di bawah supaya konten
        // BISA di-scroll sejauh itu - itu TIDAK otomatis menggeser posisi
        // scroll-nya sendiri begitu keyboard muncul. etFoodName ada di
        // dekat bagian bawah layar ini, jadi tanpa baris di bawah ini,
        // field-nya tetap kepentok/ketutup keyboard walau ruangnya sudah
        // ada, karena tidak ada yang men-scroll ke sana.
        //
        // requestRectangleOnScreen() dipakai (bukan scrollView.scrollTo()
        // manual) karena otomatis menghitung posisi yang benar lewat
        // seluruh rantai parent (termasuk translasi koordinat antar
        // LinearLayout bersarang), tidak perlu hitung offset manual.
        // Delay singkat WAJIB - kalau langsung dipanggil saat fokus,
        // hitungannya masih pakai ukuran layar SEBELUM keyboard/padding
        // IME selesai diterapkan, hasilnya scroll ke posisi yang salah.
        etFoodName.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                v.postDelayed({
                    if (!isAdded) return@postDelayed
                    // Sertakan tinggi tombol "Tambah ke Diary" di bawahnya
                    // juga (bukan cuma field-nya) supaya keduanya kelihatan
                    // sekaligus di atas keyboard.
                    val rect = android.graphics.Rect(0, 0, v.width, v.height + btnTambahDiary.height + dp(24))
                    v.requestRectangleOnScreen(rect, false)
                }, 250)
            }
        }

        // Tampilkan foto asli dulu sebagai preview awal, nanti diganti gambar
        // hasil visualisasi (dengan kotak deteksi) begitu respons pipeline datang.
        val bitmap = BitmapFactory.decodeFile(imagePath)
        if (bitmap != null) ivFoto.setImageBitmap(bitmap)

        // ivBack (panah, pojok kiri atas) - mundur SATU langkah seperti
        // tombol Back biasa, balik ke layar sebelumnya di alur Scan
        // (Confirm/Camera) - konsisten dengan navigasi mundur di
        // layar-layar lain.
        //
        // btnTutup ("Tutup", di bagian hasil deteksi) - beda maksud:
        // user MEMBATALKAN, tidak jadi menyimpan ke Food Diary sama
        // sekali - tapi TETAP di dalam alur Scan, balik ke halaman
        // pemilihan mode scan (ScanModeFragment), BUKAN keluar total ke
        // Home. Pakai popBackStack(SCAN_ROOT_TAG, 0) (lihat
        // MainActivity.returnToScanMode()) supaya SEMUA layar di
        // atasnya (Result, Confirm, Camera - berapa pun banyaknya)
        // langsung terlepas sekaligus, bukan cuma mundur satu langkah.
        ivBack.setOnClickListener { parentFragmentManager.popBackStack() }
        btnTutup.setOnClickListener {
            (requireActivity() as MainActivity).returnToScanMode()
        }
        btnTambahDiary.setOnClickListener { submitToFoodDiary() }

        tvStatusLoading.text = when (mode) {
            ScanMode.PACKAGED -> "Menganalisis gambar..."
            ScanMode.NON_PACKAGED -> "Menganalisis gambar..."
        }

        runScanPipeline()
    }

    // Tidak ada onDestroyView() untuk mengembalikan nav bar di sini -
    // lihat catatan panjang di ScanCameraFragment soal kenapa pola itu
    // dihapus. Nav dipaksa tampil lagi terpusat di
    // MainActivity.clearScanFlowBackStack().

    private fun runScanPipeline() {
        val file = File(imagePath)
        val requestFile = file.asRequestBody("image/jpeg".toMediaTypeOrNull())
        val imagePart = MultipartBody.Part.createFormData("image", file.name, requestFile)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                loadDashboardContext()
                when (mode) {
                    ScanMode.NON_PACKAGED -> handleNonPackagedScan(imagePart)
                    ScanMode.PACKAGED -> handlePackagedScan(imagePart)
                }
            } catch (e: Exception) {
                showErrorState("Gagal terhubung ke server: ${e.message}")
            }
        }
    }

    private fun showVisualization(base64: String?) {
        if (base64.isNullOrEmpty()) return
        try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bitmap != null) ivFoto.setImageBitmap(bitmap)
        } catch (_: Exception) {
            // biarkan foto asli tetap tampil kalau gagal decode
        }
    }

    private suspend fun handleNonPackagedScan(imagePart: MultipartBody.Part) {
        val body: com.nutrilens.app.data.model.NonPackagedScanResponse

        if (com.nutrilens.app.ondevice.OnDeviceConfig.USE_ON_DEVICE_NON_PACKAGED) {
            // Jalur ON-DEVICE - inferensi TFLite berat, WAJIB di background thread.
            val photoBitmap = withContext(kotlinx.coroutines.Dispatchers.IO) {
                android.graphics.BitmapFactory.decodeFile(imagePath)
            }
            if (photoBitmap == null) {
                showErrorState("Gagal membaca foto untuk dianalisis.")
                return
            }
            val result = try {
                withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.nutrilens.app.ondevice.OnDeviceNonPackagedScanner.scan(
                        context = requireContext(),
                        photo = photoBitmap,
                        containerShape = containerShape
                    )
                }
            } catch (e: Exception) {
                showErrorState("Gagal menganalisis gambar (model on-device): ${e.message}")
                return
            }

            // HYBRID FALLBACK - hasil on-device dicurigai kurang lengkap
            // (lihat OnDeviceNonPackagedScanner untuk kondisi pemicunya).
            // Coba verifikasi ulang ke Gemini untuk FOTO INI SAJA (bukan
            // ubah OnDeviceConfig.USE_ON_DEVICE_NON_PACKAGED secara global).
            // Kalau panggilan Gemini gagal, diam-diam TETAP pakai hasil
            // on-device.
            var finalResult = result
            if (result.needsCloudFallback) {
                android.util.Log.d("NutriLensDetect", "Hybrid fallback dipicu: ${result.fallbackReason}")
                val cloudBody = tryCloudFallback(imagePart)
                if (cloudBody != null) {
                    finalResult = result.copy(response = cloudBody, visualizationBitmap = null)
                    modelSource = "gemini" // fallback berhasil - hasil AKHIR datang dari Gemini
                }
                // Kalau cloudBody null (fallback gagal), modelSource TETAP
                // "on_device" - hasil yang benar-benar dipakai/disimpan
                // adalah hasil on-device tadi, bukan Gemini.
            }

            val visualizationBase64 = finalResult.visualizationBitmap?.let {
                com.nutrilens.app.ondevice.OnDeviceNonPackagedScanner.bitmapToBase64(it)
            }
            body = if (visualizationBase64 != null) {
                finalResult.response.copy(visualization_base64 = visualizationBase64)
            } else {
                finalResult.response // hasil Gemini sudah bawa visualization_base64 sendiri
            }
        } else {
            // Jalur SERVER (Gemini) murni.
            modelSource = "gemini"
            val response = try {
                callGeminiNonPackagedScanRaw(imagePart)
            } catch (e: IllegalStateException) {
                showErrorState(e.message ?: "Wadah ini belum didukung jalur server.")
                return
            }
            if (!response.isSuccessful || response.body() == null) {
                showErrorState(serverErrorMessage(response, "Gagal menganalisis gambar (${response.code()})"))
                return
            }
            body = response.body()!!
        }

        renderNonPackagedResult(body)
    }

    /**
     * tryCloudFallback() - panggil endpoint Gemini yang SAMA seperti jalur
     * server biasa, KHUSUS untuk skenario hybrid. @return null kalau gagal
     * - pemanggil WAJIB fallback ke hasil on-device kalau ini null.
     */
    private suspend fun tryCloudFallback(imagePart: MultipartBody.Part): com.nutrilens.app.data.model.NonPackagedScanResponse? {
        return try {
            val response = callGeminiNonPackagedScanRaw(imagePart)
            if (!response.isSuccessful) return null
            response.body()
        } catch (e: Exception) {
            android.util.Log.w("NutriLensDetect", "Hybrid fallback ke Gemini gagal, tetap pakai hasil on-device: ${e.message}")
            null
        }
    }

    /** callGeminiNonPackagedScanRaw() - panggilan mentah ke API Gemini/server, dipakai jalur non-on-device DAN hybrid fallback. */
    private suspend fun callGeminiNonPackagedScanRaw(imagePart: MultipartBody.Part): retrofit2.Response<com.nutrilens.app.data.model.NonPackagedScanResponse> {
        // KETERBATASAN: endpoint server cuma paham geometri LINGKARAN -
        // untuk wadah RECTANGULAR, sengaja GAGAL EKSPLISIT di sini supaya
        // pemanggil tahu harus fallback/tampilkan pesan.
        if (containerShape == ContainerShape.RECTANGULAR) {
            throw IllegalStateException("Verifikasi/scan lewat server belum mendukung wadah persegi panjang - pakai mode on-device atau pilih wadah bulat.")
        }

        val textPlain = "text/plain".toMediaTypeOrNull()
        // Foto SUDAH DI-CROP pas mengikuti wadah bulat - kirim rasio
        // "seluruh foto = piring" (center 0.5,0.5, radius 0.5) supaya
        // server menghitung luas dari lingkaran yang terinskripsi tepat
        // di foto, SAMA PERSIS seperti cara PlateGeometry.fromCroppedPhoto()
        // menghitung di sisi on-device.
        return ApiClient.nonPackagedApi.scan(
            image = imagePart,
            centerXRatio = "0.5".toRequestBody(textPlain),
            centerYRatio = "0.5".toRequestBody(textPlain),
            radiusRatio = "0.5".toRequestBody(textPlain)
        )
    }

    private suspend fun renderNonPackagedResult(body: com.nutrilens.app.data.model.NonPackagedScanResponse) {
        showVisualization(body.visualization_base64)
        nonPackagedVisualizationBase64 = body.visualization_base64

        if (body.detections_count == 0) {
            showErrorState("Tidak ada makanan yang terdeteksi pada gambar. Coba foto ulang dengan pencahayaan lebih baik.")
            return
        }

        val ggl = body.ggl
        finalGulaG = ggl.total_sugar_g
        finalGaramG = ggl.total_salt_g
        // finalLemakG (lemak TOTAL) dipakai untuk baris tampilan & Sisa
        // Harian/Food Diary - BUKAN untuk grading Nutri-Level (lihat
        // ggl.total_sat_fat_g yang dikirim terpisah ke fetchNutriLevelAndShow
        // di bawah, sesuai Kepmenkes 301/2026 yang berbasis lemak JENUH).
        finalLemakG = ggl.total_fat_g

        // Simpan rincian per-item (nama sudah di-humanize, unit gram semua)
        // untuk dikirim ke Food Diary nanti.
        nonPackagedItemsForDiary = ggl.items.map { item ->
            com.nutrilens.app.data.model.FoodDiaryItemDto(
                name = humanizeClassName(item.class_name),
                gula_g = item.sugar_g,
                garam_g = item.salt_g,
                lemak_g = item.fat_g
            )
        }

        llPackagedPanel.visibility = View.GONE
        llNonPackagedPanel.visibility = View.VISIBLE
        llNonPackagedRows.removeAllViews()

        // Warna kotak SAMA persis dengan warna kelas ini di gambar
        // visualisasi (lihat FoodPalette.kt).
        ggl.items.forEachIndexed { index, item ->
            addNonPackagedRow(
                color = com.nutrilens.app.util.FoodPalette.colorFor(index),
                name = humanizeClassName(item.class_name),
                gula = "${formatNum(item.sugar_g)}g",
                garam = "${formatNum(item.salt_g)}mg",
                lemak = "${formatNum(item.fat_g)}g"
            )
        }

        applySisaHarianPills(finalGulaG, finalGaramG, finalLemakG)

        val suggestedName = ggl.items.joinToString(", ") { humanizeClassName(it.class_name) }
        etFoodName.setText(suggestedName)

        // Grading Nutri-Level non-kemasan pakai Kepmenkes 301/2026 - lemak
        // JENUH (ggl.total_sat_fat_g), BUKAN lemak total (finalLemakG).
        fetchNutriLevelAndShow(finalGulaG, finalGaramG, ggl.total_sat_fat_g, NUTRILEVEL_SOURCE_NONKEMASAN)
    }

    private suspend fun handlePackagedScan(imagePart: MultipartBody.Part) {
        val body: com.nutrilens.app.data.model.PackagedScanResponse
        modelSource = if (com.nutrilens.app.ondevice.OnDeviceConfig.USE_ON_DEVICE_PACKAGED) "on_device" else "gemini"

        if (com.nutrilens.app.ondevice.OnDeviceConfig.USE_ON_DEVICE_PACKAGED) {
            // Jalur ON-DEVICE - inferensi TFLite + ML Kit OCR, WAJIB di background thread.
            val photoBitmap = withContext(kotlinx.coroutines.Dispatchers.IO) {
                android.graphics.BitmapFactory.decodeFile(imagePath)
            }
            if (photoBitmap == null) {
                showErrorState("Gagal membaca foto untuk dianalisis.")
                return
            }
            body = try {
                withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.nutrilens.app.ondevice.OnDevicePackagedScanner.scan(
                        context = requireContext(),
                        photo = photoBitmap
                    )
                }
            } catch (e: Exception) {
                showErrorState("Gagal menganalisis gambar (model on-device): ${e.message}")
                return
            }
        } else {
            // Jalur SERVER (Gemini) - kode lama, TIDAK diubah.
            val response = ApiClient.packagedApi.scan(imagePart)
            if (!response.isSuccessful || response.body() == null) {
                showErrorState(serverErrorMessage(response, "Gagal menganalisis gambar (${response.code()})"))
                return
            }
            body = response.body()!!
        }

        showVisualization(body.visualization_base64)

        when (body.status) {
            "table_not_found" -> {
                showErrorState("Tabel Informasi Nilai Gizi tidak ditemukan pada gambar. Pastikan tabel terlihat jelas dan coba lagi.")
                return
            }
            "ocr_empty" -> {
                showErrorState("Tabel gizi terdeteksi, tapi teksnya tidak terbaca. Coba foto lebih dekat & pastikan tidak blur.")
                return
            }
        }

        // Nilai KONSUMSI SELURUH KEMASAN (per-sajian x jumlah sajian dalam
        // kemasan) - dipakai untuk Sisa Harian & disimpan ke Food Diary.
        // Lemak DI SINI WAJIB LemakTotal - JANGAN LemakJenuh. Fallback ke
        // ggl_summary (per-sajian) kalau consumption estimate-nya null.
        val gula = body.ggl_consumption_estimate.Gula ?: body.ggl_summary.Gula ?: 0.0
        val garam = body.ggl_consumption_estimate.Garam ?: body.ggl_summary.Garam ?: 0.0
        val lemak = body.ggl_consumption_estimate.LemakTotal ?: body.ggl_summary.LemakTotal ?: 0.0
        finalGulaG = gula
        finalGaramG = garam
        finalLemakG = lemak

        // Nilai per-100mL (kalau berhasil dinormalisasi) - KHUSUS untuk
        // menentukan grade Nutri-Level A-D. Lemak DI SINI WAJIB LemakTotal
        // (basis Peraturan BPOM No. 10/2026 Lampiran V untuk pangan
        // kemasan) - JANGAN LemakJenuh (itu basis Kepmenkes, dipakai untuk
        // non-kemasan saja - lihat renderNonPackagedResult()).
        val gula100 = body.ggl_summary_per_100ml.Gula ?: body.ggl_summary.Gula ?: 0.0
        val garam100 = body.ggl_summary_per_100ml.Garam ?: body.ggl_summary.Garam ?: 0.0
        val lemak100 = body.ggl_summary_per_100ml.LemakTotal ?: body.ggl_summary.LemakTotal ?: 0.0

        llNonPackagedPanel.visibility = View.GONE
        llPackagedPanel.visibility = View.VISIBLE
        llPackagedRows.removeAllViews()

        // Baris ditampilkan pakai nilai KONSUMSI (gula/garam/lemak di atas),
        // BUKAN angka per-sajian seperti tercetak di label.
        addPackagedRow("Gula Total", "${formatNum(gula)}g", gula, body.nutrients.sugar?.is_estimated == true)
        addPackagedRow("Garam (Na)", "${formatNum(garam)}g", garam, body.nutrients.salt?.is_estimated == true)
        addPackagedRow("Lemak Total", "${formatNum(lemak)}g", lemak, body.nutrients.fat_total?.is_estimated == true)

        val servingsPerPackage = body.servings_per_package

        // Nama otomatis berdasar SATUAN takaran saji yang terbaca di label:
        // "g" -> Makanan Kemasan, "ml" -> Minuman Kemasan, satuan lain/tidak
        // terdeteksi -> "Makanan/Minuman Kemasan" (tidak dikosongkan, supaya
        // user tetap punya nilai awal yang masuk akal walau kurang spesifik).
        // Field tetap EditText biasa (bukan dikunci), jadi user masih bebas
        // mengubahnya sendiri - ini cuma nilai AWAL.
        etFoodName.setText(
            when (body.serving_unit?.lowercase()) {
                "ml" -> "Minuman Kemasan"
                "g" -> "Makanan Kemasan"
                else -> "Makanan/Minuman Kemasan"
            }
        )
        etFoodName.hint = "Nama Makanan (isi manual)"

        fetchNutriLevelAndShow(gula100, garam100, lemak100, NUTRILEVEL_SOURCE_KEMASAN)
    }

    private suspend fun fetchNutriLevelAndShow(
        gulaForGrade: Double,
        garamForGrade: Double,
        lemakForGrade: Double,
        sumber: String
    ) {
        val nutriResponse = ApiClient.nutriLevelApi.getNutriLevel(
            NutriLevelRequest(gulaForGrade, garamForGrade, lemakForGrade, sumber)
        )

        if (!nutriResponse.isSuccessful || nutriResponse.body() == null) {
            showErrorState(serverErrorMessage(nutriResponse, "Gagal menghitung Nutri-Level (${nutriResponse.code()})"))
            return
        }

        val nutri: NutriLevelResponse = nutriResponse.body()!!
        finalGrade = nutri.grade
        // Semua nutrisi yang grade-nya SAMA dengan grade akhir - dari
        // NutriLevelResponse.detail (map per-nutrisi), BUKAN cuma satu
        // "worst_nutrient" - supaya kalau ada 2 yang sama-sama D, keduanya
        // disebut (lihat NutriLevelExplainer.explainPackaged()).
        finalWorstNutrients = nutri.detail.filterValues { it.grade == nutri.grade }.keys.toList()
        // Nutrisi yang gradenya C ATAU D, DAN level-nya benar-benar lebih
        // tinggi/parah daripada grade akhir - dipakai KHUSUS kemasan untuk
        // mengingatkan kalau ada nutrisi lain yang benar-benar bermasalah
        // (BPOM ambil level TERENDAH, jadi grade A/B sekalipun bisa saja
        // diam-diam punya nutrisi lain setinggi C/D).
        //
        // SENGAJA bukan "level tertinggi di antara ketiganya" lagi - kalau
        // grade akhir A dan nutrisi lain cuma sampai B (belum C/D), tidak
        // perlu kalimat "Namun..." sama sekali, cukup "Level A: Menunjukkan
        // ... pada level terendah" (lihat NutriLevelExplainer.explainPackaged()).
        //
        // PENTING: syarat "level > finalGradeLevel" WAJIB ada - tanpa ini,
        // kalau grade akhir sudah D, nutrisi lain yang cuma C (levelnya
        // lebih RENDAH/lebih baik dari D) akan salah ikut ditandai sebagai
        // "justru tergolong lebih tinggi", padahal C < D.
        val finalGradeLevel = nutri.detail.values.firstOrNull { it.grade == nutri.grade }?.level
        finalHighestNutrients = nutri.detail
            .filterValues { detail ->
                (detail.grade.equals("C", ignoreCase = true) || detail.grade.equals("D", ignoreCase = true)) &&
                        (finalGradeLevel == null || detail.level > finalGradeLevel)
            }
            .keys.toList()
        highlightGrade(nutri.grade)
        showGradeExplanation(nutri.grade, finalWorstNutrients, finalHighestNutrients)

        // Rekomendasi di sini SENGAJA tidak pakai nutri.recommendation, tapi
        // dihitung dari proyeksi konsumsi HARI INI dibanding batas harian -
        // supaya konsisten dengan pill "Sisa Harian" di atas dan dengan
        // banner di Home Dashboard.
        showProjectedRecommendation()

        showLoading(false)
        llHasil.visibility = View.VISIBLE
    }

    /** Cerminan persis logic dashboard_banner.py di backend - dibuat konsisten
     *  supaya rekomendasi di layar ini sinkron dengan banner di Home. */
    private fun showProjectedRecommendation() {
        val projGula = if (dailyLimitGula > 0) (consumedTodayGula + finalGulaG) / dailyLimitGula * 100 else 0.0
        val projGaram = if (dailyLimitGaram > 0) (consumedTodayGaram + finalGaramG) / dailyLimitGaram * 100 else 0.0
        val projLemak = if (dailyLimitLemak > 0) (consumedTodayLemak + finalLemakG) / dailyLimitLemak * 100 else 0.0

        val percentages = linkedMapOf("Gula" to projGula, "Garam" to projGaram, "Lemak" to projLemak)

        data class Item(val label: String, val percent: Double, val tier: String)

        val items = percentages.mapNotNull { (label, percent) ->
            when {
                percent >= 200.0 -> Item(label, percent, "hindari")
                percent >= 100.0 -> Item(label, percent, "melebihi")
                percent >= 60.0 -> Item(label, percent, "mendekati")
                else -> null
            }
        }.sortedByDescending { it.percent }

        if (items.isEmpty()) {
            tvRecommendation.text = "Status GGL: Aman. Estimasi konsumsi gula, garam, dan lemak dari " +
                    "makanan ini masih dalam batas aman hari ini."
            tvRecommendation.setBackgroundResource(R.drawable.bg_panel_green)
            return
        }

        val hindariItems = items.filter { it.tier == "hindari" }
        val melebihiItems = items.filter { it.tier == "melebihi" }
        val mendekatiItems = items.filter { it.tier == "mendekati" }

        fun formatItems(list: List<Item>) = list.joinToString(" dan ") { "${it.label} (${round(it.percent).toInt()}%)" }

        val messageParts = mutableListOf<String>()
        if (hindariItems.isNotEmpty()) {
            messageParts.add("Konsumsi ${formatItems(hindariItems)} sudah mencapai 200% atau lebih dari batas harian. " +
                    "Sebaiknya TIDAK dikonsumsi sama sekali, bukan sekadar dikurangi.")
        }
        if (melebihiItems.isNotEmpty()) {
            messageParts.add("Konsumsi ${formatItems(melebihiItems)} anda akan MELEBIHI batas konsumsi harian kalau makanan ini dikonsumsi.")
        }
        if (mendekatiItems.isNotEmpty()) {
            messageParts.add("Konsumsi ${formatItems(mendekatiItems)} akan mendekati batas konsumsi harian.")
        }
        // "Disarankan mengurangi" hanya relevan untuk item yang belum sampai
        // 200% (tier melebihi/mendekati).
        val kurangiLabels = (melebihiItems + mendekatiItems).map { it.label }
        if (kurangiLabels.isNotEmpty()) {
            val joined = if (kurangiLabels.size == 1) kurangiLabels[0]
            else kurangiLabels.dropLast(1).joinToString(", ") + " dan " + kurangiLabels.last()
            messageParts.add("Disarankan mengurangi konsumsi $joined untuk sisa hari ini.")
        }

        tvRecommendation.text = messageParts.joinToString(" ")
        tvRecommendation.setBackgroundResource(
            if (hindariItems.isNotEmpty() || melebihiItems.isNotEmpty()) R.drawable.bg_panel_red else R.drawable.bg_panel_yellow
        )
    }

    /** Tandai grade yang aktif/terdeteksi - lingkaran besar akan "meletus" di atas bar ABCD yang menyatu. */
    private fun highlightGrade(grade: String) {
        nutriLevelPill.grade = grade
    }

    /** showGradeExplanation() - isi 3 TextView penjelasan di bawah pill
     *  ABCD, pakai teks baku dari NutriLevelExplainer supaya SAMA persis
     *  dengan yang ditampilkan lagi nanti di FoodDiaryDetailActivity. */
    private fun showGradeExplanation(grade: String, worstNutrients: List<String>, highestNutrients: List<String> = emptyList()) {
        val text = com.nutrilens.app.util.NutriLevelExplainer.explain(grade, mode == ScanMode.NON_PACKAGED, worstNutrients, highestNutrients)
        tvGradeExplanation.text = text
        tvGradeExplanation.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    // Nilai default dipakai HANYA kalau panggilan ke /api/dashboard gagal
    // (misal belum login/token invalid) - supaya UI tetap menampilkan sesuatu.
    private var dailyLimitGula = 50.0
    private var dailyLimitGaram = 5.0
    private var dailyLimitLemak = 67.0
    private var consumedTodayGula = 0.0
    private var consumedTodayGaram = 0.0
    private var consumedTodayLemak = 0.0

    private suspend fun loadDashboardContext() {
        try {
            val response = ApiClient.dashboardApi.getDashboard()
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                dailyLimitGula = body.daily_limit.gula_g
                dailyLimitGaram = body.daily_limit.garam_g
                dailyLimitLemak = body.daily_limit.lemak_g
                consumedTodayGula = body.consumed_today.gula_g
                consumedTodayGaram = body.consumed_today.garam_g
                consumedTodayLemak = body.consumed_today.lemak_g
            }
        } catch (_: Exception) {
            // biarkan pakai nilai default di atas kalau gagal ambil dashboard
        }
    }

    private fun applySisaHarianPills(gulaG: Double, garamG: Double, lemakG: Double) {
        setPill(pillSisaGula, dailyLimitGula - consumedTodayGula - gulaG)
        setPill(pillSisaGaram, dailyLimitGaram - consumedTodayGaram - garamG)
        setPill(pillSisaLemak, dailyLimitLemak - consumedTodayLemak - lemakG)
    }

    private fun setPill(pill: TextView, sisa: Double) {
        if (sisa < 0) {
            pill.text = "Melebihi batas"
            pill.setBackgroundResource(R.drawable.bg_pill_red)
            pill.setTextColor(ContextCompat.getColor(requireContext(), R.color.merah_pill_teks))
        } else {
            pill.text = "${formatNum(sisa)}g tersisa"
            pill.setBackgroundResource(R.drawable.bg_pill_green)
            pill.setTextColor(ContextCompat.getColor(requireContext(), R.color.hijau_pill_teks))
        }
    }

    private fun addPackagedRow(label: String, valueText: String, valueGForSisa: Double, isEstimated: Boolean = false) {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        row.addView(textCell(label, 1f, R.color.teks_gelap, 12f))
        // "~estimasi" - tanda nilai ini HASIL FALLBACK, BUKAN angka yang
        // benar-benar terbaca langsung dari tabel. Lihat
        // NutrientParser.kt (parseFat()) untuk kapan ini dipicu.
        val displayText = if (isEstimated) "$valueText ~estimasi" else valueText
        row.addView(textCell(displayText, 1f, R.color.teks_gelap, 12f))

        val (sisaLimit, sisaConsumed) = when (label) {
            "Gula Total" -> dailyLimitGula to consumedTodayGula
            "Garam (Na)" -> dailyLimitGaram to consumedTodayGaram
            else -> dailyLimitLemak to consumedTodayLemak
        }
        val sisa = sisaLimit - sisaConsumed - valueGForSisa

        val pill = TextView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
            gravity = android.view.Gravity.CENTER
            textSize = 10f
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        setPill(pill, sisa)
        row.addView(pill)

        llPackagedRows.addView(row)
    }

    private fun addNonPackagedRow(color: Int, name: String, gula: String, garam: String, lemak: String) {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val nameCell = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f)
        }
        val square = View(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(6) }
            setBackgroundColor(color)
        }
        nameCell.addView(square)
        nameCell.addView(textCell(name, 1f, R.color.teks_gelap, 12f))

        row.addView(nameCell)
        row.addView(textCell(gula, 1f, R.color.teks_gelap, 12f))
        row.addView(textCell(garam, 1f, R.color.teks_gelap, 12f))
        row.addView(textCell(lemak, 1f, R.color.teks_gelap, 12f))

        llNonPackagedRows.addView(row)
    }

    private fun textCell(text: String, weight: Float, colorRes: Int, sizeSp: Float): TextView {
        return TextView(requireContext()).apply {
            this.text = text
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            setTextColor(ContextCompat.getColor(requireContext(), colorRes))
            textSize = sizeSp
        }
    }

    private fun formatNum(value: Double): String {
        val rounded = round(value * 100) / 100.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }

    private fun humanizeClassName(className: String): String {
        return className.split("_").joinToString(" ") { word ->
            word.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
            }
        }
    }

    /**
     * getThumbnailBase64() - untuk mode NON_PACKAGED, pakai foto hasil
     * gambar server (poligon + label makanan) supaya yang tersimpan ke
     * Food Diary menunjukkan apa yang terdeteksi sistem - bukan cuma foto
     * polos. Fallback ke foto asli kalau server gagal generate visualisasi,
     * atau untuk mode PACKAGED.
     *
     * String base64 dari server dipakai LANGSUNG tanpa decode+recompress
     * ulang - hindari kompresi ganda.
     */
    private fun getThumbnailBase64(): String? {
        if (mode == ScanMode.NON_PACKAGED && !nonPackagedVisualizationBase64.isNullOrEmpty()) {
            return nonPackagedVisualizationBase64
        }
        return try {
            val bytes = File(imagePath).readBytes()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    private fun submitToFoodDiary() {
        val foodName = etFoodName.text.toString().trim()
        if (foodName.isEmpty()) {
            tvErrorDiary.text = "Nama makanan wajib diisi"
            tvErrorDiary.visibility = View.VISIBLE
            return
        }
        tvErrorDiary.visibility = View.GONE

        val typeStr = if (mode == ScanMode.PACKAGED) "packaged" else "non_packaged"

        btnTambahDiary.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.foodDiaryApi.createEntry(
                    FoodDiaryRequest(
                        food_name = foodName,
                        type = typeStr,
                        gula_g = finalGulaG,
                        garam_g = finalGaramG,
                        lemak_g = finalLemakG,
                        nutri_level = finalGrade,
                        image_base64 = getThumbnailBase64(),
                        items = if (mode == ScanMode.NON_PACKAGED) nonPackagedItemsForDiary else null,
                        model_source = modelSource,
                        worst_nutrient = finalWorstNutrients.joinToString(",").ifEmpty { null },
                        // KHUSUS kemasan - untuk nonkemasan (Kepmenkes,
                        // worst-wins) ini selalu identik dengan worst_nutrient
                        // di atas (grade = level tertinggi = level tertinggi),
                        // jadi tidak perlu dikirim dobel.
                        highest_nutrient = if (mode == ScanMode.PACKAGED) {
                            finalHighestNutrients.joinToString(",").ifEmpty { null }
                        } else {
                            null
                        }
                    )
                )
                if (response.isSuccessful) {
                    Toast.makeText(requireContext(), "Tersimpan ke Food Diary", Toast.LENGTH_SHORT).show()
                    (requireActivity() as MainActivity).exitScanFlowToTab(MainActivity.Tab.HOME)
                } else {
                    tvErrorDiary.text = "Gagal menyimpan (${response.code()})"
                    tvErrorDiary.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                tvErrorDiary.text = "Gagal terhubung ke server: ${e.message}"
                tvErrorDiary.visibility = View.VISIBLE
            } finally {
                if (isAdded) btnTambahDiary.isEnabled = true
            }
        }
    }

    private fun showLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        tvStatusLoading.visibility = if (loading) View.VISIBLE else View.GONE
    }

    /**
     * serverErrorMessage() - server sekarang SELALU mengirim body JSON
     * {"error": "..."} untuk response gagal, tapi Retrofit taruh itu di
     * errorBody(), bukan body() - jadi kalau tidak dibaca manual di sini,
     * pesannya hilang. Fallback ke pesan default kalau body kosong/bukan
     * format yang diharapkan.
     */
    private fun serverErrorMessage(response: retrofit2.Response<*>, fallback: String): String {
        return try {
            val raw = response.errorBody()?.string()
            if (raw.isNullOrBlank()) return fallback
            val json = org.json.JSONObject(raw)
            json.optString("error", fallback)
        } catch (e: Exception) {
            fallback
        }
    }

    private fun showErrorState(message: String) {
        showLoading(false)
        llHasil.visibility = View.GONE
        tvErrorState.text = message
        tvErrorState.visibility = View.VISIBLE
    }

    companion object {
        private const val ARG_IMAGE_PATH = "arg_image_path"
        private const val ARG_MODE = "arg_mode"
        private const val ARG_CONTAINER_SHAPE = "arg_container_shape"

        fun newInstance(imagePath: String, mode: ScanMode, containerShape: ContainerShape?): ScanResultFragment =
            ScanResultFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_IMAGE_PATH, imagePath)
                    putString(ARG_MODE, mode.name)
                    containerShape?.let { putString(ARG_CONTAINER_SHAPE, it.name) }
                }
            }
    }
}