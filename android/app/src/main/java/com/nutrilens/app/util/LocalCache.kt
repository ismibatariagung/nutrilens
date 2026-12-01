package com.nutrilens.app.util

import android.content.Context
import com.google.gson.Gson
import com.nutrilens.app.data.model.DashboardResponse
import com.nutrilens.app.data.model.ProfileResponse

/**
 * Cache lokal sederhana (SharedPreferences + JSON via Gson) untuk data yang
 * perlu tetap tampil walau server sedang tidak terjangkau. Dipakai untuk
 * dashboard Home (ringkasan GGL hari ini + daftar food diary hari ini) dan
 * data profil (nama + foto) yang tampil di header Home.
 *
 * BUKAN pengganti sinkronisasi offline penuh - menambah food diary baru,
 * riwayat lengkap (History), dan fitur lain tetap butuh koneksi ke server.
 * Ini murni supaya layar yang PALING SERING dilihat begitu app dibuka
 * (Home) tidak kosong/blank saat user offline, dengan menampilkan data
 * terakhir yang berhasil diambil sebelumnya.
 */
object LocalCache {
    private const val PREF_NAME = "nutrilens_local_cache"
    private const val KEY_DASHBOARD = "dashboard_json"
    private const val KEY_PROFILE = "profile_json"

    private val gson = Gson()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun saveDashboard(context: Context, response: DashboardResponse) {
        prefs(context).edit()
            .putString(KEY_DASHBOARD, gson.toJson(response))
            .apply()
    }

    /** Return null kalau belum pernah ada data tersimpan, ATAU data yang
     * tersimpan rusak/formatnya berubah (mis. setelah update app) - caller
     * harus siap menangani null sebagai "tidak ada cache", bukan crash. */
    fun loadDashboard(context: Context): DashboardResponse? {
        val json = prefs(context).getString(KEY_DASHBOARD, null) ?: return null
        return try {
            gson.fromJson(json, DashboardResponse::class.java)
        } catch (_: Exception) {
            null
        }
    }

    fun saveProfile(context: Context, response: ProfileResponse) {
        prefs(context).edit()
            .putString(KEY_PROFILE, gson.toJson(response))
            .apply()
    }

    fun loadProfile(context: Context): ProfileResponse? {
        val json = prefs(context).getString(KEY_PROFILE, null) ?: return null
        return try {
            gson.fromJson(json, ProfileResponse::class.java)
        } catch (_: Exception) {
            null
        }
    }
}
