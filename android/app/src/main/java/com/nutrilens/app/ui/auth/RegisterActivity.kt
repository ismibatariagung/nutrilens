package com.nutrilens.app.ui.auth

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.nutrilens.app.R
import com.nutrilens.app.data.model.HealthProfileRequest
import com.nutrilens.app.data.model.RegisterRequest
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.network.TokenManager
import kotlinx.coroutines.launch
import java.util.Calendar

class RegisterActivity : AppCompatActivity() {

    private lateinit var etNama: EditText
    private lateinit var etEmail: EditText
    private lateinit var etTanggalLahir: EditText
    private lateinit var spinnerGender: Spinner
    private lateinit var etPassword: EditText
    private lateinit var etTinggiBadan: EditText
    private lateinit var etBeratBadan: EditText
    private lateinit var cbDiabetes: CheckBox
    private lateinit var cbHipertensi: CheckBox
    private lateinit var cbKolesterol: CheckBox
    private lateinit var tvError: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnDaftar: MaterialButton
    private lateinit var tokenManager: TokenManager
    private var passwordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_register)
        com.nutrilens.app.util.InsetUtils.applyNavigationBarBottomPadding(findViewById(R.id.scrollContent))

        tokenManager = TokenManager(this)

        etNama = findViewById(R.id.etNama)
        etEmail = findViewById(R.id.etEmail)
        etTanggalLahir = findViewById(R.id.etTanggalLahir)
        spinnerGender = findViewById(R.id.spinnerGender)
        etPassword = findViewById(R.id.etPassword)
        etTinggiBadan = findViewById(R.id.etTinggiBadan)
        etBeratBadan = findViewById(R.id.etBeratBadan)
        cbDiabetes = findViewById(R.id.cbDiabetes)
        cbHipertensi = findViewById(R.id.cbHipertensi)
        cbKolesterol = findViewById(R.id.cbKolesterol)
        tvError = findViewById(R.id.tvError)
        progressBar = findViewById(R.id.progressBar)
        btnDaftar = findViewById(R.id.btnDaftar)

        val genderAdapter = ArrayAdapter.createFromResource(
            this, R.array.gender_options, android.R.layout.simple_spinner_item
        )
        genderAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerGender.adapter = genderAdapter

        setupPasswordToggle(etPassword)
        etTanggalLahir.setOnClickListener { showDatePicker() }
        btnDaftar.setOnClickListener { submitRegistration() }

        findViewById<TextView>(R.id.tvGoLogin).setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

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

    private fun showDatePicker() {
        val calendar = Calendar.getInstance()
        DatePickerDialog(
            this,
            { _, year, month, day ->
                etTanggalLahir.setText(String.format("%04d-%02d-%02d", year, month + 1, day))
            },
            calendar.get(Calendar.YEAR) - 18,
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun submitRegistration() {
        val nama = etNama.text.toString().trim()
        val email = etEmail.text.toString().trim()
        val tanggalLahir = etTanggalLahir.text.toString().trim()
        val password = etPassword.text.toString()
        val tinggi = etTinggiBadan.text.toString().toDoubleOrNull()
        val berat = etBeratBadan.text.toString().toDoubleOrNull()
        val gender = when (spinnerGender.selectedItemPosition) {
            1 -> "L"
            2 -> "P"
            else -> null
        }

        if (nama.isEmpty() || email.isEmpty() || password.isEmpty()) {
            showError("Nama, email, dan password wajib diisi")
            return
        }
        if (password.length < 6) {
            showError("Password minimal 6 karakter")
            return
        }
        if (tinggi == null || berat == null) {
            showError("Tinggi dan berat badan wajib diisi dengan angka")
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            try {
                // 1. Register akun
                val registerResponse = ApiClient.authApi.register(RegisterRequest(nama, email, password))
                if (!registerResponse.isSuccessful || registerResponse.body() == null) {
                    val msg = if (registerResponse.code() == 409) "Email sudah terdaftar"
                              else "Registrasi gagal (${registerResponse.code()})"
                    showError(msg)
                    setLoading(false)
                    return@launch
                }

                val authBody = registerResponse.body()!!
                tokenManager.saveToken(authBody.token)
                tokenManager.saveUserId(authBody.user.id)

                // 2. Simpan profil kesehatan (pakai token yang baru didapat)
                val profileRequest = HealthProfileRequest(
                    height_cm = tinggi,
                    weight_kg = berat,
                    birth_date = tanggalLahir.ifEmpty { null },
                    gender = gender,
                    has_diabetes = cbDiabetes.isChecked,
                    has_hipertensi = cbHipertensi.isChecked,
                    has_kolesterol_tinggi = cbKolesterol.isChecked,
                )
                val profileResponse = ApiClient.profileApi.createProfile(profileRequest)

                if (profileResponse.isSuccessful) {
                    Toast.makeText(this@RegisterActivity, "Pendaftaran berhasil!", Toast.LENGTH_SHORT).show()
                    // TODO Phase 6: arahkan ke HomeActivity setelah dashboard dibuat
                    startActivity(Intent(this@RegisterActivity, LoginActivity::class.java))
                    finish()
                } else {
                    showError("Akun dibuat, tapi gagal menyimpan profil kesehatan (${profileResponse.code()})")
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
        btnDaftar.isEnabled = !loading
    }
}
