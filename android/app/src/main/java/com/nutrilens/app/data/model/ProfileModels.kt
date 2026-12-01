package com.nutrilens.app.data.model

data class HealthProfileRequest(
    val height_cm: Double? = null,
    val weight_kg: Double? = null,
    val birth_date: String? = null,
    val gender: String? = null,
    val has_diabetes: Boolean? = null,
    val has_hipertensi: Boolean? = null,
    val has_kolesterol_tinggi: Boolean? = null,
    val has_penyakit_jantung: Boolean? = null,
    val photo_base64: String? = null
)

data class HealthProfileDto(
    val height_cm: Double?,
    val weight_kg: Double?,
    val birth_date: String?,
    val gender: String?,
    val has_diabetes: Boolean,
    val has_hipertensi: Boolean,
    val has_kolesterol_tinggi: Boolean,
    val has_penyakit_jantung: Boolean
)

data class ProfileResponse(
    val id: Int,
    val name: String,
    val email: String,
    val photo_base64: String?,
    val created_at: String?,
    val health_profile: HealthProfileDto?
)

data class ProfileUpdateResponse(
    val message: String,
    val health_profile: HealthProfileDto
)
