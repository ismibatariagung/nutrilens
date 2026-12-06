package com.nutrilens.app.ui.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.nutrilens.app.R
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * PlateConfirmFragment.kt - konversi dari PlateConfirmActivity.kt (dulu
 * Activity terpisah). Sekarang bagian dari alur Scan yang sama dengan
 * layar lain - lihat ScanModeFragment/MainActivity.
 *
 * Layar konfirmasi posisi wadah (BULAT atau PERSEGI PANJANG - lihat
 * ContainerShape) untuk foto mode Scan Makanan Non-Kemasan dari GALERI.
 * (Foto dari KAMERA tidak lewat sini lagi - lihat ScanCameraFragment.)
 *
 * Alurnya (TIDAK diubah dari versi Activity):
 * 1. Tampilkan foto + overlay sesuai bentuk yang dipilih user di
 *    ScanCameraFragment (ARG_CONTAINER_SHAPE).
 *    - BULAT: panggil /api/detect-plate untuk posisi AWAL lingkaran.
 *    - PERSEGI PANJANG: langsung posisi kotak default di tengah.
 * 2. User geser & resize overlay sampai pas menutupi wadah.
 * 3. Tekan "Lanjut" -> foto DI-CROP sesuai overlay final, hasil crop
 *    diteruskan ke ScanResultFragment.
 */
class PlateConfirmFragment : Fragment() {

    private lateinit var ivPreview: ImageView
    private lateinit var plateOverlay: PlateOverlayView
    private lateinit var rectOverlay: TableBoxOverlayView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvLoadingHint: TextView
    private lateinit var btnLanjut: MaterialButton
    private lateinit var btnBatal: MaterialButton

    private lateinit var imagePath: String
    private lateinit var containerShape: ContainerShape
    private var sourceBitmap: Bitmap? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_plate_confirm, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Nav bar disembunyikan selama layar konfirmasi ini juga (sama
        // seperti ScanCameraFragment) - lihat catatan lengkap di
        // ScanCameraFragment.onViewCreated(). Dikembalikan lagi di
        // onDestroyView().
        (requireActivity() as MainActivity).setBottomNavVisible(false)
        // WAJIB DI SINI (sama seperti ScanCameraFragment) - bottomNavRoot
        // yang biasanya menyediakan ruang aman dari navigation bar sistem
        // SENGAJA disembunyikan khusus di layar ini (baris di atas), jadi
        // tombol Batal/Lanjut di bagian bawah kehilangan "bantalan" itu -
        // tanpa ini, tombolnya bisa ketutup navigation bar 3-tombol klasik.
        com.nutrilens.app.util.InsetUtils.applyNavigationBarBottomPadding(view)

        val path = arguments?.getString(ARG_IMAGE_PATH)
        if (path == null) {
            parentFragmentManager.popBackStack()
            return
        }
        imagePath = path
        containerShape = ContainerShape.valueOf(
            arguments?.getString(ARG_CONTAINER_SHAPE) ?: ContainerShape.ROUND.name
        )

        ivPreview = view.findViewById(R.id.ivPreview)
        plateOverlay = view.findViewById(R.id.plateOverlay)
        rectOverlay = view.findViewById(R.id.rectOverlay)
        progressBar = view.findViewById(R.id.progressBar)
        tvLoadingHint = view.findViewById(R.id.tvLoadingHint)
        btnLanjut = view.findViewById(R.id.btnLanjut)
        btnBatal = view.findViewById(R.id.btnBatal)

        val bitmap = BitmapFactory.decodeFile(imagePath)
        if (bitmap == null) {
            parentFragmentManager.popBackStack()
            return
        }
        sourceBitmap = bitmap
        ivPreview.setImageBitmap(bitmap)
        plateOverlay.attachToImageView(ivPreview)
        rectOverlay.attachToImageView(ivPreview)

        btnBatal.setOnClickListener { parentFragmentManager.popBackStack() }
        btnLanjut.setOnClickListener { cropAndProceed() }

        when (containerShape) {
            ContainerShape.ROUND -> {
                view.findViewById<TextView>(R.id.tvInstruksi).text = "Sesuaikan lingkaran agar pas menutupi tepi piring"
                plateOverlay.visibility = View.VISIBLE
                rectOverlay.visibility = View.GONE
                loadInitialPlateGuess()
            }
            ContainerShape.RECTANGULAR -> {
                view.findViewById<TextView>(R.id.tvInstruksi).text = "Sesuaikan kotak agar pas menutupi tepi wadah"
                plateOverlay.visibility = View.GONE
                rectOverlay.visibility = View.VISIBLE
                rectOverlay.editable = true
                rectOverlay.setRatios(
                    TableBoxOverlayView.PLATE_RECT_GUIDE_LEFT_RATIO,
                    TableBoxOverlayView.PLATE_RECT_GUIDE_TOP_RATIO,
                    TableBoxOverlayView.PLATE_RECT_GUIDE_RIGHT_RATIO,
                    TableBoxOverlayView.PLATE_RECT_GUIDE_BOTTOM_RATIO
                )
                // Tidak ada endpoint server untuk auto-deteksi wadah persegi
                // panjang - langsung siap dipakai, tidak ada loading.
                tvLoadingHint.visibility = View.GONE
                btnLanjut.isEnabled = true
            }
        }
    }

    /** loadInitialPlateGuess() - KHUSUS bentuk BULAT, TIDAK DIUBAH dari versi sebelumnya. */
    private fun loadInitialPlateGuess() {
        progressBar.visibility = View.VISIBLE
        plateOverlay.editable = false
        btnLanjut.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            var centerX = PlateOverlayView.CAMERA_GUIDE_CENTER_X_RATIO
            var centerY = PlateOverlayView.CAMERA_GUIDE_CENTER_Y_RATIO
            var radius = PlateOverlayView.CAMERA_GUIDE_RADIUS_RATIO

            try {
                val file = File(imagePath)
                val requestFile = file.asRequestBody("image/jpeg".toMediaTypeOrNull())
                val imagePart = MultipartBody.Part.createFormData("image", file.name, requestFile)
                val response = ApiClient.nonPackagedApi.detectPlate(imagePart)
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    centerX = body.center_x_ratio.toFloat()
                    centerY = body.center_y_ratio.toFloat()
                    radius = body.radius_ratio.toFloat()
                }
                // Kalau gagal, tetap pakai nilai default di atas - overlay
                // tetap muncul & bisa disesuaikan manual.
            } catch (_: Exception) {
                // idem - fallback ke default
            }

            plateOverlay.setRatios(centerX, centerY, radius)
            plateOverlay.editable = true
            progressBar.visibility = View.GONE
            tvLoadingHint.visibility = View.GONE
            btnLanjut.isEnabled = true
        }
    }

    private fun cropAndProceed() {
        val bitmap = sourceBitmap ?: return
        setLoading(true)

        viewLifecycleOwner.lifecycleScope.launch {
            val croppedFile = withContext(Dispatchers.Default) {
                when (containerShape) {
                    ContainerShape.ROUND -> cropToBoundingSquareOfCircle(bitmap)
                    ContainerShape.RECTANGULAR -> cropToRect(bitmap)
                }
            }
            setLoading(false)

            if (croppedFile == null) {
                Toast.makeText(requireContext(), "Gagal memotong gambar, coba lagi", Toast.LENGTH_SHORT).show()
                return@launch
            }

            (requireActivity() as MainActivity).pushScanScreen(
                ScanResultFragment.newInstance(croppedFile.absolutePath, ScanMode.NON_PACKAGED, containerShape)
            )
        }
    }

    /**
     * cropToBoundingSquareOfCircle() - potong `bitmap` sesuai BUJUR SANGKAR
     * pembatas lingkaran overlay yang dikonfirmasi user.
     */
    private fun cropToBoundingSquareOfCircle(bitmap: Bitmap): File? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            val cx = plateOverlay.getCenterXRatio() * w
            val cy = plateOverlay.getCenterYRatio() * h
            val r = plateOverlay.getRadiusRatio() * minOf(w, h)

            val left = (cx - r).toInt().coerceIn(0, w - 1)
            val top = (cy - r).toInt().coerceIn(0, h - 1)
            val right = (cx + r).toInt().coerceIn(left + 1, w)
            val bottom = (cy + r).toInt().coerceIn(top + 1, h)

            saveCropped(bitmap, left, top, right, bottom)
        } catch (e: Exception) {
            null
        }
    }

    /** cropToRect() - potong `bitmap` langsung sesuai rasio tepi kotak overlay (bentuk PERSEGI PANJANG). */
    private fun cropToRect(bitmap: Bitmap): File? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            val left = (rectOverlay.getLeftRatio() * w).toInt().coerceIn(0, w - 1)
            val top = (rectOverlay.getTopRatio() * h).toInt().coerceIn(0, h - 1)
            val right = (rectOverlay.getRightRatio() * w).toInt().coerceIn(left + 1, w)
            val bottom = (rectOverlay.getBottomRatio() * h).toInt().coerceIn(top + 1, h)

            saveCropped(bitmap, left, top, right, bottom)
        } catch (e: Exception) {
            null
        }
    }

    private fun saveCropped(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int): File {
        val cropped = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        val outputFile = newCacheFile()
        ImageUtils.resizeAndSaveJpeg(requireContext(), cropped, outputFile)
        if (cropped !== bitmap) cropped.recycle()
        return outputFile
    }

    private fun newCacheFile(): File {
        val fileName = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(System.currentTimeMillis())
        return File(requireContext().cacheDir, "PLATECROP_${fileName}.jpg")
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        btnLanjut.isEnabled = !loading
        btnBatal.isEnabled = !loading
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // TIDAK mengembalikan nav bar di sini lagi - lihat catatan
        // panjang di ScanCameraFragment (bekas onDestroyView, sekarang
        // dihapus) soal kenapa. Nav dipaksa tampil lagi terpusat di
        // MainActivity.clearScanFlowBackStack().
        sourceBitmap?.recycle()
        sourceBitmap = null
    }

    companion object {
        private const val ARG_IMAGE_PATH = "arg_image_path"
        private const val ARG_CONTAINER_SHAPE = "arg_container_shape"

        fun newInstance(imagePath: String, containerShape: ContainerShape): PlateConfirmFragment =
            PlateConfirmFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_IMAGE_PATH, imagePath)
                    putString(ARG_CONTAINER_SHAPE, containerShape.name)
                }
            }
    }
}