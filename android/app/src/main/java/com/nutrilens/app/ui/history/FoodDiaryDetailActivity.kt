package com.nutrilens.app.ui.history

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.imageview.ShapeableImageView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.nutrilens.app.R
import com.nutrilens.app.data.model.FoodDiaryItemDto
import com.nutrilens.app.util.InsetUtils
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class FoodDiaryDetailActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_food_diary_detail)
        InsetUtils.applyNavigationBarBottomPadding(findViewById(R.id.scrollContent))

        InsetUtils.applyStatusBarTopPadding(findViewById(R.id.topbarContainer))

        val foodName = intent.getStringExtra(EXTRA_FOOD_NAME) ?: "-"
        val type = intent.getStringExtra(EXTRA_TYPE)
        val gula = intent.getDoubleExtra(EXTRA_GULA, 0.0)
        val garam = intent.getDoubleExtra(EXTRA_GARAM, 0.0)
        val lemak = intent.getDoubleExtra(EXTRA_LEMAK, 0.0)
        val grade = intent.getStringExtra(EXTRA_GRADE)
        val worstNutrients = intent.getStringExtra(EXTRA_WORST_NUTRIENT)
            ?.split(",")
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val highestNutrients = intent.getStringExtra(EXTRA_HIGHEST_NUTRIENT)
            ?.split(",")
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val items = parseItems(intent.getStringExtra(EXTRA_ITEMS))
        // FOTO TIDAK lewat Intent extra (lihat companion object pendingPhotoBase64
        // di bawah) - foto hasil deteksi non-kemasan (poligon+label) bisa
        // ratusan KB, dan Android membatasi ukuran data yang boleh lewat
        // Intent/Binder (~1MB per transaksi, termasuk overhead sistem).
        // Melebihi itu bikin PROSES APP DIBUNUH SISTEM tanpa stack trace
        // Kotlin biasa - persis penyebab "layar hitam" yang dilaporkan
        // (lihat log "BpBinder: Large outgoing transaction of ... bytes").
        val photoBase64 = pendingPhotoBase64
        pendingPhotoBase64 = null // sekali pakai - hindari nyangkut ke instance Activity berikutnya
        val scannedAt = intent.getStringExtra(EXTRA_SCANNED_AT)

        findViewById<android.view.View>(R.id.ivBack).setOnClickListener { finish() }
        findViewById<android.view.View>(R.id.btnTutup).setOnClickListener { finish() }

        findViewById<TextView>(R.id.tvFoodName).text = foodName
        findViewById<TextView>(R.id.tvScannedAt).text = formatFullDate(scannedAt)

        findViewById<TextView>(R.id.tvGulaValue).text = "${formatNum(gula)} g"
        findViewById<TextView>(R.id.tvGaramValue).text = "${formatNum(garam)} g"
        findViewById<TextView>(R.id.tvLemakValue).text = "${formatNum(lemak)} g"

        // Panel "Data Nutrisi" di atas SELALU akumulasi total (berlaku sama
        // untuk kemasan maupun non-kemasan). Rincian per-menu (nasi, ikan,
        // dst) HANYA ditambahkan untuk non-kemasan yang punya data items -
        // ini yang membedakan tampilan detail kedua tipe sesuai permintaan.
        if (type == TYPE_NON_PACKAGED && items.isNotEmpty()) {
            findViewById<TextView>(R.id.tvDataNutrisiTitle).text = "Total Gula, Garam, Lemak"
            showItemBreakdown(items)
        }

        val ivFoto = findViewById<ShapeableImageView>(R.id.ivFoto)
        val photoBitmap = decodeThumbnail(photoBase64)
        if (photoBitmap != null) {
            ivFoto.setImageBitmap(photoBitmap)
            ivFoto.setOnClickListener {
                com.nutrilens.app.ui.common.ImageViewerActivity.open(this, photoBase64)
            }
        }

        if (grade != null) {
            highlightGrade(grade)
            showGradeExplanation(grade, worstNutrients, type == TYPE_NON_PACKAGED, highestNutrients)
        }
    }

    /** Tandai grade yang aktif/terdeteksi - lingkaran besar akan "meletus" di atas bar ABCD yang menyatu. */
    private fun highlightGrade(grade: String) {
        findViewById<com.nutrilens.app.ui.common.NutriLevelPillView>(R.id.nutriLevelPill).grade = grade
    }

    /** showGradeExplanation() - sama persis dengan versi di ScanResultFragment,
     *  lihat NutriLevelExplainer.kt untuk teksnya. */
    private fun showGradeExplanation(grade: String, worstNutrients: List<String>, isNonPackaged: Boolean, highestNutrients: List<String> = emptyList()) {
        val tv = findViewById<TextView>(R.id.tvGradeExplanation)
        val text = com.nutrilens.app.util.NutriLevelExplainer.explain(grade, isNonPackaged, worstNutrients, highestNutrients)
        tv.text = text
        tv.visibility = if (text.isNotEmpty()) View.VISIBLE else View.GONE
    }

    /** Munculkan panel "Rincian per Menu" & isi satu baris per item (mis. Nasi Putih, Ikan Goreng). */
    private fun showItemBreakdown(items: List<FoodDiaryItemDto>) {
        val panel = findViewById<LinearLayout>(R.id.llItemBreakdownPanel)
        val rows = findViewById<LinearLayout>(R.id.llItemBreakdownRows)
        rows.removeAllViews()

        items.forEachIndexed { index, item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }

            val nameCell = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f)
            }
            val square = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(6) }
                // Warna SAMA persis dengan warna kelas ini di gambar
                // visualisasi (lihat FoodPalette.kt) - items di sini sudah
                // 1 baris per kelas dengan urutan first-appearance yang
                // sama dengan urutan pewarnaan di gambar.
                setBackgroundColor(com.nutrilens.app.util.FoodPalette.colorFor(index))
            }
            nameCell.addView(square)
            nameCell.addView(itemTextCell(item.name, 1f))

            row.addView(nameCell)
            row.addView(itemTextCell("${formatNum(item.gula_g)}g", 1f))
            row.addView(itemTextCell("${formatNum(item.garam_g)}g", 1f))
            row.addView(itemTextCell("${formatNum(item.lemak_g)}g", 1f))

            rows.addView(row)
        }

        panel.visibility = View.VISIBLE
    }

    private fun itemTextCell(text: String, weight: Float): TextView {
        return TextView(this).apply {
            this.text = text
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            setTextColor(ContextCompat.getColor(this@FoodDiaryDetailActivity, R.color.teks_gelap))
            textSize = 12f
        }
    }

    /** entry.items dilewatkan sebagai JSON string lewat Intent extra (lihat newIntent()) -
     *  jumlah item selalu kecil (jumlah menu dalam satu piring), jadi aman lewat Intent
     *  biasa, TIDAK perlu pola in-memory statis seperti pendingPhotoBase64 di atas. */
    private fun parseItems(json: String?): List<FoodDiaryItemDto> {
        if (json.isNullOrEmpty()) return emptyList()
        return try {
            val type = object : TypeToken<List<FoodDiaryItemDto>>() {}.type
            Gson().fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun decodeThumbnail(base64: String?): Bitmap? {
        if (base64.isNullOrEmpty()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun formatFullDate(isoString: String?): String {
        if (isoString.isNullOrEmpty()) return ""
        return try {
            // scanned_at dari server itu UTC (lihat catatan gmdate() di backend
            // PHP) - WAJIB dinyatakan eksplisit di parser, kalau tidak
            // SimpleDateFormat menganggapnya SUDAH jam lokal HP dan tidak
            // dikonversi sama sekali (persis bug yang dilaporkan: "06:13"
            // tertampil apa adanya, padahal seharusnya jadi "14:13" WITA).
            val inputFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
            inputFormat.timeZone = TimeZone.getTimeZone("UTC")
            val parsed = inputFormat.parse(isoString.take(19))

            val outputFormat = SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("id", "ID"))
            outputFormat.timeZone = TimeZone.getDefault() // tampilkan sesuai zona waktu HP user
            outputFormat.format(parsed!!)
        } catch (_: Exception) {
            ""
        }
    }

    private fun formatNum(value: Double): String {
        val rounded = kotlin.math.round(value * 100) / 100.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
    }

    companion object {
        const val EXTRA_FOOD_NAME = "extra_food_name"
        const val EXTRA_TYPE = "extra_type"
        const val EXTRA_GULA = "extra_gula"
        const val EXTRA_GARAM = "extra_garam"
        const val EXTRA_LEMAK = "extra_lemak"
        const val EXTRA_GRADE = "extra_grade"
        const val EXTRA_SCANNED_AT = "extra_scanned_at"
        const val EXTRA_ITEMS = "extra_items"
        const val EXTRA_WORST_NUTRIENT = "extra_worst_nutrient"
        const val EXTRA_HIGHEST_NUTRIENT = "extra_highest_nutrient"
        const val TYPE_NON_PACKAGED = "non_packaged"

        // Foto dilewatkan lewat variabel statis in-memory, BUKAN Intent extra -
        // lihat catatan panjang di onCreate(). Aman karena newIntent() dan
        // startActivity() selalu dipanggil berurutan di thread yang sama
        // (main thread), jadi tidak ada race condition antara set dan baca.
        private var pendingPhotoBase64: String? = null

        fun newIntent(context: android.content.Context, entry: com.nutrilens.app.data.model.FoodDiaryEntryDto): android.content.Intent {
            pendingPhotoBase64 = entry.image_base64
            return android.content.Intent(context, FoodDiaryDetailActivity::class.java).apply {
                putExtra(EXTRA_FOOD_NAME, entry.food_name)
                putExtra(EXTRA_TYPE, entry.type)
                putExtra(EXTRA_GULA, entry.gula_g)
                putExtra(EXTRA_GARAM, entry.garam_g)
                putExtra(EXTRA_LEMAK, entry.lemak_g)
                putExtra(EXTRA_GRADE, entry.nutri_level)
                putExtra(EXTRA_SCANNED_AT, entry.scanned_at)
                putExtra(EXTRA_WORST_NUTRIENT, entry.worst_nutrient)
                putExtra(EXTRA_HIGHEST_NUTRIENT, entry.highest_nutrient)
                if (!entry.items.isNullOrEmpty()) {
                    putExtra(EXTRA_ITEMS, Gson().toJson(entry.items))
                }
            }
        }
    }
}