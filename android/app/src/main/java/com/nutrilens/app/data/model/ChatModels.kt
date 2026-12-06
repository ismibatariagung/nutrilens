package com.nutrilens.app.data.model

/**
 * ChatModels.kt - DTO untuk fitur Chatbot Interaktif (api/chat/send.php,
 * api/chat/history.php). Mengikuti pola DTO lain di paket ini (data class
 * polos, nama field PERSIS sama dengan key JSON dari backend PHP - lihat
 * mis. HistoryModels.kt).
 */

data class ChatMessageDto(
    val id: Int,
    val role: String, // "user" | "assistant"
    val message_text: String?,
    val image_base64: String?,
    // "packaged" | "non_packaged" | null - HANYA terisi untuk pesan
    // assistant yang menanggapi foto (lihat ChatFragment untuk bagaimana
    // ini dipakai menampilkan chip "Buka sebagai hasil scan ...").
    val suggested_scan_mode: String?,
    val created_at: String
)

data class ChatSendResponse(
    val user_message: ChatMessageDto,
    val assistant_message: ChatMessageDto
)

data class ChatHistoryResponse(
    val messages: List<ChatMessageDto>,
    val has_more: Boolean
)

/** greeting null artinya belum perlu sapaan baru (sudah ada obrolan hari
 *  ini) - lihat api/chat/greeting.php. */
data class ChatGreetingResponse(
    val greeting: ChatMessageDto?
)

/** Dipakai MealReminderWorker (notifications/) untuk mengisi konten notifikasi. */
data class MealRecommendationResponse(
    val meal: String,
    val title: String,
    val body: String,
    val menu_items: List<String>
)