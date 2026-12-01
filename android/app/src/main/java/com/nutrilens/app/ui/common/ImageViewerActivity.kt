package com.nutrilens.app.ui.common

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.nutrilens.app.R
import com.nutrilens.app.util.ZoomableImageView

/**
 * ImageViewerActivity - layar full-screen untuk memperbesar foto (profil
 * atau foto Food Diary di History), dengan pinch-to-zoom & geser
 * (ZoomableImageView) dan double-tap untuk toggle zoom.
 *
 * Foto dilewatkan lewat variabel statis in-memory (pendingImageBase64),
 * BUKAN Intent extra. Android membatasi ukuran data yang boleh lewat
 * Intent/Binder (~1MB per transaksi) - foto hasil deteksi non-kemasan
 * (poligon+label) atau foto profil resolusi tinggi bisa ratusan KB, dan
 * kalau lewat Intent extra bisa memicu proses app DIBUNUH SISTEM tanpa
 * stack trace Kotlin biasa (lihat log "BpBinder: Large outgoing
 * transaction of ... bytes" - ini penyebab bug "layar hitam" yang pernah
 * dilaporkan di FoodDiaryDetailActivity, pola yang sama berlaku di sini).
 */
class ImageViewerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_image_viewer)

        val ivFullscreen = findViewById<ZoomableImageView>(R.id.ivFullscreen)
        findViewById<android.view.View>(R.id.btnClose).setOnClickListener { finish() }

        val base64 = pendingImageBase64
        pendingImageBase64 = null // sekali pakai - hindari nyangkut ke instance berikutnya

        val bitmap = try {
            if (base64.isNullOrEmpty()) null else {
                val bytes = Base64.decode(base64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } catch (_: Exception) {
            null
        }

        if (bitmap == null) {
            Toast.makeText(this, "Gagal memuat gambar", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        ivFullscreen.setImageBitmap(bitmap)
    }

    companion object {
        private var pendingImageBase64: String? = null

        /** open() - cara aman buka viewer ini: kalau base64-nya kosong/null, tidak melakukan apa-apa (bukan crash/layar kosong). */
        fun open(context: Context, imageBase64: String?) {
            if (imageBase64.isNullOrEmpty()) return
            pendingImageBase64 = imageBase64
            context.startActivity(Intent(context, ImageViewerActivity::class.java))
        }
    }
}
