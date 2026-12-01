package com.nutrilens.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

object ImageUtils {

    private const val MAX_DIMENSION = 1600  // px, sisi terpanjang - cukup untuk YOLO & OCR
    private const val JPEG_QUALITY = 90

    /** Baca Bitmap dari content Uri (hasil pilih galeri). */
    fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Resize (kalau perlu) lalu simpan sebagai JPEG ke file baru di cache dir.
     * Foto kamera HP / galeri bisa sangat besar (misal 4000x3000px) - upload
     * dan proses YOLO/OCR tidak butuh resolusi sebesar itu, jadi kita kecilkan
     * dulu supaya upload lebih cepat dan tidak membebani server dev Flask.
     */
    fun resizeAndSaveJpeg(context: Context, bitmap: Bitmap, outputFile: File): File {
        val width = bitmap.width
        val height = bitmap.height
        val longestSide = maxOf(width, height)

        val finalBitmap = if (longestSide > MAX_DIMENSION) {
            val scale = MAX_DIMENSION.toFloat() / longestSide
            val newWidth = (width * scale).toInt()
            val newHeight = (height * scale).toInt()
            Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
        } else {
            bitmap
        }

        FileOutputStream(outputFile).use { out ->
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }

        if (finalBitmap !== bitmap) {
            finalBitmap.recycle()
        }

        return outputFile
    }
}
