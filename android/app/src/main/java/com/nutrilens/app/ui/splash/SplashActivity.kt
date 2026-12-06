package com.nutrilens.app.ui.splash

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import com.nutrilens.app.R
import com.nutrilens.app.network.TokenManager
import com.nutrilens.app.ui.auth.LoginActivity
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.ui.onboarding.OnboardingActivity

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_splash)

        val tokenManager = TokenManager(this)

        Handler(Looper.getMainLooper()).postDelayed({
            val intent = when {
                tokenManager.isLoggedIn() -> MainActivity.newIntent(this)
                // Belum pernah lihat onboarding SAMA SEKALI di device ini -
                // tampilkan dulu sebelum Login. Sudah pernah (baik
                // dilewati/diselesaikan) -> langsung ke Login seperti
                // biasa, tidak diulang lagi walau belum pernah login.
                !tokenManager.hasSeenOnboarding() -> Intent(this, OnboardingActivity::class.java)
                else -> Intent(this, LoginActivity::class.java)
            }
            startActivity(intent)
            finish()
        }, 1500)
    }
}


