package com.nutrilens.app.ui.profile

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.materialswitch.MaterialSwitch
import com.nutrilens.app.R
import com.nutrilens.app.data.model.HealthProfileRequest
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.network.TokenManager
import com.nutrilens.app.ui.auth.LoginActivity
import com.nutrilens.app.util.InsetUtils
import com.nutrilens.app.util.ImageUtils
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/** ProfileFragment.kt - konversi dari ProfileActivity.kt (dulu Activity
 *  sendiri, dipindah antar-tab pakai Intent). Sekarang jadi salah satu tab
 *  di MainActivity - lihat MainActivity.kt untuk bottom nav & pergantian
 *  tab. Logout TETAP pakai startActivity(LoginActivity) - itu keluar dari
 *  konteks tab sepenuhnya (kembali ke alur otentikasi), bukan pindah tab. */
class ProfileFragment : Fragment() {

    private lateinit var ivPhoto: ShapeableImageView
    private lateinit var tvNama: TextView
    private lateinit var etTinggiBadan: EditText
    private lateinit var etBeratBadan: EditText
    private lateinit var tvUmur: TextView
    private lateinit var tvEmail: TextView
    private lateinit var switchDiabetes: MaterialSwitch
    private lateinit var switchHipertensi: MaterialSwitch
    private lateinit var switchKolesterol: MaterialSwitch
    private lateinit var tvError: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnSimpan: MaterialButton
    private lateinit var btnKeluar: MaterialButton
    private lateinit var tokenManager: TokenManager

    private var pendingPhotoBase64: String? = null
    private var currentDisplayedPhotoBase64: String? = null
    private var birthDate: String? = null

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val bitmap = ImageUtils.loadBitmapFromUri(requireContext(), uri) ?: run {
            Toast.makeText(requireContext(), "Gagal membuka gambar", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        ivPhoto.setImageBitmap(bitmap)
        pendingPhotoBase64 = encodeThumbnail(bitmap)
        currentDisplayedPhotoBase64 = pendingPhotoBase64
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_profile, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tokenManager = TokenManager(requireContext())

        InsetUtils.applyStatusBarTopPadding(view.findViewById(R.id.headerContainer))
        // WAJIB - lihat catatan panjang di InsetUtils.applyImeAndNavigationBarBottomPadding().
        // Layar ini punya EditText (Tinggi/Berat Badan) yang bisa ketutup
        // keyboard tanpa ini - sama seperti Login/Register/hasil Scan.
        InsetUtils.applyImeAndNavigationBarBottomPadding(view.findViewById(R.id.scrollContent))

        ivPhoto = view.findViewById(R.id.ivPhoto)
        tvNama = view.findViewById(R.id.tvNama)
        etTinggiBadan = view.findViewById(R.id.etTinggiBadan)
        etBeratBadan = view.findViewById(R.id.etBeratBadan)
        tvUmur = view.findViewById(R.id.tvUmur)
        tvEmail = view.findViewById(R.id.tvEmail)
        switchDiabetes = view.findViewById(R.id.switchDiabetes)
        switchHipertensi = view.findViewById(R.id.switchHipertensi)
        switchKolesterol = view.findViewById(R.id.switchKolesterol)
        tvError = view.findViewById(R.id.tvError)
        progressBar = view.findViewById(R.id.progressBar)
        btnSimpan = view.findViewById(R.id.btnSimpan)
        btnKeluar = view.findViewById(R.id.btnKeluar)

        view.findViewById<View>(R.id.btnEditPhoto).setOnClickListener {
            pickPhotoLauncher.launch("image/*")
        }
        ivPhoto.setOnClickListener {
            com.nutrilens.app.ui.common.ImageViewerActivity.open(requireContext(), currentDisplayedPhotoBase64)
        }
        btnSimpan.setOnClickListener { saveProfile() }
        btnKeluar.setOnClickListener { logout() }

        loadProfile()
    }

    /** onHiddenChanged() - dipanggil MainActivity lewat hide()/show() saat
     *  pindah tab (BUKAN Intent/Activity baru, lihat catatan di MainActivity.kt).
     *  hide()/show() TIDAK memicu onResume()/onPause() Fragment (Fragment
     *  tetap RESUMED selama Activity-nya resumed) - jadi tanpa ini, profil
     *  yang baru disimpan di tab lain (atau di sesi sebelumnya) tidak akan
     *  ke-refresh cuma dengan pindah balik ke tab Profile, harus keluar-masuk
     *  Activity (mis. lewat tombol Scan) dulu baru kelihatan. hidden==false
     *  berarti tab ini BARU SAJA jadi terlihat lagi - refresh dari server
     *  di sini. Tidak terpicu saat fragment PERTAMA KALI dibuat/ditampilkan
     *  (sudah ditangani loadProfile() di onViewCreated di atas). */
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && view != null) {
            loadProfile()
        }
    }

    private fun loadProfile() {
        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.profileApi.getProfile()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    tvNama.text = body.name
                    tvEmail.text = body.email

                    val photoBitmap = decodeThumbnail(body.photo_base64)
                    if (photoBitmap != null) {
                        ivPhoto.setImageBitmap(photoBitmap)
                        currentDisplayedPhotoBase64 = body.photo_base64
                    }

                    body.health_profile?.let { hp ->
                        etTinggiBadan.setText(hp.height_cm?.let { formatNum(it) } ?: "")
                        etBeratBadan.setText(hp.weight_kg?.let { formatNum(it) } ?: "")
                        switchDiabetes.isChecked = hp.has_diabetes
                        switchHipertensi.isChecked = hp.has_hipertensi
                        switchKolesterol.isChecked = hp.has_kolesterol_tinggi
                        birthDate = hp.birth_date
                        tvUmur.text = calculateAge(hp.birth_date)?.toString() ?: "-"
                    }
                } else if (response.code() == 401) {
                    handleUnauthorized()
                } else {
                    showError("Gagal memuat profil (${response.code()})")
                }
            } catch (e: Exception) {
                showError("Gagal terhubung ke server: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun calculateAge(birthDateStr: String?): Int? {
        if (birthDateStr.isNullOrEmpty()) return null
        return try {
            val birth = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(birthDateStr)
            val diffMillis = System.currentTimeMillis() - birth!!.time
            (TimeUnit.MILLISECONDS.toDays(diffMillis) / 365).toInt()
        } catch (_: Exception) {
            null
        }
    }

    private fun saveProfile() {
        val tinggi = etTinggiBadan.text.toString().toDoubleOrNull()
        val berat = etBeratBadan.text.toString().toDoubleOrNull()

        val request = HealthProfileRequest(
            height_cm = tinggi,
            weight_kg = berat,
            has_diabetes = switchDiabetes.isChecked,
            has_hipertensi = switchHipertensi.isChecked,
            has_kolesterol_tinggi = switchKolesterol.isChecked,
            photo_base64 = pendingPhotoBase64
        )

        setLoading(true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.profileApi.updateProfile(request)
                if (response.isSuccessful) {
                    Toast.makeText(requireContext(), "Perubahan disimpan", Toast.LENGTH_SHORT).show()
                    pendingPhotoBase64 = null
                    // Batas harian (Gula/Garam/Lemak) di Home dihitung dari
                    // riwayat diabetes/hipertensi/kolesterol di sini - paksa
                    // Home muat ulang supaya batas terbaru langsung terlihat
                    // tanpa harus pindah tab dulu.
                    (requireActivity() as com.nutrilens.app.ui.main.MainActivity).refreshHomeDashboard()
                } else if (response.code() == 401) {
                    handleUnauthorized()
                } else {
                    showError("Gagal menyimpan (${response.code()})")
                }
            } catch (e: Exception) {
                showError("Gagal terhubung ke server: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun encodeThumbnail(bitmap: Bitmap): String {
        // Foto profil sekarang bisa dibuka full-screen + di-zoom
        // (ImageViewerActivity) - 1200px cukup tajam untuk itu, masih ringan
        // untuk disimpan sebagai base64 di database.
        val maxDim = 1200
        val longest = maxOf(bitmap.width, bitmap.height)
        val resized = if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
        } else {
            bitmap
        }
        val stream = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private fun decodeThumbnail(base64: String?): Bitmap? {
        if (base64.isNullOrEmpty()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun formatNum(value: Double): String {
        return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }

    private fun logout() {
        tokenManager.clear()
        startActivity(Intent(requireContext(), LoginActivity::class.java))
        requireActivity().finish()
    }

    private fun handleUnauthorized() {
        Toast.makeText(requireContext(), "Sesi berakhir, silakan login kembali", Toast.LENGTH_SHORT).show()
        logout()
    }

    private fun showError(message: String) {
        tvError.text = message
        tvError.visibility = View.VISIBLE
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        btnSimpan.isEnabled = !loading
    }
}