package com.nutrilens.app.ui.chat

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.nutrilens.app.R
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.notifications.MealReminderSettingsDialog
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.ui.scan.ScanMode
import com.nutrilens.app.util.ImageUtils
import com.nutrilens.app.util.InsetUtils
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.use
import java.io.File
import java.io.FileOutputStream

/**
 * ChatFragment.kt - layar Chatbot Interaktif. Dihost di fragmentContainer
 * PERSIS seperti 4 tab lain (lihat MainActivity.Tab.CHAT), dibuka lewat
 * fabChat (tombol mengambang, lihat activity_main.xml) - BUKAN lewat
 * bottom nav, supaya partial_bottom_nav.xml yang sudah ada tidak perlu
 * dirombak.
 *
 * Alur foto: pengguna lampirkan foto -> dikirim ke api/chat/send.php ->
 * server balas caption + suggested_scan_mode ('packaged'/'non_packaged') ->
 * ChatAdapter menampilkan tombol "Buka Hasil Scan" yang, kalau ditekan,
 * decode base64 foto itu balik jadi file lokal lalu memanggil
 * MainActivity.openScanResultForChat() - dari situ SELURUH pipeline
 * scan/GGL/Nutri-Level/simpan-ke-Food-Diary berjalan PERSIS seperti alur
 * Scan biasa (ScanResultFragment yang sudah ada, TIDAK diubah).
 */
class ChatFragment : Fragment() {

    private lateinit var rvChat: RecyclerView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: MaterialButton
    private lateinit var ivAttachImage: ImageView
    private lateinit var ivBack: ImageView
    private lateinit var ivReminderSettings: ImageView
    private lateinit var ivClearHistory: ImageView
    private lateinit var progressSending: ProgressBar
    private lateinit var llAttachmentPreview: View
    private lateinit var ivAttachmentPreview: ImageView
    private lateinit var ivRemoveAttachment: ImageView

    private lateinit var adapter: ChatAdapter

    /** File foto lokal yang sedang dilampirkan (belum dikirim), null kalau tidak ada. */
    private var pendingImageFile: File? = null

    private var isLoadingHistory = false
    private var hasMoreHistory = true
    private var oldestLoadedId: Int? = null

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) attachImage(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_chat, container, false)
    }

    /**
     * onHiddenChanged() - MainActivity.showTab() pindah tab lewat
     * hide()/show() (fragment TETAP HIDUP, tidak di-destroy - lihat
     * catatan besar di MainActivity.kt), jadi onViewCreated() HANYA
     * terpanggil sekali (saat tab Chat pertama kali dibuka sepanjang
     * sesi app). Override ini yang membuat sapaan proaktif tetap muncul
     * SETIAP KALI pengguna pindah KEMBALI ke tab Chat (bukan cuma di
     * pembukaan pertama) - konsisten dengan cara HomeFragment me-refresh
     * dashboard lewat pola yang sama.
     */
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) {
            checkProactiveGreeting(historyWasEmpty = adapter.itemCount == 0)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        InsetUtils.applyStatusBarTopPadding(view.findViewById(R.id.headerContainer))
        // WAJIB - lihat catatan panjang di InsetUtils.applyImeAndNavigationBarBottomPadding().
        // Tanpa ini, bar input (EditText+tombol kirim) di bagian bawah layar
        // Chat tertutup keyboard begitu etMessage difokus/mulai diketik -
        // dengan ini, bar input otomatis terangkat ke atas persis setinggi
        // keyboard yang muncul.
        InsetUtils.applyImeAndNavigationBarBottomPadding(view.findViewById(R.id.llInputBar))

        rvChat = view.findViewById(R.id.rvChat)
        etMessage = view.findViewById(R.id.etMessage)
        btnSend = view.findViewById(R.id.btnSend)
        ivAttachImage = view.findViewById(R.id.ivAttachImage)
        ivBack = view.findViewById(R.id.ivBack)
        ivReminderSettings = view.findViewById(R.id.ivReminderSettings)
        ivClearHistory = view.findViewById(R.id.ivClearHistory)
        progressSending = view.findViewById(R.id.progressSending)
        llAttachmentPreview = view.findViewById(R.id.llAttachmentPreview)
        ivAttachmentPreview = view.findViewById(R.id.ivAttachmentPreview)
        ivRemoveAttachment = view.findViewById(R.id.ivRemoveAttachment)

        val layoutManager = LinearLayoutManager(requireContext())
        rvChat.layoutManager = layoutManager
        adapter = ChatAdapter { imageBase64, mode -> openScanResultFromChatImage(imageBase64, mode) }
        rvChat.adapter = adapter

        // Muat riwayat lebih lama saat scroll mendekati atas (item pertama
        // kelihatan) - pola load-more sederhana, cukup untuk volume chat
        // wajar (bukan ribuan pesan).
        rvChat.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy < 0 && layoutManager.findFirstVisibleItemPosition() <= 2) {
                    loadOlderHistory()
                }
            }
        })

        ivBack.setOnClickListener {
            (requireActivity() as MainActivity).switchToTab(MainActivity.Tab.HOME)
        }
        ivReminderSettings.setOnClickListener {
            MealReminderSettingsDialog.show(requireContext())
        }
        ivClearHistory.setOnClickListener { confirmClearHistory() }
        // Begitu keyboard muncul (etMessage fokus), pesan-pesan terakhir bisa
        // "kelihatan mentok" di belakang keyboard sesaat sebelum padding IME
        // di atas selesai diterapkan - dorong scroll ke pesan paling bawah
        // lagi supaya percakapan terbaru tetap kelihatan, bukan tersembunyi
        // di balik keyboard. Delay singkat = pola yang sama dipakai
        // ScanResultFragment untuk etFoodName (nunggu padding IME kelar dulu).
        etMessage.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && adapter.itemCount > 0) {
                rvChat.postDelayed({
                    if (isAdded) rvChat.scrollToPosition(adapter.itemCount - 1)
                }, 250)
            }
        }

        ivAttachImage.setOnClickListener { pickImageLauncher.launch("image/*") }
        ivRemoveAttachment.setOnClickListener { clearPendingImage() }
        btnSend.setOnClickListener { sendMessage() }

        loadInitialHistory()
    }

    // ==== Riwayat ====

    private fun loadInitialHistory() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.chatApi.getHistory(beforeId = null, limit = 30)
                if (response.isSuccessful) {
                    val body = response.body()
                    val messages = body?.messages.orEmpty()
                    adapter.submitInitial(messages)
                    hasMoreHistory = body?.has_more ?: false
                    oldestLoadedId = messages.firstOrNull()?.id
                    if (messages.isNotEmpty()) rvChat.scrollToPosition(messages.size - 1)
                    // Sapaan PROAKTIF dari server - lihat checkProactiveGreeting().
                    // Server SEKARANG SELALU membuat sapaan baru tiap dipanggil
                    // (tidak lagi dibatasi sekali per hari - supaya mudah
                    // didemokan berkali-kali) dan hasilnya EPHEMERAL (tidak
                    // ikut tersimpan permanen, cuma tampil sekali di layar ini).
                    checkProactiveGreeting(historyWasEmpty = messages.isEmpty())
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal memuat riwayat chat: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * checkProactiveGreeting() - inilah yang membuat chatbot "bicara
     * duluan" begitu halaman chat dibuka (bukan cuma menunggu pasif) -
     * mis. "Ayo mulai sarapan dengan menu rendah gula ya, Kak" di pagi
     * hari kalau belum ada yang tercatat. Isinya dibuat Gemini berdasarkan
     * waktu saat ini & data pengguna (lihat api/chat/greeting.php), BUKAN
     * teks statis - jadi relevan setiap saat. Dipanggil SETIAP KALI
     * halaman ini dibuka/kembali terlihat (lihat onViewCreated() &
     * onHiddenChanged()) - server TIDAK LAGI membatasi sekali per hari,
     * SENGAJA selalu bikin sapaan baru + TIDAK menyimpannya permanen,
     * supaya mudah didemokan berulang kali tanpa perlu menunggu.
     */
    private fun checkProactiveGreeting(historyWasEmpty: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.chatApi.getGreeting()
                if (response.isSuccessful) {
                    val greeting = response.body()?.greeting
                    if (greeting != null) {
                        adapter.append(greeting)
                        rvChat.scrollToPosition(adapter.itemCount - 1)
                    }
                }
            } catch (e: Exception) {
                // Gagal terhubung (mis. offline) - kalau riwayat memang benar-
                // benar kosong (pengguna baru/pertama kali), tetap tampilkan
                // sapaan lokal generik supaya layar tidak kosong total. Kalau
                // sudah ada riwayat, diamkan saja - riwayat yang ada sudah
                // cukup, tidak perlu Toast yang mengganggu untuk hal
                // sekunder seperti ini.
                if (historyWasEmpty) showLocalGreeting()
            }
        }
    }

    private fun loadOlderHistory() {
        if (isLoadingHistory || !hasMoreHistory) return
        val before = oldestLoadedId ?: return
        isLoadingHistory = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.chatApi.getHistory(beforeId = before, limit = 30)
                if (response.isSuccessful) {
                    val body = response.body()
                    val messages = body?.messages.orEmpty()
                    if (messages.isNotEmpty()) {
                        adapter.prependOlder(messages)
                        oldestLoadedId = messages.first().id
                    }
                    hasMoreHistory = body?.has_more ?: false
                }
            } catch (e: Exception) {
                // Diam-diam gagal - load-more, tidak perlu mengganggu dengan Toast.
            } finally {
                isLoadingHistory = false
            }
        }
    }

    private fun showLocalGreeting() {
        adapter.append(
            com.nutrilens.app.data.model.ChatMessageDto(
                id = -1,
                role = "assistant",
                message_text = "Halo! Aku NutriLens Assistant. Tanya apa saja soal pola makanmu, atau kirim foto label kemasan/piring makananmu - aku bantu periksa.",
                image_base64 = null,
                suggested_scan_mode = null,
                created_at = ""
            )
        )
    }

    // ==== Hapus riwayat chat ====

    private fun confirmClearHistory() {
        AlertDialog.Builder(requireContext())
            .setTitle("Hapus Riwayat Chat?")
            .setMessage("Semua percakapan dengan NutriLens Assistant akan dihapus permanen. Tindakan ini tidak bisa dibatalkan.")
            .setPositiveButton("Hapus") { _, _ -> clearHistory() }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun clearHistory() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.chatApi.clearHistory()
                if (response.isSuccessful) {
                    adapter.clearAll()
                    hasMoreHistory = false
                    oldestLoadedId = null
                    Toast.makeText(requireContext(), "Riwayat chat dihapus", Toast.LENGTH_SHORT).show()
                    // Sapaan proaktif DINAMIS (bukan teks statis) - server
                    // selalu bikin sapaan baru tiap dipanggil, jadi otomatis
                    // pas juga dipanggil di sini setelah riwayat dikosongkan.
                    checkProactiveGreeting(historyWasEmpty = true)
                } else {
                    Toast.makeText(requireContext(), "Gagal menghapus riwayat (${response.code()})", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal terhubung ke server: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ==== Lampirkan foto ====

    private fun attachImage(uri: Uri) {
        val bitmap = ImageUtils.loadBitmapFromUri(requireContext(), uri)
        if (bitmap == null) {
            Toast.makeText(requireContext(), "Gagal membaca foto yang dipilih", Toast.LENGTH_SHORT).show()
            return
        }
        val outFile = File(requireContext().cacheDir, "chat_attach_${System.currentTimeMillis()}.jpg")
        val saved = ImageUtils.resizeAndSaveJpeg(requireContext(), bitmap, outFile)
        pendingImageFile = saved
        ivAttachmentPreview.setImageBitmap(bitmap)
        llAttachmentPreview.visibility = View.VISIBLE
    }

    private fun clearPendingImage() {
        pendingImageFile = null
        llAttachmentPreview.visibility = View.GONE
    }

    // ==== Kirim pesan ====

    private fun sendMessage() {
        val text = etMessage.text.toString().trim()
        val imageFile = pendingImageFile

        if (text.isEmpty() && imageFile == null) return

        setSending(true)
        etMessage.setText("")
        val attachedImageForRequest = imageFile
        clearPendingImage()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val messageBody = text.toRequestBody("text/plain".toMediaTypeOrNull())
                val imagePart = attachedImageForRequest?.let { file ->
                    val requestFile = file.asRequestBody("image/jpeg".toMediaTypeOrNull())
                    MultipartBody.Part.createFormData("image", file.name, requestFile)
                }

                val response = ApiClient.chatApi.sendMessage(messageBody, imagePart)
                if (response.isSuccessful) {
                    val body = response.body()
                    if (body != null) {
                        adapter.append(body.user_message)
                        adapter.append(body.assistant_message)
                        rvChat.scrollToPosition(adapter.itemCount - 1)
                    }
                } else {
                    Toast.makeText(requireContext(), "Gagal mengirim pesan (${response.code()})", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal terhubung ke server: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                if (isAdded) setSending(false)
            }
        }
    }

    private fun setSending(sending: Boolean) {
        progressSending.visibility = if (sending) View.VISIBLE else View.GONE
        btnSend.isEnabled = !sending
        ivAttachImage.isEnabled = !sending
    }

    // ==== Buka hasil scan dari foto yang dikirim di chat ====

    private fun openScanResultFromChatImage(imageBase64: String, suggestedMode: String) {
        try {
            val bytes = Base64.decode(imageBase64, Base64.DEFAULT)
            val file = File(requireContext().cacheDir, "chat_scan_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { it.write(bytes) }

            val mode = if (suggestedMode == "packaged") ScanMode.PACKAGED else ScanMode.NON_PACKAGED
            (requireActivity() as MainActivity).openScanResultForChat(file.absolutePath, mode)
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Gagal membuka hasil scan: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}