package com.nutrilens.app.ondevice

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import com.nutrilens.app.util.FoodPalette

object FoodVisualization {

    private fun formatLabel(className: String): String =
        className.split("_").joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

    private fun maxOfFloat(a: Float, b: Float) = if (a > b) a else b

    fun draw(original: Bitmap, detections: List<NonPackagedSegModel.Detection>): Bitmap {
        val result = original.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)

        val strokeWidthPx = maxOfFloat(4f, result.width / 200f)
        val textSize = maxOfFloat(28f, result.width / 22f)

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeWidthPx
        }
        val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            isFakeBoldText = true
        }

        val classColorIndex = mutableMapOf<String, Int>()

        detections.forEach { det ->
            val colorIndex = classColorIndex.getOrPut(det.className) { classColorIndex.size }
            val color = FoodPalette.colorFor(colorIndex)

            det.maskBitmapOriginal?.let { mask ->
                maskPaint.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                maskPaint.alpha = 120
                val scaledMask = Bitmap.createScaledBitmap(mask, det.bboxOriginal.width(), det.bboxOriginal.height(), true)
                canvas.drawBitmap(scaledMask, det.bboxOriginal.left.toFloat(), det.bboxOriginal.top.toFloat(), maskPaint)
            }

            outlinePaint.color = color
            canvas.drawRect(det.bboxOriginal, outlinePaint)

            val label = formatLabel(det.className)
            val textWidth = labelTextPaint.measureText(label)
            val labelX = det.bboxOriginal.left.toFloat()
            val labelY = (det.bboxOriginal.top.toFloat() - 12f).coerceAtLeast(textSize + 8)

            labelBgPaint.color = color
            canvas.drawRect(
                labelX - 6, labelY - textSize - 4,
                labelX + textWidth + 6, labelY + 8,
                labelBgPaint
            )
            canvas.drawText(label, labelX, labelY, labelTextPaint)
        }

        return result
    }
}
