package com.nutrilens.app.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.nutrilens.app.R
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.util.ImageUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * ScanCameraFragment.kt - konversi dari ScanCameraActivity.kt (dulu
 * Activity terpisah, pindah ke layar berikutnya lewat startActivity+
 * Intent). Sekarang layar KEDUA di alur Scan, dipush lewat
 * MainActivity.pushScanScreen() - lihat ScanModeFragment/MainActivity.
 *
 * CameraX di-bind ke viewLifecycleOwner (BUKAN lifecycle Activity lagi) -
 * kamera otomatis lepas begitu Fragment ini diganti (pushScanScreen
 * berikutnya menghancurkan view Fragment ini), tidak perlu unbind manual.
 */
class ScanCameraFragment : Fragment() {

    private lateinit var previewView: PreviewView
    private lateinit var btnCapture: MaterialButton
    private lateinit var progressBar: ProgressBar
    private var imageCapture: ImageCapture? = null
    private lateinit var mode: ScanMode

    // Bentuk wadah - HANYA relevan untuk mode NON_PACKAGED (Scan Makanan).
    // Default BULAT (ContainerShape.ROUND), sama seperti sebelumnya.
    private var containerShape: ContainerShape = ContainerShape.ROUND

    private lateinit var plateGuideOverlay: PlateOverlayView
    private lateinit var tvPlateHint: TextView
    private lateinit var tableBoxGuideOverlay: TableBoxOverlayView
    private lateinit var tvTableBoxHint: TextView

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            Toast.makeText(requireContext(), "Izin kamera diperlukan untuk fitur scan", Toast.LENGTH_LONG).show()
            parentFragmentManager.popBackStack()
        }
    }

    /** Launcher untuk memilih foto dari galeri - tidak perlu izin storage khusus. */
    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@registerForActivityResult

        setLoading(true)
        val bitmap = ImageUtils.loadBitmapFromUri(requireContext(), uri)
        if (bitmap == null) {
            setLoading(false)
            Toast.makeText(requireContext(), "Gagal membuka gambar yang dipilih", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }

        val outputFile = newCacheFile()
        ImageUtils.resizeAndSaveJpeg(requireContext(), bitmap, outputFile)
        bitmap.recycle()
        setLoading(false)

        if (mode == ScanMode.NON_PACKAGED) {
            // Mode non-kemasan (galeri) TETAP lewat layar konfirmasi -
            // foto galeri tidak pernah melalui tahap "user posisikan
            // overlay" seperti live-view kamera, jadi tetap butuh
            // dikonfirmasi manual.
            mainActivity().pushScanScreen(
                PlateConfirmFragment.newInstance(outputFile.absolutePath, containerShape)
            )
        } else {
            mainActivity().pushScanScreen(
                TableBoxConfirmFragment.newInstance(outputFile.absolutePath)
            )
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_scan_camera, container, false)
    }

    /** Nav bar disembunyikan KHUSUS selama layar kamera ini yang teratas
     *  (beda dari ScanModeFragment/Confirm/Result yang tetap menampilkan
     *  nav) - supaya pratinjau kamera dapat ruang penuh sampai tepi bawah
     *  layar. Dikembalikan lagi di onDestroyView() supaya tidak "nyangkut"
     *  tersembunyi begitu Fragment ini tidak lagi jadi layar teratas (baik
     *  lanjut ke Confirm, maupun balik ke ScanModeFragment lewat tombol
     *  Back). Lihat MainActivity.setBottomNavVisible().
     *
     *  SENGAJA pakai onViewCreated()/onDestroyView() - BUKAN
     *  onResume()/onPause() seperti sebelumnya. onPause() Fragment ini
     *  ikut terpicu untuk kehilangan foreground SEMENTARA yang tidak
     *  benar-benar meninggalkan layar kamera (mis. buka gallery picker
     *  sistem lewat btnGallery di bawah), yang bikin nav bar muncul
     *  sekilas padahal user belum pindah dari layar ini. onDestroyView()
     *  hanya terpicu saat view Fragment ini betul-betul dihancurkan
     *  (di-replace() lanjut ke layar berikutnya, atau di-pop kembali ke
     *  ScanModeFragment) - sama seperti pola CameraX yang sudah dipakai
     *  di sini (viewLifecycleOwner, bukan lifecycle Activity). */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        mainActivity().setBottomNavVisible(false)
        // WAJIB DI SINI (bukan di layar Scan lain) - bottomNavRoot yang
        // biasanya menyediakan ruang aman dari navigation bar sistem
        // SENGAJA disembunyikan khusus di layar ini (baris di atas), jadi
        // tombol jepret/galeri di bagian bawah kehilangan "bantalan" itu -
        // tanpa ini, tombolnya bisa ketutup navigation bar 3-tombol klasik.
        com.nutrilens.app.util.InsetUtils.applyNavigationBarBottomPadding(view)

        mode = ScanMode.valueOf(arguments?.getString(ARG_MODE) ?: ScanMode.NON_PACKAGED.name)

        previewView = view.findViewById(R.id.previewView)
        btnCapture = view.findViewById(R.id.btnCapture)
        progressBar = view.findViewById(R.id.progressBar)

        view.findViewById<TextView>(R.id.tvModeLabel).text = when (mode) {
            ScanMode.PACKAGED -> "Scan Tabel Gizi"
            ScanMode.NON_PACKAGED -> "Scan Makanan"
        }

        // Panduan lingkaran/kotak piring HANYA relevan untuk mode
        // non-kemasan (bergantung containerShape). Panduan kotak tabel
        // gizi HANYA relevan untuk mode kemasan - posisi tabel murni
        // ditentukan manual oleh user.
        plateGuideOverlay = view.findViewById(R.id.plateGuideOverlay)
        tvPlateHint = view.findViewById(R.id.tvPlateHint)
        tableBoxGuideOverlay = view.findViewById(R.id.tableBoxGuideOverlay)
        tvTableBoxHint = view.findViewById(R.id.tvTableBoxHint)
        val toggleContainerShape = view.findViewById<MaterialButtonToggleGroup>(R.id.toggleContainerShape)

        when (mode) {
            ScanMode.NON_PACKAGED -> {
                toggleContainerShape.visibility = View.VISIBLE
                toggleContainerShape.check(R.id.btnShapeRound)
                showOverlayForCurrentContainerShape()
                toggleContainerShape.addOnButtonCheckedListener { _, checkedId, isChecked ->
                    if (!isChecked) return@addOnButtonCheckedListener
                    containerShape = if (checkedId == R.id.btnShapeRound) {
                        ContainerShape.ROUND
                    } else {
                        ContainerShape.RECTANGULAR
                    }
                    showOverlayForCurrentContainerShape()
                }
            }
            ScanMode.PACKAGED -> {
                tableBoxGuideOverlay.editable = false
                tableBoxGuideOverlay.setRatios(
                    TableBoxOverlayView.CAMERA_GUIDE_LEFT_RATIO,
                    TableBoxOverlayView.CAMERA_GUIDE_TOP_RATIO,
                    TableBoxOverlayView.CAMERA_GUIDE_RIGHT_RATIO,
                    TableBoxOverlayView.CAMERA_GUIDE_BOTTOM_RATIO
                )
                tableBoxGuideOverlay.visibility = View.VISIBLE
                tvTableBoxHint.visibility = View.VISIBLE
            }
        }

        btnCapture.setOnClickListener { takePhoto() }
        view.findViewById<View>(R.id.btnGallery).setOnClickListener {
            pickImageLauncher.launch("image/*")
        }
        view.findViewById<View>(R.id.btnBack).setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun mainActivity() = requireActivity() as MainActivity

    /** showOverlayForCurrentContainerShape() - KHUSUS mode NON_PACKAGED, ganti overlay live-view sesuai containerShape terpilih. */
    private fun showOverlayForCurrentContainerShape() {
        when (containerShape) {
            ContainerShape.ROUND -> {
                tableBoxGuideOverlay.visibility = View.GONE
                tvTableBoxHint.visibility = View.GONE

                plateGuideOverlay.editable = false
                plateGuideOverlay.setRatios(
                    PlateOverlayView.CAMERA_GUIDE_CENTER_X_RATIO,
                    PlateOverlayView.CAMERA_GUIDE_CENTER_Y_RATIO,
                    PlateOverlayView.CAMERA_GUIDE_RADIUS_RATIO
                )
                plateGuideOverlay.visibility = View.VISIBLE
                tvPlateHint.text = "Posisikan piring di dalam lingkaran, foto dari atas"
                tvPlateHint.visibility = View.VISIBLE
            }
            ContainerShape.RECTANGULAR -> {
                plateGuideOverlay.visibility = View.GONE
                tvPlateHint.visibility = View.GONE

                tableBoxGuideOverlay.editable = false
                tableBoxGuideOverlay.setRatios(
                    TableBoxOverlayView.PLATE_RECT_GUIDE_LEFT_RATIO,
                    TableBoxOverlayView.PLATE_RECT_GUIDE_TOP_RATIO,
                    TableBoxOverlayView.PLATE_RECT_GUIDE_RIGHT_RATIO,
                    TableBoxOverlayView.PLATE_RECT_GUIDE_BOTTOM_RATIO
                )
                tableBoxGuideOverlay.visibility = View.VISIBLE
                tvTableBoxHint.text = "Posisikan wadah di dalam kotak, foto dari atas"
                tvTableBoxHint.visibility = View.VISIBLE
            }
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()

            try {
                cameraProvider.unbindAll()

                // PENTING: viewPort WAJIB dipakai supaya field-of-view foto
                // JPEG hasil ImageCapture SAMA PERSIS dengan apa yang
                // tampil di PreviewView - lihat catatan panjang di versi
                // Activity sebelumnya (tidak diubah).
                val viewPort = previewView.viewPort
                val useCaseGroupBuilder = UseCaseGroup.Builder()
                    .addUseCase(preview)
                    .addUseCase(imageCapture!!)
                if (viewPort != null) {
                    useCaseGroupBuilder.setViewPort(viewPort)
                }

                cameraProvider.bindToLifecycle(
                    viewLifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, useCaseGroupBuilder.build()
                )
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal membuka kamera: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    // onDestroyView() SENGAJA tidak mengembalikan nav bar ke visible di
    // sini (beda dari versi sebelumnya). Kalau layar TUJUAN berikutnya
    // (Confirm/Result) juga mau nav tetap tersembunyi, panggilan set
    // true di sini bisa OVERRIDE-BELAKANGAN panggilan set false milik
    // layar baru itu - urutan pemanggilan onDestroyView() milik fragment
    // LAMA vs onViewCreated() milik fragment BARU dalam satu
    // replace() TIDAK terjamin (fragment baru sering duluan). Sekarang
    // tiap layar cuma MENYATAKAN kondisi nav yang dia mau lewat
    // onViewCreated() masing-masing - lihat ScanModeFragment (true) vs
    // Camera/Confirm/Result (false). Nav dipaksa tampil lagi HANYA di
    // satu titik terpusat: MainActivity.clearScanFlowBackStack(), saat
    // benar-benar keluar dari seluruh alur Scan.

    private fun newCacheFile(): File {
        val fileName = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(System.currentTimeMillis())
        return File(requireContext().cacheDir, "SCAN_${fileName}.jpg")
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return

        val rawFile = File(requireContext().cacheDir, "RAW_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()

        setLoading(true)
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // Foto dari kamera HP biasanya beresolusi sangat tinggi -
                    // kecilkan dulu sebelum dipakai.
                    val bitmap = android.graphics.BitmapFactory.decodeFile(rawFile.absolutePath)
                    rawFile.delete()

                    if (bitmap == null) {
                        setLoading(false)
                        Toast.makeText(requireContext(), "Gagal memproses foto", Toast.LENGTH_LONG).show()
                        return
                    }

                    val finalFile = newCacheFile()
                    ImageUtils.resizeAndSaveJpeg(requireContext(), bitmap, finalFile)
                    bitmap.recycle()
                    setLoading(false)

                    // Foto dari KAMERA TIDAK lewat layar konfirmasi -
                    // langsung di-crop pakai rasio panduan STATIS yang sama
                    // seperti di live-view. Foto dari GALERI tetap lewat
                    // konfirmasi (lihat pickImageLauncher).
                    if (mode == ScanMode.NON_PACKAGED) {
                        cropNonPackagedAndGoToResult(finalFile)
                    } else {
                        cropTableBoxAndGoToResult(finalFile)
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    setLoading(false)
                    Toast.makeText(
                        requireContext(),
                        "Gagal mengambil foto: ${exception.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        btnCapture.isEnabled = !loading
    }

    /**
     * cropNonPackagedAndGoToResult() - KHUSUS mode non-kemasan, foto dari
     * KAMERA. Potong `file` langsung pakai rasio panduan STATIS sesuai
     * containerShape yang aktif saat live-view, lalu langsung lanjut ke
     * ScanResultFragment - TANPA layar konfirmasi.
     */
    private fun cropNonPackagedAndGoToResult(file: File) {
        setLoading(true)
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
        if (bitmap == null) {
            setLoading(false)
            Toast.makeText(requireContext(), "Gagal memproses foto", Toast.LENGTH_LONG).show()
            return
        }

        val w = bitmap.width
        val h = bitmap.height
        val left: Int
        val top: Int
        val right: Int
        val bottom: Int

        if (containerShape == ContainerShape.ROUND) {
            val cx = PlateOverlayView.CAMERA_GUIDE_CENTER_X_RATIO * w
            val cy = PlateOverlayView.CAMERA_GUIDE_CENTER_Y_RATIO * h
            val r = PlateOverlayView.CAMERA_GUIDE_RADIUS_RATIO * minOf(w, h)
            left = (cx - r).toInt().coerceIn(0, w - 1)
            top = (cy - r).toInt().coerceIn(0, h - 1)
            right = (cx + r).toInt().coerceIn(left + 1, w)
            bottom = (cy + r).toInt().coerceIn(top + 1, h)
        } else {
            left = (TableBoxOverlayView.PLATE_RECT_GUIDE_LEFT_RATIO * w).toInt().coerceIn(0, w - 1)
            top = (TableBoxOverlayView.PLATE_RECT_GUIDE_TOP_RATIO * h).toInt().coerceIn(0, h - 1)
            right = (TableBoxOverlayView.PLATE_RECT_GUIDE_RIGHT_RATIO * w).toInt().coerceIn(left + 1, w)
            bottom = (TableBoxOverlayView.PLATE_RECT_GUIDE_BOTTOM_RATIO * h).toInt().coerceIn(top + 1, h)
        }

        val cropped = android.graphics.Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        val croppedFile = newCacheFile()
        ImageUtils.resizeAndSaveJpeg(requireContext(), cropped, croppedFile)
        if (cropped !== bitmap) cropped.recycle()
        bitmap.recycle()
        setLoading(false)

        mainActivity().pushScanScreen(
            ScanResultFragment.newInstance(croppedFile.absolutePath, ScanMode.NON_PACKAGED, containerShape)
        )
    }

    /**
     * cropTableBoxAndGoToResult() - KHUSUS mode kemasan, foto dari KAMERA
     * (bukan galeri). Potong `file` langsung pakai rasio kotak panduan
     * STATIS yang sama seperti di live-view, lalu langsung lanjut ke
     * ScanResultFragment - TANPA layar konfirmasi.
     */
    private fun cropTableBoxAndGoToResult(file: File) {
        setLoading(true)
        val bitmap = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
        if (bitmap == null) {
            setLoading(false)
            Toast.makeText(requireContext(), "Gagal memproses foto", Toast.LENGTH_LONG).show()
            return
        }

        val w = bitmap.width
        val h = bitmap.height
        val left = (TableBoxOverlayView.CAMERA_GUIDE_LEFT_RATIO * w).toInt().coerceIn(0, w - 1)
        val top = (TableBoxOverlayView.CAMERA_GUIDE_TOP_RATIO * h).toInt().coerceIn(0, h - 1)
        val right = (TableBoxOverlayView.CAMERA_GUIDE_RIGHT_RATIO * w).toInt().coerceIn(left + 1, w)
        val bottom = (TableBoxOverlayView.CAMERA_GUIDE_BOTTOM_RATIO * h).toInt().coerceIn(top + 1, h)

        val cropped = android.graphics.Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        val croppedFile = newCacheFile()
        ImageUtils.resizeAndSaveJpeg(requireContext(), cropped, croppedFile)
        if (cropped !== bitmap) cropped.recycle()
        bitmap.recycle()
        setLoading(false)

        mainActivity().pushScanScreen(
            ScanResultFragment.newInstance(croppedFile.absolutePath, ScanMode.PACKAGED, null)
        )
    }

    companion object {
        private const val ARG_MODE = "arg_mode"

        fun newInstance(mode: ScanMode): ScanCameraFragment = ScanCameraFragment().apply {
            arguments = Bundle().apply { putString(ARG_MODE, mode.name) }
        }
    }
}
