package com.nutrilens.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import com.nutrilens.app.R
import com.nutrilens.app.data.model.FoodDiaryEntryDto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.round

/**
 * Builder satu-satunya untuk card item Food Diary (dipakai di Home dan
 * History) - supaya ukuran & tampilan DIJAMIN identik di kedua tempat,
 * bukan disalin manual dua kali yang gampang jadi tidak sinkron.
 *
 * Default text size 14sp untuk semua teks di card ini.
 */
object FoodDiaryCardBuilder {

    private const val TEXT_SIZE_SP = 14f
    private const val ICON_SIZE_DP = 36

    fun buildRow(context: Context, entry: FoodDiaryEntryDto, onClick: (FoodDiaryEntryDto) -> Unit): View {
        val accentColorRes = gradeColorRes(entry.nutri_level, entry.type)
        val accentColor = ContextCompat.getColor(context, accentColorRes)

        val card = MaterialCardView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(context, 12)
                // Sedikit margin kiri/kanan supaya bayangan kartu tidak "terpotong" oleh tepi induknya
                marginStart = dp(context, 2)
                marginEnd = dp(context, 2)
            }
            radius = dp(context, 16).toFloat()
            cardElevation = dp(context, 3).toFloat()
            strokeWidth = dp(context, 1)
            strokeColor = ContextCompat.getColor(context, R.color.card_stroke_default)
            setCardBackgroundColor(ContextCompat.getColor(context, R.color.white))
            // Pastikan konten anak (foto + border-nya) tidak ikut terpotong oleh batas kartu
            clipChildren = false
            clipToPadding = false
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick(entry) }
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
        }

        val thumbnailBitmap = decodeThumbnail(entry.image_base64)
        // Frame diberi ruang ekstra di sekeliling foto supaya border/stroke berwarna tidak terpotong
        val framePad = dp(context, 4)
        val thumbnailFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(context, ICON_SIZE_DP) + framePad * 2,
                dp(context, ICON_SIZE_DP) + framePad * 2
            )
            clipChildren = false
            clipToPadding = false
            setPadding(framePad, framePad, framePad, framePad)
        }
        val iconView: View = if (thumbnailBitmap != null) {
            // Ganti pendekatan: alih-alih andalkan ShapeableImageView + shape
            // API (masih menghasilkan "squircle" - kotak membulat, bukan
            // lingkaran penuh, meski sudah pakai RelativeCornerSize 50%),
            // potong bitmap-nya SENDIRI jadi lingkaran+cincin border lewat
            // Canvas (drawCircle + clipPath) - hasilnya sudah berupa piksel
            // lingkaran betulan, tidak bergantung sama sekali pada
            // kalkulasi corner-radius library yang ternyata tidak akurat
            // di project ini.
            val circularBitmap = createCircularBitmapWithBorder(
                context, thumbnailBitmap, ICON_SIZE_DP, accentColor, borderWidthDp = 2
            )
            ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(dp(context, ICON_SIZE_DP), dp(context, ICON_SIZE_DP)).apply {
                    gravity = Gravity.CENTER
                }
                setImageBitmap(circularBitmap)
            }
        } else {
            LinearLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(dp(context, ICON_SIZE_DP), dp(context, ICON_SIZE_DP)).apply {
                    gravity = Gravity.CENTER
                }
                background = ContextCompat.getDrawable(context, R.drawable.bg_badge_circle)?.mutate()?.apply {
                    setTint(accentColor)
                }
                gravity = Gravity.CENTER
                addView(TextView(context).apply {
                    text = if (entry.type == "packaged") "K" else "N"
                    setTextColor(ContextCompat.getColor(context, R.color.white))
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    textSize = TEXT_SIZE_SP
                })
            }
        }
        thumbnailFrame.addView(iconView)

        // Badge kecil grade (A/B/C/D) "mengambang" di tepi foto - ukuran
        // dikembalikan ke 18dp (14dp kemarin kegantengan-teksnya kekecilan),
        // TAPI posisinya didorong lebih jauh ke luar (-8dp, bukan cuma -2dp)
        // supaya badge menempel di TEPI lingkaran foto (bertumpu di sudut
        // kotak pembungkus, di luar area lingkaran itu sendiri) alih-alih
        // menjorok masuk ke tengah foto dan menutupi seperempat lingkarannya.
        if (!entry.nutri_level.isNullOrEmpty()) {
            val badgeSize = dp(context, 18)
            val badgeOutwardPush = dp(context, 8)
            thumbnailFrame.addView(TextView(context).apply {
                layoutParams = FrameLayout.LayoutParams(badgeSize, badgeSize).apply {
                    gravity = Gravity.BOTTOM or Gravity.END
                    marginEnd = -badgeOutwardPush
                    bottomMargin = -badgeOutwardPush
                }
                text = entry.nutri_level
                gravity = Gravity.CENTER
                textSize = 9f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.white))
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(accentColor)
                    setStroke(dp(context, 2), ContextCompat.getColor(context, R.color.white))
                }
                elevation = dp(context, 2).toFloat()
            })
        }

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(context, 10)
            }
        }
        textCol.addView(TextView(context).apply {
            text = entry.food_name
            setTextColor(ContextCompat.getColor(context, R.color.teks_gelap))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            textSize = TEXT_SIZE_SP
        })
        textCol.addView(TextView(context).apply {
            text = formatTime(entry.scanned_at)
            setTextColor(ContextCompat.getColor(context, R.color.abu_teks))
            textSize = TEXT_SIZE_SP
        })

        // Ringkasan GGL sederhana: "Gu:x|Ga:x|L:x", teks abu-abu polos di sisi kanan
        val tvSummary = TextView(context).apply {
            text = "Gu:${formatNum(entry.gula_g)}|Ga:${formatNum(entry.garam_g)}|L:${formatNum(entry.lemak_g)}"
            setTextColor(ContextCompat.getColor(context, R.color.abu_teks))
            textSize = TEXT_SIZE_SP
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(context, 8) }
        }

        row.addView(thumbnailFrame)
        row.addView(textCol)
        row.addView(tvSummary)
        card.addView(row)
        return card
    }

    /** Warna aksen kartu & bingkai foto berdasarkan Nutri-Level (A/B/C/D), fallback ke jenis makanan. */
    private fun gradeColorRes(nutriLevel: String?, type: String): Int = when (nutriLevel?.uppercase()) {
        "A" -> R.color.grade_a
        "B" -> R.color.grade_b
        "C" -> R.color.grade_c
        "D" -> R.color.grade_d
        else -> if (type == "packaged") R.color.hijau_tua else R.color.grade_b
    }

    fun buildDateHeader(context: Context, dateStr: String): View {
        return TextView(context).apply {
            text = "FOOD DIARY | ${formatDateHeader(dateStr)}"
            textSize = TEXT_SIZE_SP
            setTextColor(ContextCompat.getColor(context, R.color.abu_teks))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(context, 16)
                bottomMargin = dp(context, 8)
            }
        }
    }

    private fun formatDateHeader(dateStr: String): String {
        return try {
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dateStr)
            SimpleDateFormat("d MMMM yyyy", Locale("id", "ID")).format(parsed!!)
        } catch (_: Exception) {
            dateStr
        }
    }

    private fun decodeThumbnail(base64: String?): Bitmap? {
        if (base64.isNullOrEmpty()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * createCircularBitmapWithBorder() - potong `source` jadi bitmap lingkaran
     * berdiameter [diameterDp] (center-crop dulu ke bujur sangkar persis
     * seperti ScaleType.CENTER_CROP, baru di-clip lingkaran lewat Canvas),
     * plus gambar cincin border [borderColor] di atasnya. Hasilnya SUDAH
     * berupa piksel bulat sungguhan - tidak bergantung pada shape/corner API
     * ImageView manapun, jadi dijamin bulat sempurna di semua kondisi.
     */
    private fun createCircularBitmapWithBorder(
        context: Context,
        source: Bitmap,
        diameterDp: Int,
        borderColor: Int,
        borderWidthDp: Int
    ): Bitmap {
        val diameterPx = dp(context, diameterDp)
        val borderPx = dp(context, borderWidthDp).toFloat()
        val radius = diameterPx / 2f

        val output = Bitmap.createBitmap(diameterPx, diameterPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Center-crop source ke bujur sangkar dulu (sama seperti perilaku
        // ScaleType.CENTER_CROP) sebelum digambar ke kanvas lingkaran.
        val srcSize = minOf(source.width, source.height)
        val srcX = (source.width - srcSize) / 2
        val srcY = (source.height - srcSize) / 2
        val srcRect = Rect(srcX, srcY, srcX + srcSize, srcY + srcSize)
        val dstRect = RectF(0f, 0f, diameterPx.toFloat(), diameterPx.toFloat())

        val clipPath = Path().apply {
            addCircle(radius, radius, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        canvas.restore()

        if (borderPx > 0f) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderPx
                color = borderColor
            }
            // Radius ring digeser masuk setengah ketebalan garis supaya
            // stroke-nya tidak terpotong tepi bitmap.
            canvas.drawCircle(radius, radius, radius - borderPx / 2f, strokePaint)
        }

        return output
    }

    /**
     * Backend menyimpan scanned_at sebagai UTC "naive" (mis. "2026-07-29T17:37:00").
     * Sebelumnya waktu ini langsung ditampilkan apa adanya tanpa dikonversi ke zona
     * waktu lokal perangkat, sehingga jam yang muncul salah/tidak sesuai (mis.
     * terlihat mundur beberapa jam dari waktu sebenarnya di WITA/WIB).
     */
    private fun parseUtcIso(isoString: String?): Date? {
        if (isoString.isNullOrEmpty()) return null
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
            fmt.parse(isoString.take(19))
        } catch (_: Exception) {
            null
        }
    }

    /** Tanggal lokal (perangkat) "yyyy-MM-dd" dari timestamp UTC - dipakai untuk grup & filter tanggal. */
    fun localDateOf(isoString: String?): String? {
        val date = parseUtcIso(isoString) ?: return null
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = java.util.TimeZone.getDefault()
        return fmt.format(date)
    }

    private fun formatTime(isoString: String?): String {
        val parsed = parseUtcIso(isoString) ?: return ""
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        fmt.timeZone = java.util.TimeZone.getDefault()
        return fmt.format(parsed)
    }

    private fun formatNum(value: Double): String {
        val rounded = round(value * 10) / 10.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
