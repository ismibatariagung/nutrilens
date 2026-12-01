package com.nutrilens.app.ui.scan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.nutrilens.app.R
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * TableBoxConfirmFragment.kt - konversi dari TableBoxConfirmActivity.kt
 * (dulu Activity terpisah). Sekarang bagian dari alur Scan yang sama
 * dengan layar lain - lihat ScanModeFragment/MainActivity.
 *
 * Layar konfirmasi posisi tabel "Informasi Nilai Gizi" untuk mode Scan
 * Kemasan. Posisi ditentukan MANUAL oleh user lewat kotak yang bisa
 * digeser/di-resize (TableBoxOverlayView), TANPA panggilan server/model
 * apa pun - murni geometri (TIDAK diubah dari versi Activity).
 */
class TableBoxConfirmFragment : Fragment() {

    private lateinit var ivPreview: ImageView
    private lateinit var tableBoxOverlay: TableBoxOverlayView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnLanjut: MaterialButton
    private lateinit var btnBatal: MaterialButton

    private lateinit var imagePath: String
    private var sourceBitmap: Bitmap? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_table_box_confirm, container, false)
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

        ivPreview = view.findViewById(R.id.ivPreview)
        tableBoxOverlay = view.findViewById(R.id.tableBoxOverlay)
        progressBar = view.findViewById(R.id.progressBar)
        btnLanjut = view.findViewById(R.id.btnLanjut)
        btnBatal = view.findViewById(R.id.btnBatal)

        val bitmap = BitmapFactory.decodeFile(imagePath)
        if (bitmap == null) {
            parentFragmentManager.popBackStack()
            return
        }
        sourceBitmap = bitmap
        ivPreview.setImageBitmap(bitmap)
        tableBoxOverlay.attachToImageView(ivPreview)
        tableBoxOverlay.editable = true
        tableBoxOverlay.setRatios(
            TableBoxOverlayView.CAMERA_GUIDE_LEFT_RATIO,
            TableBoxOverlayView.CAMERA_GUIDE_TOP_RATIO,
            TableBoxOverlayView.CAMERA_GUIDE_RIGHT_RATIO,
            TableBoxOverlayView.CAMERA_GUIDE_BOTTOM_RATIO
        )

        btnBatal.setOnClickListener { parentFragmentManager.popBackStack() }
        btnLanjut.setOnClickListener { cropAndProceed() }
    }

    private fun cropAndProceed() {
        val bitmap = sourceBitmap ?: return
        setLoading(true)

        viewLifecycleOwner.lifecycleScope.launch {
            val croppedFile = withContext(Dispatchers.Default) {
                cropToBox(bitmap)
            }
            setLoading(false)

            if (croppedFile == null) {
                Toast.makeText(requireContext(), "Gagal memotong gambar, coba lagi", Toast.LENGTH_SHORT).show()
                return@launch
            }

            (requireActivity() as MainActivity).pushScanScreen(
                ScanResultFragment.newInstance(croppedFile.absolutePath, ScanMode.PACKAGED, null)
            )
        }
    }

    /**
     * cropToBox() - potong `bitmap` (foto ASLI, bukan yang ditampilkan di
     * ImageView) sesuai rasio tepi kotak yang sudah dikonfirmasi user.
     */
    private fun cropToBox(bitmap: Bitmap): File? {
        return try {
            val w = bitmap.width
            val h = bitmap.height

            val left = (tableBoxOverlay.getLeftRatio() * w).toInt().coerceIn(0, w - 1)
            val top = (tableBoxOverlay.getTopRatio() * h).toInt().coerceIn(0, h - 1)
            val right = (tableBoxOverlay.getRightRatio() * w).toInt().coerceIn(left + 1, w)
            val bottom = (tableBoxOverlay.getBottomRatio() * h).toInt().coerceIn(top + 1, h)

            val cropped = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
            val outputFile = newCacheFile()
            ImageUtils.resizeAndSaveJpeg(requireContext(), cropped, outputFile)
            if (cropped !== bitmap) cropped.recycle()
            outputFile
        } catch (e: Exception) {
            null
        }
    }

    private fun newCacheFile(): File {
        val fileName = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(System.currentTimeMillis())
        return File(requireContext().cacheDir, "TABLECROP_${fileName}.jpg")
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

        fun newInstance(imagePath: String): TableBoxConfirmFragment = TableBoxConfirmFragment().apply {
            arguments = Bundle().apply { putString(ARG_IMAGE_PATH, imagePath) }
        }
    }
}