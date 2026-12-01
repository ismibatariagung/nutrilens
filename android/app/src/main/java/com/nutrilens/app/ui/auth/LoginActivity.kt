package com.nutrilens.app.ui.auth

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.nutrilens.app.R
import com.nutrilens.app.data.model.LoginRequest
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.network.TokenManager
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var tvError: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnMasuk: Button
    private lateinit var tokenManager: TokenManager
    private var passwordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_login)
        com.nutrilens.app.util.InsetUtils.applyNavigationBarBottomPadding(findViewById(R.id.scrollContent))

        tokenManager = TokenManager(this)

        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        tvError = findViewById(R.id.tvError)
        progressBar = findViewById(R.id.progressBar)
        btnMasuk = findViewById(R.id.btnMasuk)

        setupPasswordToggle(etPassword)

        btnMasuk.setOnClickListener { doLogin() }

        findViewById<TextView>(R.id.tvGoRegister).setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    /** Klik ikon mata di ujung kanan EditText untuk toggle tampil/sembunyi password. */
    private fun setupPasswordToggle(editText: EditText) {
        editText.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val drawableEnd = editText.compoundDrawables[2]
                if (drawableEnd != null && event.rawX >= (editText.right - drawableEnd.bounds.width() - editText.paddingEnd)) {
                    passwordVisible = !passwordVisible
                    if (passwordVisible) {
                        editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        editText.setCompoundDrawablesWithIntrinsicBounds(
                            ContextCompat.getDrawable(this, R.drawable.ic_lock), null,
                            ContextCompat.getDrawable(this, R.drawable.ic_visibility), null
                        )
                    } else {
                        editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        editText.setCompoundDrawablesWithIntrinsicBounds(
                            ContextCompat.getDrawable(this, R.drawable.ic_lock), null,
                            ContextCompat.getDrawable(this, R.drawable.ic_visibility_off), null
                        )
                    }
                    editText.setSelection(editText.text.length)
                    v.performClick()
                    return@setOnTouchListener true
                }
            }
            false
        }
    }

    private fun doLogin() {
        val email = etEmail.text.toString().trim()
        val password = etPassword.text.toString()

        if (email.isEmpty() || password.isEmpty()) {
            showError("Email dan password wajib diisi")
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            try {
                val response = ApiClient.authApi.login(LoginRequest(email, password))
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    tokenManager.saveToken(body.token)
                    tokenManager.saveUserId(body.user.id)
                    Toast.makeText(this@LoginActivity, "Login berhasil", Toast.LENGTH_SHORT).show()
                    startActivity(com.nutrilens.app.ui.main.MainActivity.newIntent(this@LoginActivity))
                    finish()
                } else {
                    showError("Email atau password salah")
                }
            } catch (e: Exception) {
                showError("Gagal terhubung ke server: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun showError(message: String) {
        tvError.text = message
        tvError.visibility = View.VISIBLE
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        btnMasuk.isEnabled = !loading
    }
}
