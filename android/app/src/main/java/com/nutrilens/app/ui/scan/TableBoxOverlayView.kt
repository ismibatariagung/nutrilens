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

/**
 * Overlay KOTAK untuk menandai posisi tabel "Informasi Nilai Gizi" pada
 * foto - pengganti TableDetectModel (model deteksi TFLite yang sebelumnya
 * otomatis mencari tabel). Sekarang posisi tabel ditentukan MANUAL oleh
 * user, persis pola PlateOverlayView (lingkaran, untuk piring) tapi versi
 * kotak & TANPA panggilan server/model sama sekali - murni digeser/resize
 * oleh user sendiri.
 *
 * Dipakai di DUA mode, sama seperti PlateOverlayView:
 * 1. STATIS (editable=false, live-view kamera ScanCameraActivity) - cuma
 *    panduan visual, user menyesuaikan JARAK/POSISI kemasan supaya label
 *    gizi masuk ke kotak, bukan menggeser kotaknya.
 * 2. EDITABLE (editable=true, attachToImageView() di TableBoxConfirmActivity)
 *    - kotak diisi posisi default (tengah), lalu USER menggeser & resize
 *    supaya pas menutupi tabel gizi di foto yang SUDAH JADI.
 *
 * Rasio (left/top/right/bottom, masing2 0-1) pada mode EDITABLE dihitung
 * relatif terhadap AREA GAMBAR SESUNGGUHNYA (imageMatrix ImageView yang
 * di-attach) - SAMA seperti PlateOverlayView, supaya akurat apa pun
 * ukuran/letterbox container di sekitarnya, dan supaya rasio final bisa
 * langsung dikalikan ke width/height BITMAP ASLI untuk crop (lihat
 * TableBoxConfirmActivity.cropToBox()).
 */
class TableBoxOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var editable: Boolean = false

    private var boundImageView: ImageView? = null

    fun attachToImageView(imageView: ImageView) {
        boundImageView = imageView
    }

    // Rasio (0-1) relatif terhadap AREA GAMBAR (mode editable+attached)
    // atau relatif terhadap UKURAN VIEW INI SENDIRI (mode statis kamera).
    private var leftRatio = -1f
    private var topRatio = -1f
    private var rightRatio = -1f
    private var bottomRatio = -1f

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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

    // offset jari-ke-pojok-kiri-atas saat mulai MOVE, supaya kotak tidak
    // "lompat" ke posisi jari (beda dari lingkaran yang center-nya boleh
    // langsung ikut jari - kotak lebih enak dipakai kalau geser terasa
    // "menggenggam" dari titik sentuh awal).
    private var moveOffsetXPx = 0f
    private var moveOffsetYPx = 0f

    companion object {
        // Panduan default mode kamera (statis) - kotak portrait di tengah
        // frame, cukup besar untuk kebanyakan label gizi kemasan snack/
        // minuman Indonesia. User tinggal atur JARAK kamera ke kemasan
        // supaya labelnya pas masuk kotak ini.
        const val CAMERA_GUIDE_LEFT_RATIO = 0.12f
        const val CAMERA_GUIDE_TOP_RATIO = 0.22f
        const val CAMERA_GUIDE_RIGHT_RATIO = 0.88f
        const val CAMERA_GUIDE_BOTTOM_RATIO = 0.78f

        // Panduan default untuk wadah makanan PERSEGI PANJANG (mode scan
        // non-kemasan) - BEDA dari CAMERA_GUIDE_* di atas (yang untuk kotak
        // tabel gizi kemasan, portrait & lebih sempit). Wadah/nampan makanan
        // biasanya mengisi HAMPIR SELURUH frame saat difoto dari atas, jadi
        // kotak panduan ini dibuat jauh lebih besar/dekat ke tepi frame.
        const val PLATE_RECT_GUIDE_LEFT_RATIO = 0.06f
        const val PLATE_RECT_GUIDE_TOP_RATIO = 0.15f
        const val PLATE_RECT_GUIDE_RIGHT_RATIO = 0.94f
        const val PLATE_RECT_GUIDE_BOTTOM_RATIO = 0.85f

        private const val HANDLE_RADIUS_DP = 14f
        private const val MIN_SIZE_RATIO = 0.1f
    }

    private val handleRadiusPx = HANDLE_RADIUS_DP * resources.displayMetrics.density

    /** Set posisi/ukuran awal kotak lewat rasio tepi (0-1). */
    fun setRatios(left: Float, top: Float, right: Float, bottom: Float) {
        leftRatio = left
        topRatio = top
        rightRatio = right
        bottomRatio = bottom
        invalidate()
    }

    fun getLeftRatio(): Float = if (leftRatio >= 0f) leftRatio else CAMERA_GUIDE_LEFT_RATIO
    fun getTopRatio(): Float = if (topRatio >= 0f) topRatio else CAMERA_GUIDE_TOP_RATIO
    fun getRightRatio(): Float = if (rightRatio >= 0f) rightRatio else CAMERA_GUIDE_RIGHT_RATIO
    fun getBottomRatio(): Float = if (bottomRatio >= 0f) bottomRatio else CAMERA_GUIDE_BOTTOM_RATIO

    /** Sama persis konsep dengan PlateOverlayView.getImageContentRect() - lihat catatan di sana. */
    private fun getImageContentRect(): RectF? {
        val iv = boundImageView ?: return null
        val drawable = iv.drawable ?: return null
        if (drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) return null

        val rect = RectF(0f, 0f, drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())
        iv.imageMatrix.mapRect(rect)
        return rect
    }

    private fun currentBoxPx(contentRect: RectF?): RectF {
        return if (contentRect != null) {
            RectF(
                contentRect.left + leftRatio * contentRect.width(),
                contentRect.top + topRatio * contentRect.height(),
                contentRect.left + rightRatio * contentRect.width(),
                contentRect.top + bottomRatio * contentRect.height()
            )
        } else {
            RectF(
                leftRatio * width, topRatio * height,
                rightRatio * width, bottomRatio * height
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (leftRatio < 0f) return

        val contentRect = getImageContentRect()
        val box = currentBoxPx(contentRect)
        if (box.width() <= 0f || box.height() <= 0f) return

        val path = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
            addRect(box, Path.Direction.CW)
        }
        canvas.drawPath(path, dimPaint)
        canvas.drawRect(box, boxPaint)

        if (editable) {
            canvas.drawCircle(box.right, box.bottom, handleRadiusPx, handlePaint)
            canvas.drawCircle(box.right, box.bottom, handleRadiusPx, handlePaintStroke)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!editable || leftRatio < 0f) return false
        val contentRect = getImageContentRect() ?: return false
        if (contentRect.width() <= 0f || contentRect.height() <= 0f) return false

        val box = currentBoxPx(contentRect)

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val distToHandle = hypot((event.x - box.right).toDouble(), (event.y - box.bottom).toDouble())
                dragMode = when {
                    distToHandle <= handleRadiusPx * 1.8 -> DragMode.RESIZE
                    box.contains(event.x, event.y) -> {
                        moveOffsetXPx = event.x - box.left
                        moveOffsetYPx = event.y - box.top
                        DragMode.MOVE
                    }
                    else -> DragMode.NONE
                }
                return dragMode != DragMode.NONE
            }
            MotionEvent.ACTION_MOVE -> {
                when (dragMode) {
                    DragMode.MOVE -> {
                        val w = box.width()
                        val h = box.height()
                        var newLeft = event.x - moveOffsetXPx
                        var newTop = event.y - moveOffsetYPx
                        newLeft = newLeft.coerceIn(contentRect.left, contentRect.right - w)
                        newTop = newTop.coerceIn(contentRect.top, contentRect.bottom - h)
                        leftRatio = (newLeft - contentRect.left) / contentRect.width()
                        topRatio = (newTop - contentRect.top) / contentRect.height()
                        rightRatio = leftRatio + w / contentRect.width()
                        bottomRatio = topRatio + h / contentRect.height()
                        invalidate()
                        return true
                    }
                    DragMode.RESIZE -> {
                        val minSizePx = MIN_SIZE_RATIO * minOf(contentRect.width(), contentRect.height())
                        val newRight = event.x.coerceIn(box.left + minSizePx, contentRect.right)
                        val newBottom = event.y.coerceIn(box.top + minSizePx, contentRect.bottom)
                        rightRatio = (newRight - contentRect.left) / contentRect.width()
                        bottomRatio = (newBottom - contentRect.top) / contentRect.height()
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
