package com.nutrilens.app.ui.onboarding

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.nutrilens.app.R
import com.nutrilens.app.network.TokenManager
import com.nutrilens.app.ui.auth.LoginActivity

/**
 * OnboardingActivity.kt - alur perkenalan 3 halaman, ditampilkan SATU KALI
 * sebelum Login (lihat SplashActivity.kt & TokenManager.hasSeenOnboarding()/
 * setOnboardingSeen()) - setelah pernah dilewati/diselesaikan sekali, tidak
 * akan muncul lagi di device yang sama, walau logout sekalipun.
 *
 * Desain (panel hijau membulat di bawah + ilustrasi putih di atas, dots
 * 3 titik dengan warna beda aktif/nonaktif) mengikuti referensi yang
 * diberikan - lihat activity_onboarding.xml.
 *
 * Sengaja TIDAK pakai ViewPager2 (belum ada dependency-nya di project ini)
 * - satu layout (activity_onboarding.xml) dipakai ulang untuk ketiga
 *   halaman, kontennya diganti manual lewat renderPage() saat tombol
 *   Next/Skip ditekan. Cukup untuk 3 halaman statis begini; kalau nanti
 *   mau swipe antar halaman, ViewPager2 baru perlu ditambahkan.
 *
 * GANTI GAMBAR: tiap Page di bawah punya `iconRes` (placeholder ikon,
 * ditampilkan besar di area putih atas). Ganti `iconRes` dengan drawable
 * ilustrasi asli begitu sudah siap - tidak perlu ubah apa pun di layout XML.
 */
class OnboardingActivity : AppCompatActivity() {

    private data class Page(
        val iconRes: Int,
        val title: String,
        val description: String
    )

    private val pages = listOf(
        Page(
            iconRes = R.drawable.onboarding1,
            title = "Scan Kemasan & Non Kemasan",
            description = "Foto label kemasan atau makanan di piring, NutriLens langsung menghitung kandungan Gula, Garam, dan Lemaknya."
        ),
        Page(
            iconRes = R.drawable.onboarding2,
            title = "Dapatkan Batasan GGL Personal",
            description = "Gunakan hasil pemeriksaan untuk mendapatkan batas konsumsi Gula, Garam, dan Lemak yang lebih sesuai dengan kondisi Anda."
        ),
        Page(
            iconRes = R.drawable.onboarding3,
            title = "Pantau Kondisi GGL",
            description = "Pantau konsumsi Gula, Garam, dan Lemak harian melalui pencatatan dan progres konsumsi yang sederhana."
        )
    )

    private var currentPage = 0

    private lateinit var ivIllustration: ImageView
    private lateinit var tvTitle: TextView
    private lateinit var tvDescription: TextView
    private lateinit var dot1: View
    private lateinit var dot2: View
    private lateinit var dot3: View
    private lateinit var btnNext: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_onboarding)
        com.nutrilens.app.util.InsetUtils.applyNavigationBarBottomPadding(findViewById(R.id.bottomPanel))

        ivIllustration = findViewById(R.id.ivIllustration)
        tvTitle = findViewById(R.id.tvTitle)
        tvDescription = findViewById(R.id.tvDescription)
        dot1 = findViewById(R.id.dot1)
        dot2 = findViewById(R.id.dot2)
        dot3 = findViewById(R.id.dot3)
        btnNext = findViewById(R.id.btnNext)

        findViewById<View>(R.id.btnSkip).setOnClickListener { finishOnboarding() }
        btnNext.setOnClickListener {
            if (currentPage == pages.lastIndex) {
                finishOnboarding()
            } else {
                currentPage++
                renderPage()
            }
        }

        renderPage()
    }

    private fun renderPage() {
        val page = pages[currentPage]

        ivIllustration.setImageResource(page.iconRes)
        tvTitle.text = page.title
        tvDescription.text = page.description

        renderDots()

        // Tombol terakhir TETAP "Next" (bukan "Mulai"/"Selesai") mengikuti
        // referensi - halaman terakhir tetap punya Next & Skip, keduanya
        // sama-sama menyelesaikan onboarding (lihat finishOnboarding()).
        btnNext.text = "Next"
    }

    private fun renderDots() {
        val dots = listOf(dot1, dot2, dot3)
        dots.forEachIndexed { index, dot ->
            dot.setBackgroundResource(
                if (index == currentPage) R.drawable.dot_onboarding_active else R.drawable.dot_onboarding_inactive
            )
        }
    }

    /** finishOnboarding() - dipanggil dari "Skip" (halaman manapun) ATAU
     *  "Next" di halaman terakhir - keduanya sama-sama menandai onboarding
     *  sudah pernah dilihat, lalu lanjut ke Login. */
    private fun finishOnboarding() {
        TokenManager(this).setOnboardingSeen()
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }
}
