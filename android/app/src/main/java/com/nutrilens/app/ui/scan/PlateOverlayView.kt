package com.nutrilens.app.ui.scan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import kotlin.math.hypot
import kotlin.math.min

/**
 * Overlay lingkaran untuk menandai posisi piring pada foto - dipakai di DUA
 * mode:
 *
 * 1. Mode STATIS (editable=false, TIDAK di-attach ke ImageView) di
 *    live-view kamera (ScanCameraActivity): cuma panduan visual di atas
 *    CameraX PreviewView (bukan ImageView/bitmap), posisi/ukurannya tetap
 *    (konstanta) relatif terhadap UKURAN VIEW INI SENDIRI - user
 *    menyesuaikan JARAK/POSISI PIRING supaya masuk ke lingkaran, bukan
 *    menggeser lingkarannya.
 *
 * 2. Mode EDITABLE (editable=true, DI-ATTACH ke ImageView lewat
 *    attachToImageView()) di layar konfirmasi galeri (PlateConfirmActivity):
 *    lingkaran diisi otomatis dari hasil deteksi server (/api/detect-plate)
 *    sebagai starting point, lalu USER yang menggeser & meresize.
 *
 * PENTING soal akurasi rasio (lihat catatan panjang di bawah): pada mode
 * EDITABLE, rasio center/radius dihitung relatif terhadap AREA GAMBAR
 * SESUNGGUHNYA yang ditampilkan ImageView (lewat imageMatrix-nya) - BUKAN
 * relatif terhadap ukuran View overlay ini sendiri. Ini SENGAJA, supaya
 * hasilnya tetap akurat apa pun ukuran/letterbox container di sekitarnya
 * (root cause bug sebelumnya: FrameLayout wrap_content dengan child
 * match_parent bikin container ikut membesar mengikuti overlay, bukan
 * mengikuti ImageView - jadi ukuran View overlay TIDAK BISA diasumsikan
 * sama dengan area gambar yang terlihat).
 */
class PlateOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var editable: Boolean = false

    /** ImageView yang overlay ini "tempeli" - kalau di-set, rasio dihitung
     * relatif terhadap area gambar sesungguhnya di dalam ImageView itu
     * (lewat imageMatrix), bukan terhadap ukuran View overlay ini. */
    private var boundImageView: ImageView? = null

    fun attachToImageView(imageView: ImageView) {
        boundImageView = imageView
    }

    // Rasio (0-1) relatif terhadap AREA GAMBAR (kalau boundImageView != null)
    // atau relatif terhadap UKURAN VIEW INI SENDIRI (mode statis kamera).
    private var centerXRatio = -1f
    private var centerYRatio = -1f
    private var radiusRatio = -1f

    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.parseColor("#4CAF50")
    }

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#99000000")
        style = Paint.Style.FILL
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#4CAF50")
    }

    private val handlePaintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.WHITE
    }

    private var dragMode = DragMode.NONE
    private enum class DragMode { NONE, MOVE, RESIZE }

    companion object {
        // Konstanta panduan untuk mode kamera (statis, TANPA ImageView) -
        // lingkaran di tengah frame, radius 42% dari sisi terpendek VIEW
        // OVERLAY ITU SENDIRI (valid di mode ini karena overlay menutupi
        // persis seluruh PreviewView, tidak ada masalah letterbox di sini).
        const val CAMERA_GUIDE_CENTER_X_RATIO = 0.5f
        const val CAMERA_GUIDE_CENTER_Y_RATIO = 0.45f
        const val CAMERA_GUIDE_RADIUS_RATIO = 0.42f

        private const val HANDLE_RADIUS_DP = 14f
        private const val MIN_RADIUS_RATIO = 0.08f
        private const val MAX_RADIUS_RATIO = 0.95f
    }

    private val handleRadiusPx = HANDLE_RADIUS_DP * resources.displayMetrics.density

    /** Set posisi/ukuran awal lingkaran lewat rasio (0-1) - relatif terhadap
     * area gambar (mode editable+attached) atau View ini (mode kamera). */
    fun setRatios(centerXRatio: Float, centerYRatio: Float, radiusRatio: Float) {
        this.centerXRatio = centerXRatio
        this.centerYRatio = centerYRatio
        this.radiusRatio = radiusRatio
        invalidate()
    }

    fun getCenterXRatio(): Float = if (centerXRatio >= 0f) centerXRatio else CAMERA_GUIDE_CENTER_X_RATIO
    fun getCenterYRatio(): Float = if (centerYRatio >= 0f) centerYRatio else CAMERA_GUIDE_CENTER_Y_RATIO
    fun getRadiusRatio(): Float = if (radiusRatio >= 0f) radiusRatio else CAMERA_GUIDE_RADIUS_RATIO

    /** Area (dalam koordinat LOKAL view ini) tempat gambar SESUNGGUHNYA
     * digambar oleh ImageView yang di-attach - menangani letterbox akibat
     * scaleType fitCenter secara otomatis. Return null kalau tidak
     * ter-attach ke ImageView manapun (mode statis kamera) atau drawable
     * belum siap. */
    private fun getImageContentRect(): RectF? {
        val iv = boundImageView ?: return null
        val drawable = iv.drawable ?: return null
        if (drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) return null

        val rect = RectF(0f, 0f, drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())
        iv.imageMatrix.mapRect(rect)
        // imageMatrix memetakan dari ruang piksel drawable ke ruang LOKAL
        // ImageView itu sendiri. Overlay ini HARUS punya bounds yang PERSIS
        // sama dengan ImageView yang di-attach (keduanya match_parent di
        // parent yang sama - lihat activity_plate_confirm.xml) supaya
        // ruang lokal ImageView == ruang lokal overlay ini, tanpa perlu
        // translasi tambahan.
        return rect
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (radiusRatio < 0f) return

        val contentRect = getImageContentRect()
        val cx: Float
        val cy: Float
        val r: Float
        if (contentRect != null) {
            cx = contentRect.left + centerXRatio * contentRect.width()
            cy = contentRect.top + centerYRatio * contentRect.height()
            r = radiusRatio * min(contentRect.width(), contentRect.height())
        } else {
            // Mode statis kamera - relatif terhadap ukuran view ini sendiri.
            cx = centerXRatio * width
            cy = centerYRatio * height
            r = radiusRatio * min(width, height)
        }
        if (r <= 0f) return

        val path = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
            addCircle(cx, cy, r, Path.Direction.CW)
        }
        canvas.drawPath(path, dimPaint)
        canvas.drawCircle(cx, cy, r, circlePaint)

        if (editable) {
            val handleX = cx + r * 0.7071f
            val handleY = cy + r * 0.7071f
            canvas.drawCircle(handleX, handleY, handleRadiusPx, handlePaint)
            canvas.drawCircle(handleX, handleY, handleRadiusPx, handlePaintStroke)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!editable || radiusRatio < 0f) return false
        val contentRect = getImageContentRect() ?: return false
        if (contentRect.width() <= 0f || contentRect.height() <= 0f) return false

        val cx = contentRect.left + centerXRatio * contentRect.width()
        val cy = contentRect.top + centerYRatio * contentRect.height()
        val minDim = min(contentRect.width(), contentRect.height())
        val r = radiusRatio * minDim

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val handleX = cx + r * 0.7071f
                val handleY = cy + r * 0.7071f
                val distToHandle = hypot((event.x - handleX).toDouble(), (event.y - handleY).toDouble())
                val distToCenter = hypot((event.x - cx).toDouble(), (event.y - cy).toDouble())

                dragMode = when {
                    distToHandle <= handleRadiusPx * 1.8 -> DragMode.RESIZE
                    distToCenter <= r -> DragMode.MOVE
                    else -> DragMode.NONE
                }
                return dragMode != DragMode.NONE
            }
            MotionEvent.ACTION_MOVE -> {
                when (dragMode) {
                    DragMode.MOVE -> {
                        // Posisi jari LANGSUNG jadi pusat lingkaran baru
                        // (bukan delta) - lebih presisi & tidak drift.
                        val newCx = event.x.coerceIn(contentRect.left, contentRect.right)
                        val newCy = event.y.coerceIn(contentRect.top, contentRect.bottom)
                        centerXRatio = ((newCx - contentRect.left) / contentRect.width()).coerceIn(0f, 1f)
                        centerYRatio = ((newCy - contentRect.top) / contentRect.height()).coerceIn(0f, 1f)
                        invalidate()
                        return true
                    }
                    DragMode.RESIZE -> {
                        val newRadiusPx = hypot((event.x - cx).toDouble(), (event.y - cy).toDouble()).toFloat() / 0.7071f
                        val newRadiusRatio = (newRadiusPx / minDim).coerceIn(MIN_RADIUS_RATIO, MAX_RADIUS_RATIO)
                        radiusRatio = newRadiusRatio
                        invalidate()
                        return true
                    }
                    DragMode.NONE -> return false
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragMode = DragMode.NONE
                return true
            }
        }
        return false
    }
}
