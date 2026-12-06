package com.nutrilens.app.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.nutrilens.app.R

/**
 * Visualisasi label Nutri-Level ala label resmi (lihat gambar referensi):
 * satu bar ABCD yang MENYATU (bukan 4 lingkaran terpisah seperti sebelumnya),
 * dan huruf grade yang aktif "meletus" jadi lingkaran lebih besar di atas bar
 * supaya lebih menonjol/tershow up.
 *
 * Dipakai ulang di halaman Hasil Scan (kemasan & non-kemasan) dan Detail
 * Food Diary - cukup set properti [grade] ("A"/"B"/"C"/"D") untuk memindah
 * lingkaran sorotan, tidak perlu ganti layout.
 */
class NutriLevelPillView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val letters = listOf("A", "B", "C", "D")
    private var gradeColors: IntArray = IntArray(0)

    /** Grade yang sedang aktif/terdeteksi ("A", "B", "C", "D"), atau null kalau belum ada hasil. */
    var grade: String? = null
        set(value) {
            field = value?.uppercase()
            invalidate()
        }

    init {
        // Perlu software layer supaya Paint.setShadowLayer() pada lingkaran aktif
        // benar-benar tergambar (shadow tidak didukung di hardware layer standar).
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val circleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val circleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = dp(3f)
    }
    private val activeLetterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private fun loadGradeColors(): IntArray = intArrayOf(
        ContextCompat.getColor(context, R.color.grade_a),
        ContextCompat.getColor(context, R.color.grade_b),
        ContextCompat.getColor(context, R.color.grade_c),
        ContextCompat.getColor(context, R.color.grade_d)
    )

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        gradeColors = loadGradeColors()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (gradeColors.isEmpty()) gradeColors = loadGradeColors()

        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) return

        // Tinggi bar dibatasi supaya lingkaran sorotan (lebih besar dari bar)
        // tetap muat di dalam tinggi view tanpa terpotong.
        val pillHeight = dp(30f).coerceAtMost(viewHeight / 1.35f)
        val pillTop = (viewHeight - pillHeight) / 2f
        val pillBottom = pillTop + pillHeight
        val cornerRadius = pillHeight / 1f

        // insetX - jarak kosong di KIRI dan KANAN bar (bar TIDAK lagi nempel
        // pas di tepi view). Perlu supaya lingkaran sorotan di segmen PALING
        // PINGGIR (A di kiri, D di kanan) tetap punya ruang membesar ke arah
        // luar TANPA kepotong tepi view - sebelumnya bar nempel pas di tepi
        // (insetX=0), jadi begitu lingkaran di A/D melebar lebih dari
        // setengah lebar segmennya sendiri, sisi luarnya kepotong.
        val insetX = dp(6f)
        val pillWidth = viewWidth - insetX * 2f
        val segmentWidth = pillWidth / letters.size

        // Bar tunggal menyatu: clip ke bentuk pill bulat di kedua ujung, lalu
        // gambar 4 segmen warna bersebelahan TANPA celah - inilah yang membuat
        // ABCD terlihat sebagai satu label utuh, bukan 4 badge lepas.
        val pillPath = Path().apply {
            addRoundRect(
                RectF(insetX, pillTop, viewWidth - insetX, pillBottom),
                cornerRadius, cornerRadius, Path.Direction.CW
            )
        }
        canvas.save()
        canvas.clipPath(pillPath)
        for (i in letters.indices) {
            segmentPaint.color = gradeColors[i]
            val left = insetX + i * segmentWidth
            canvas.drawRect(left, pillTop, left + segmentWidth, pillBottom, segmentPaint)
        }
        canvas.restore()

        // Huruf normal di tiap segmen (huruf pada grade aktif nanti ditimpa
        // lingkaran besar di atasnya).
        letterPaint.textSize = pillHeight * 0.42f
        val textY = pillTop + pillHeight / 2f - (letterPaint.descent() + letterPaint.ascent()) / 2f
        for (i in letters.indices) {
            val cx = insetX + i * segmentWidth + segmentWidth / 2f
            canvas.drawText(letters[i], cx, textY, letterPaint)
        }

        // Lingkaran besar untuk grade yang aktif/terdeteksi - "meletus" keluar
        // dari bar (lebih besar dari tinggi bar) supaya jelas lebih menonjol.
        //
        // Radiusnya SENGAJA tidak cuma dari pillHeight lagi (dulu begitu,
        // makanya waktu view-nya dilebarkan, lingkaran jadi kekecilan dan
        // warna segmen di kanan-kirinya masih keliatan nongol) - sekarang
        // ambil yang LEBIH BESAR antara radius berbasis tinggi bar VS radius
        // yang cukup menutupi lebar satu segmen (+ sedikit lebih, faktor
        // 0.58 dari segmentWidth) - lalu di-clamp ke DUA batas sekaligus:
        // tinggi view (supaya tidak kepotong atas/bawah) DAN
        // `segmentWidth/2 + insetX` (supaya lingkaran di segmen PALING
        // PINGGIR - A di kiri, D di kanan - tidak kepotong tepi kiri/kanan
        // view; lihat catatan insetX di atas).
        val activeIndex = letters.indexOf(grade)
        if (activeIndex >= 0) {
            val cx = insetX + activeIndex * segmentWidth + segmentWidth / 2f
            val cy = pillTop + pillHeight / 2f
            val heightBasedRadius = pillHeight * 0.70f
            val segmentCoverRadius = segmentWidth * 0.58f
            val maxRadiusForHeight = viewHeight / 2f - dp(2f)
            val maxRadiusForEdge = segmentWidth / 2f + insetX
            val circleRadius = maxOf(heightBasedRadius, segmentCoverRadius)
                .coerceAtMost(maxRadiusForHeight)
                .coerceAtMost(maxRadiusForEdge)

            circleFillPaint.color = gradeColors[activeIndex]
            circleFillPaint.setShadowLayer(dp(4f), 0f, dp(2f), Color.argb(90, 0, 0, 0))
            canvas.drawCircle(cx, cy, circleRadius, circleFillPaint)
            canvas.drawCircle(cx, cy, circleRadius, circleStrokePaint)

            activeLetterPaint.textSize = circleRadius * 0.95f
            val activeTextY = cy - (activeLetterPaint.descent() + activeLetterPaint.ascent()) / 2f
            canvas.drawText(letters[activeIndex], cx, activeTextY, activeLetterPaint)
        }
    }
}
