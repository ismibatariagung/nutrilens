package com.nutrilens.app.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.nutrilens.app.R
import com.nutrilens.app.data.model.ChatMessageDto

/**
 * ChatAdapter.kt - RecyclerView adapter untuk daftar pesan chat. Dua tipe
 * item (bubble kanan untuk "user", bubble kiri untuk "assistant").
 *
 * Bubble assistant yang punya suggested_scan_mode (balasan atas foto yang
 * di-upload) menampilkan tombol "Buka Hasil Scan" - ditekan akan
 * memanggil onOpenScanResult dengan image_base64 milik PESAN USER
 * SEBELUMNYA (foto yang tadi diklasifikasi) + mode yang disarankan.
 * Dicari dari item sebelumnya di list (BUKAN disimpan terpisah) supaya
 * tetap berfungsi untuk pesan yang dimuat ulang dari riwayat
 * (api/chat/history.php), bukan cuma pesan yang baru saja dikirim.
 */
class ChatAdapter(
    private val onOpenScanResult: (imageBase64: String, mode: String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<ChatMessageDto>()

    companion object {
        private const val TYPE_USER = 1
        private const val TYPE_ASSISTANT = 2
    }

    fun submitInitial(messages: List<ChatMessageDto>) {
        items.clear()
        items.addAll(messages)
        notifyDataSetChanged()
    }

    fun prependOlder(messages: List<ChatMessageDto>) {
        items.addAll(0, messages)
        notifyItemRangeInserted(0, messages.size)
    }

    fun append(message: ChatMessageDto) {
        items.add(message)
        notifyItemInserted(items.size - 1)
    }

    /** clearAll() - dipakai fitur "Hapus Riwayat Chat" (lihat ChatFragment). */
    fun clearAll() {
        val size = items.size
        items.clear()
        notifyItemRangeRemoved(0, size)
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int =
        if (items[position].role == "user") TYPE_USER else TYPE_ASSISTANT

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_USER) {
            UserHolder(inflater.inflate(R.layout.item_chat_user, parent, false))
        } else {
            AssistantHolder(inflater.inflate(R.layout.item_chat_assistant, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        when (holder) {
            is UserHolder -> holder.bind(item)
            is AssistantHolder -> {
                // Foto yang sedang dibahas balasan ini (kalau ada) SELALU ada
                // di pesan "user" tepat sebelum bubble assistant ini - lihat
                // urutan penyimpanan di api/chat/send.php.
                val relatedImageBase64 = if (position > 0) items[position - 1].image_base64 else null
                holder.bind(item, relatedImageBase64, onOpenScanResult)
            }
        }
    }

    class UserHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvText: TextView = itemView.findViewById(R.id.tvMessageText)
        private val ivPhoto: ImageView = itemView.findViewById(R.id.ivMessagePhoto)

        fun bind(item: ChatMessageDto) {
            if (!item.message_text.isNullOrBlank()) {
                tvText.visibility = View.VISIBLE
                tvText.text = item.message_text
            } else {
                tvText.visibility = View.GONE
            }

            val bitmap = item.image_base64?.let { decodeThumbnail(it) }
            if (bitmap != null) {
                ivPhoto.visibility = View.VISIBLE
                ivPhoto.setImageBitmap(bitmap)
            } else {
                ivPhoto.visibility = View.GONE
            }
        }
    }

    class AssistantHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvText: TextView = itemView.findViewById(R.id.tvMessageText)
        private val btnOpenScan: MaterialButton = itemView.findViewById(R.id.btnOpenScanResult)

        fun bind(
            item: ChatMessageDto,
            relatedImageBase64: String?,
            onOpenScanResult: (String, String) -> Unit
        ) {
            tvText.text = item.message_text ?: ""

            val mode = item.suggested_scan_mode
            if (mode != null && relatedImageBase64 != null) {
                btnOpenScan.visibility = View.VISIBLE
                btnOpenScan.text = if (mode == "packaged") {
                    "📷 Buka Hasil Scan (Kemasan)"
                } else {
                    "🍽️ Buka Hasil Scan (Non-Kemasan)"
                }
                btnOpenScan.setOnClickListener { onOpenScanResult(relatedImageBase64, mode) }
            } else {
                btnOpenScan.visibility = View.GONE
                btnOpenScan.setOnClickListener(null)
            }
        }
    }
}

/** Thumbnail kecil saja (bukan resolusi penuh) - list chat bisa berisi banyak foto sekaligus. */
private fun decodeThumbnail(base64: String): Bitmap? = try {
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
} catch (e: Exception) {
    null
}