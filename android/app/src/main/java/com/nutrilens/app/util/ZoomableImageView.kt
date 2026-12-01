package com.nutrilens.app.util

import android.content.Context
import android.graphics.Matrix
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.max
import kotlin.math.min

/**
 * ZoomableImageView - ImageView dengan pinch-to-zoom (cubit dua jari) dan
 * geser (pan), plus double-tap untuk toggle zoom in/out. Ditulis manual
 * pakai Matrix (bukan library eksternal) supaya tidak perlu tambah
 * dependency baru ke project.
 *
 * Dipakai khusus di ImageViewerActivity (layar full-screen untuk
 * memperbesar foto profil / foto hasil scan di History).
 */
class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    private val matrixValues = FloatArray(9)
    private val imageMatrix2 = Matrix()

    private var minScale = 1f
    private var maxScale = 5f
    private var currentScale = 1f

    private var lastFocusX = 0f
    private var lastFocusY = 0f

    private val scaleGestureDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val newScale = (currentScale * detector.scaleFactor).coerceIn(minScale, maxScale)
            val factor = newScale / currentScale
            currentScale = newScale
            imageMatrix2.postScale(factor, factor, detector.focusX, detector.focusY)
            constrainMatrix()
            this@ZoomableImageView.imageMatrix = imageMatrix2
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (currentScale > minScale + 0.05f) {
                resetZoom()
            } else {
                val targetScale = maxScale
                val factor = targetScale / currentScale
                currentScale = targetScale
                imageMatrix2.postScale(factor, factor, e.x, e.y)
                constrainMatrix()
                this@ZoomableImageView.imageMatrix = imageMatrix2
            }
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastFocusX = event.x
                lastFocusY = event.y
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && currentScale > minScale + 0.01f) {
                    val dx = event.x - lastFocusX
                    val dy = event.y - lastFocusY
                    imageMatrix2.postTranslate(dx, dy)
                    constrainMatrix()
                    this.imageMatrix = imageMatrix2
                    lastFocusX = event.x
                    lastFocusY = event.y
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    /** Reset ke ukuran awal (fit ke layar, tanpa zoom). */
    fun resetZoom() {
        currentScale = minScale
        imageMatrix2.reset()
        fitCenterMatrix()
        this.imageMatrix = imageMatrix2
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        resetZoom()
    }

    /** Hitung matrix awal supaya gambar center-inside (seperti FIT_CENTER bawaan), jadi titik mulainya konsisten sebelum di-zoom. */
    private fun fitCenterMatrix() {
        val d = drawable ?: return
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        val drawableWidth = d.intrinsicWidth.toFloat()
        val drawableHeight = d.intrinsicHeight.toFloat()
        if (viewWidth <= 0 || viewHeight <= 0 || drawableWidth <= 0 || drawableHeight <= 0) return

        val scale = min(viewWidth / drawableWidth, viewHeight / drawableHeight)
        val dx = (viewWidth - drawableWidth * scale) / 2f
        val dy = (viewHeight - drawableHeight * scale) / 2f

        imageMatrix2.setScale(scale, scale)
        imageMatrix2.postTranslate(dx, dy)
    }

    /** Cegah gambar digeser sampai keluar layar sepenuhnya saat di-zoom/pan. */
    private fun constrainMatrix() {
        val d = drawable ?: return
        imageMatrix2.getValues(matrixValues)

        val scaleX = matrixValues[Matrix.MSCALE_X]
        val drawableWidth = d.intrinsicWidth * scaleX
        val drawableHeight = d.intrinsicHeight * matrixValues[Matrix.MSCALE_Y]

        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()

        var dx = 0f
        var dy = 0f

        dx = if (drawableWidth <= viewWidth) {
            (viewWidth - drawableWidth) / 2f - matrixValues[Matrix.MTRANS_X]
        } else {
            val minX = viewWidth - drawableWidth
            val maxX = 0f
            when {
                matrixValues[Matrix.MTRANS_X] > maxX -> maxX - matrixValues[Matrix.MTRANS_X]
                matrixValues[Matrix.MTRANS_X] < minX -> minX - matrixValues[Matrix.MTRANS_X]
                else -> 0f
            }
        }

        dy = if (drawableHeight <= viewHeight) {
            (viewHeight - drawableHeight) / 2f - matrixValues[Matrix.MTRANS_Y]
        } else {
            val minY = viewHeight - drawableHeight
            val maxY = 0f
            when {
                matrixValues[Matrix.MTRANS_Y] > maxY -> maxY - matrixValues[Matrix.MTRANS_Y]
                matrixValues[Matrix.MTRANS_Y] < minY -> minY - matrixValues[Matrix.MTRANS_Y]
                else -> 0f
            }
        }

        imageMatrix2.postTranslate(dx, dy)
    }
}
