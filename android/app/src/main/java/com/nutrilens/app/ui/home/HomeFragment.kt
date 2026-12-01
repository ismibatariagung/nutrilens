package com.nutrilens.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.nutrilens.app.R
import com.nutrilens.app.data.model.FoodDiaryEntryDto
import com.nutrilens.app.data.model.DashboardResponse
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.util.InsetUtils
import com.nutrilens.app.util.LocalCache
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.round

/** HomeFragment.kt - konversi dari HomeActivity.kt (dulu Activity sendiri,
 *  dipindah antar-tab pakai Intent). Sekarang jadi salah satu tab di
 *  MainActivity - lihat MainActivity.kt untuk bottom nav & pergantian tab. */
class HomeFragment : Fragment() {

    private lateinit var tvGreetingName: TextView
    private lateinit var tvGreetingDate: TextView
    private lateinit var progressGula: CircularProgressIndicator
    private lateinit var progressGaram: CircularProgressIndicator
    private lateinit var progressLemak: CircularProgressIndicator
    private lateinit var tvPercentGula: TextView
    private lateinit var tvPercentGaram: TextView
    private lateinit var tvPercentLemak: TextView
    private lateinit var tvFractionGula: TextView
    private lateinit var tvFractionGaram: TextView
    private lateinit var tvFractionLemak: TextView
    private lateinit var tvBanner: TextView
    private lateinit var tvOfflineIndicator: TextView
    private lateinit var llFoodDiaryList: LinearLayout
    private lateinit var tvEmptyDiary: TextView
    private lateinit var navProfileAvatar: ShapeableImageView

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_home, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvGreetingName = view.findViewById(R.id.tvGreetingName)
        tvGreetingDate = view.findViewById(R.id.tvGreetingDate)
        progressGula = view.findViewById(R.id.progressGula)
        progressGaram = view.findViewById(R.id.progressGaram)
        progressLemak = view.findViewById(R.id.progressLemak)
        tvPercentGula = view.findViewById(R.id.tvPercentGula)
        tvPercentGaram = view.findViewById(R.id.tvPercentGaram)
        tvPercentLemak = view.findViewById(R.id.tvPercentLemak)
        tvFractionGula = view.findViewById(R.id.tvFractionGula)
        tvFractionGaram = view.findViewById(R.id.tvFractionGaram)
        tvFractionLemak = view.findViewById(R.id.tvFractionLemak)
        tvBanner = view.findViewById(R.id.tvBanner)
        tvOfflineIndicator = view.findViewById(R.id.tvOfflineIndicator)
        llFoodDiaryList = view.findViewById(R.id.llFoodDiaryList)
        tvEmptyDiary = view.findViewById(R.id.tvEmptyDiary)
        navProfileAvatar = view.findViewById(R.id.navProfileAvatar)

        tvGreetingDate.text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("id", "ID")).format(Date())

        InsetUtils.applyStatusBarTopPadding(view.findViewById(R.id.headerContainer))

        // Navigasi ke tab lain lewat MainActivity (bukan startActivity) -
        // avatar profil & "Lihat Semua" bukan bagian dari bottom nav bersama,
        // jadi tetap perlu di-wire di sini.
        navProfileAvatar.setOnClickListener {
            (activity as? MainActivity)?.switchToTab(MainActivity.Tab.PROFILE)
        }
        view.findViewById<View>(R.id.tvLihatSemua).setOnClickListener {
            (activity as? MainActivity)?.switchToTab(MainActivity.Tab.HISTORY)
        }

        loadDashboard()
    }

    override fun onResume() {
        super.onResume()
        // onResume() Fragment ini ikut terpicu SETIAP KALI MainActivity
        // (satu-satunya Activity di app ini) resume - bukan cuma pas balik
        // ke tab Home. Ini termasuk kasus balik dari layar sistem terpisah
        // (mis. gallery picker saat mode NON_PACKAGED/PACKAGED di alur
        // Scan memilih dari galeri), padahal saat itu yang sedang tampil
        // di layar adalah ScanCameraFragment/dst, BUKAN Home. Tanpa guard
        // ini, loadDashboard() bisa memunculkan popup "Batas Harian
        // Terlampaui" walau Home tidak sedang kelihatan sama sekali.
        //
        // isHidden -> Home sedang di-hide karena tab lain aktif (kasus ini
        // ditangani onHiddenChanged() di bawah, bukan di sini).
        // isScanFlowActive() -> alur Scan sedang menumpuk di atas Home
        // lewat scanContainer terpisah (lihat MainActivity) - Home masih
        // "shown" secara teknis tapi tidak kelihatan oleh user.
        if (isHidden) return
        if ((activity as? MainActivity)?.isScanFlowActive() == true) return
        setupProfileData()
        loadDashboard()
    }

    /** onHiddenChanged() - lihat catatan lengkap di ProfileFragment.kt.
     *  hide()/show() pindah tab TIDAK memicu onResume(), jadi tanpa ini,
     *  dashboard (termasuk batas harian yang dihitung dari profil kesehatan)
     *  tidak ke-refresh cuma dengan balik ke tab Home - baru muncul kalau
     *  sempat keluar-masuk Activity dulu (mis. lewat tombol Scan). */
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && view != null) {
            setupProfileData()
            loadDashboard()
        }
    }

    /** refreshDashboard() - dipanggil MANUAL dari luar (lihat
     *  MainActivity.exitScanFlowToTab()) untuk kasus di mana user selesai
     *  scan dari tab Home itu sendiri. Alur Scan TIDAK pernah meng-hide
     *  HomeFragment ini (dia jalan di scanContainer terpisah, lihat catatan
     *  di MainActivity), jadi kalau tab tujuan balik == tab tempat mulai
     *  scan, showTab() di MainActivity skip (tidak ada hide/show yang
     *  terjadi) dan onHiddenChanged() di atas TIDAK terpicu - dashboard
     *  jadi nyangkut data lama sampai user sempat pindah tab lain dulu.
     *  Method ini jadi jalur refresh eksplisit untuk menutup celah itu. */
    fun refreshDashboard() {
        if (view == null) return
        setupProfileData()
        loadDashboard()
    }

    private fun setupProfileData() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.profileApi.getProfile()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    LocalCache.saveProfile(requireContext(), body)
                    renderProfile(body.name, body.photo_base64)
                } else {
                    renderProfileFromCacheOrFallback()
                }
            } catch (_: Exception) {
                renderProfileFromCacheOrFallback()
            }
        }
    }

    private fun renderProfileFromCacheOrFallback() {
        val cached = LocalCache.loadProfile(requireContext())
        if (cached != null) {
            renderProfile(cached.name, cached.photo_base64)
        } else {
            tvGreetingName.text = "-"
        }
    }

    private fun renderProfile(name: String, photoBase64: String?) {
        tvGreetingName.text = name
        val photoBitmap = decodeThumbnail(photoBase64)
        if (photoBitmap != null) {
            navProfileAvatar.setImageBitmap(photoBitmap)
        }
    }

    private fun loadDashboard() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.dashboardApi.getDashboard()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    LocalCache.saveDashboard(requireContext(), body)
                    tvOfflineIndicator.visibility = View.GONE
                    renderDashboard(body)
                } else {
                    showCachedDashboardOrError("Gagal memuat dashboard (${response.code()})")
                }
            } catch (e: Exception) {
                android.util.Log.e("HomeFragment", "loadDashboard gagal", e)
                showCachedDashboardOrError("Gagal terhubung ke server: ${e.message}")
            }
        }
    }

    /** Dipanggil kalau request dashboard live gagal (server down / offline).
     * Kalau ada data tersimpan dari kunjungan sebelumnya, tampilkan itu +
     * indikator offline. Kalau belum pernah ada data tersimpan sama sekali
     * (mis. baru install, belum pernah online), baru tampilkan pesan error. */
    private fun showCachedDashboardOrError(errorMessage: String) {
        val cached = LocalCache.loadDashboard(requireContext())
        if (cached != null) {
            tvOfflineIndicator.visibility = View.VISIBLE
            renderDashboard(cached)
        } else {
            Toast.makeText(requireContext(), errorMessage, Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderDashboard(body: DashboardResponse) {
        setCircle(
            progressGula, tvPercentGula, tvFractionGula,
            body.percentage.gula_g, body.consumed_today.gula_g, body.daily_limit.gula_g
        )
        setCircle(
            progressGaram, tvPercentGaram, tvFractionGaram,
            body.percentage.garam_g, body.consumed_today.garam_g, body.daily_limit.garam_g
        )
        setCircle(
            progressLemak, tvPercentLemak, tvFractionLemak,
            body.percentage.lemak_g, body.consumed_today.lemak_g, body.daily_limit.lemak_g
        )

        if (body.banner != null) {
            tvBanner.text = body.banner.message
            tvBanner.setBackgroundResource(
                if (body.banner.worst_tier == "melebihi") R.drawable.bg_panel_red else R.drawable.bg_panel_yellow
            )
            // Popup peringatan HANYA untuk tier "melebihi" (sudah melewati
            // batas harian, mis. garam berlebih) - bukan untuk "mendekati".
            // Sengaja dipanggil di sini (dalam renderDashboard, dipicu dari
            // onResume MAUPUN onHiddenChanged) supaya muncul SETIAP KALI
            // user balik ke tab Home selama kondisinya masih melebihi
            // batas, sesuai permintaan.
            if (body.banner.worst_tier == "melebihi") {
                showLimitExceededDialog(body.banner.message)
            }
        } else {
            tvBanner.text = "Status GGL: Aman. Konsumsi gula, garam, dan lemak anda hari ini masih dalam batas aman."
            tvBanner.setBackgroundResource(R.drawable.bg_panel_green)
        }
        tvBanner.visibility = View.VISIBLE

        renderFoodDiaryList(body.food_diary_today)
    }

    /** Dialog blocking sekali tampil per pemanggilan renderDashboard() (yaitu
     *  setiap kali Home di-resume) - BUKAN cuma sekali per hari/sesi, sesuai
     *  keputusan produk supaya user selalu diingatkan tiap kembali ke Home
     *  selama batas harian masih terlampaui. !isAdded/context==null dicek
     *  (pengganti isFinishing/isDestroyed milik Activity) supaya tidak
     *  crash kalau respons datang setelah Fragment ini sudah tidak
     *  ter-attach lagi (mis. user buru-buru pindah tab sebelum request
     *  selesai). */
    private fun showLimitExceededDialog(message: String) {
        if (!isAdded || context == null) return
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("Peringatan Batas Harian")
            .setMessage(message)
            .setPositiveButton("Mengerti", null)
            .setCancelable(true)
            .create()
        dialog.show()

        dialog.window?.setBackgroundDrawableResource(R.drawable.bg_panel_red)
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            ?.setTextColor(ContextCompat.getColor(requireContext(), R.color.merah_error))
    }

    /** Warna berdasarkan persentase konsumsi - BUKAN untuk membedakan jenis nutrisi. */
    private fun colorForPercent(percent: Double): Int {
        val colorRes = when {
            percent >= 100.0 -> R.color.grade_d   // merah - sudah melebihi batas
            percent >= 60.0 -> R.color.grade_c    // oranye - mendekati batas
            else -> R.color.hijau_muda            // hijau - masih aman
        }
        return ContextCompat.getColor(requireContext(), colorRes)
    }

    private fun setCircle(
        progress: CircularProgressIndicator,
        tvPercent: TextView,
        tvFraction: TextView,
        percent: Double,
        consumed: Double,
        limit: Double
    ) {
        val clamped = min(100, round(percent).toInt())
        progress.setIndicatorColor(colorForPercent(percent))
        progress.setProgressCompat(clamped, true)
        tvPercent.text = "${round(percent).toInt()}%"
        tvFraction.text = "${formatNum(consumed)}/${formatNum(limit)} g"
    }

    private fun formatNum(value: Double): String {
        val rounded = round(value * 10) / 10.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }

    private fun renderFoodDiaryList(entries: List<FoodDiaryEntryDto>) {
        llFoodDiaryList.removeAllViews()

        if (entries.isEmpty()) {
            tvEmptyDiary.visibility = View.VISIBLE
            return
        }
        tvEmptyDiary.visibility = View.GONE

        for (entry in entries) {
            llFoodDiaryList.addView(
                com.nutrilens.app.util.FoodDiaryCardBuilder.buildRow(requireContext(), entry) { clickedEntry ->
                    startActivity(
                        com.nutrilens.app.ui.history.FoodDiaryDetailActivity.newIntent(requireContext(), clickedEntry)
                    )
                }
            )
        }
    }

    private fun decodeThumbnail(base64: String?): android.graphics.Bitmap? {
        if (base64.isNullOrEmpty()) return null
        return try {
            val bytes = android.util.Base64.decode(base64, android.util.Base64.NO_WRAP)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
