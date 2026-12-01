package com.nutrilens.app.ui.history

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.nutrilens.app.R
import com.nutrilens.app.data.model.FoodDiaryEntryDto
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.util.InsetUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** HistoryFragment.kt - konversi dari HistoryActivity.kt (dulu Activity
 *  sendiri, dipindah antar-tab pakai Intent). Sekarang jadi salah satu tab
 *  di MainActivity - lihat MainActivity.kt untuk bottom nav & pergantian
 *  tab. */
class HistoryFragment : Fragment() {

    private lateinit var etSearch: EditText
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var scrollView: NestedScrollView
    private lateinit var llGroups: LinearLayout
    private lateinit var progressBarMore: ProgressBar
    private lateinit var tvEmpty: TextView
    private lateinit var tabs: Map<String, TextView>
    private lateinit var btnPickDate: View
    private lateinit var rowSelectedDate: View
    private lateinit var tvSelectedDate: TextView
    private lateinit var btnClearDate: View

    private var currentRange = "all"
    private var currentSearch: String? = null
    private var currentDate: String? = null
    private var nextBefore: String? = null
    private var hasMore = true
    private var isLoading = false
    private var lastRenderedDate: String? = null

    // Entry yang sudah diambil dari server tapi belum ditampilkan sebagai card.
    // Tujuannya: sekali fetch bisa dapat banyak entry, tapi kita render sedikit
    // dulu supaya halaman cepat muncul. Sisanya baru dirender bertahap saat
    // user scroll, tanpa perlu request ulang ke server.
    private val pendingEntries = ArrayDeque<Pair<FoodDiaryEntryDto, String>>()
    private val initialRenderCount = 6
    private val renderBatchCount = 8

    private val apiDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val displayDateFormat = SimpleDateFormat("d MMMM yyyy", Locale("id", "ID"))

    // Data sudah pernah dimuat sekali (fragment ini di-hide bukan di-destroy
    // saat pindah tab) - hindari fetch ulang tiap kali balik ke tab History
    // kalau belum ada perubahan; cukup di onCreateView pertama kali.
    private var initialLoadDone = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_history, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        InsetUtils.applyStatusBarTopPadding(view.findViewById(R.id.headerContainer))

        etSearch = view.findViewById(R.id.etSearch)
        swipeRefresh = view.findViewById(R.id.swipeRefresh)
        scrollView = view.findViewById(R.id.scrollView)
        llGroups = view.findViewById(R.id.llGroups)
        progressBarMore = view.findViewById(R.id.progressBarMore)
        tvEmpty = view.findViewById(R.id.tvEmpty)
        btnPickDate = view.findViewById(R.id.btnPickDate)
        rowSelectedDate = view.findViewById(R.id.rowSelectedDate)
        tvSelectedDate = view.findViewById(R.id.tvSelectedDate)
        btnClearDate = view.findViewById(R.id.btnClearDate)

        tabs = mapOf(
            "all" to view.findViewById(R.id.tabSemua),
            "month" to view.findViewById(R.id.tabBulan),
            "week" to view.findViewById(R.id.tabMinggu),
            "day" to view.findViewById(R.id.tabHari)
        )

        tabs.forEach { (range, tabView) ->
            tabView.setOnClickListener { selectRange(range) }
        }
        highlightTab("all")

        btnPickDate.setOnClickListener { showDatePicker() }
        btnClearDate.setOnClickListener { clearDateFilter() }

        // Swipe-to-refresh - tarik ke bawah dari atas daftar History untuk
        // muat ulang dari halaman pertama, pakai filter/pencarian yang lagi
        // aktif (SAMA seperti resetAndLoad() yang juga dipanggil saat ganti
        // tab/tanggal). Spinner-nya otomatis berhenti di loadNextPage()
        // (blok finally) begitu request selesai - lihat catatan di sana.
        swipeRefresh.setColorSchemeResources(R.color.hijau_muda, R.color.hijau_tua)
        swipeRefresh.setOnRefreshListener { resetAndLoad() }

        etSearch.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                currentSearch = etSearch.text.toString().trim().ifEmpty { null }
                resetAndLoad()
                true
            } else {
                false
            }
        }

        scrollView.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { v, _, scrollY, _, _ ->
                val childHeight = v.getChildAt(0).height
                val visibleHeight = v.height
                if (scrollY + visibleHeight >= childHeight - dp(200)) {
                    if (pendingEntries.isNotEmpty()) {
                        // Masih ada data hasil fetch sebelumnya yang belum
                        // ditampilkan -> render batch berikutnya, tidak perlu request lagi.
                        renderNextBatch(renderBatchCount)
                    } else if (hasMore && !isLoading) {
                        loadNextPage()
                    }
                }
            }
        )

        if (!initialLoadDone) {
            initialLoadDone = true
            resetAndLoad()
        }
    }

    private fun selectRange(range: String) {
        val dateWasActive = currentDate != null
        currentDate = null
        rowSelectedDate.visibility = View.GONE
        if (range == currentRange && !dateWasActive) return
        currentRange = range
        highlightTab(range)
        resetAndLoad()
    }

    private fun showDatePicker() {
        val cal = Calendar.getInstance()
        currentDate?.let {
            try {
                cal.time = apiDateFormat.parse(it) ?: cal.time
            } catch (_: Exception) { /* pakai tanggal hari ini */ }
        }
        DatePickerDialog(
            requireContext(),
            { _, year, month, dayOfMonth ->
                val picked = Calendar.getInstance().apply { set(year, month, dayOfMonth, 0, 0, 0) }
                currentDate = apiDateFormat.format(picked.time)
                tvSelectedDate.text = displayDateFormat.format(picked.time)
                rowSelectedDate.visibility = View.VISIBLE
                // Tanggal spesifik menggantikan filter rentang (Semua/Bulan/Minggu/Hari)
                highlightTab("")
                resetAndLoad()
            },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.maxDate = System.currentTimeMillis()
            show()
        }
    }

    private fun clearDateFilter() {
        currentDate = null
        rowSelectedDate.visibility = View.GONE
        highlightTab(currentRange)
        resetAndLoad()
    }

    private fun highlightTab(activeRange: String) {
        tabs.forEach { (range, tabView) ->
            if (range == activeRange) {
                tabView.setBackgroundResource(R.drawable.bg_badge_a)
                tabView.setTextColor(ContextCompat.getColor(requireContext(), R.color.white))
            } else {
                tabView.setBackgroundResource(R.drawable.bg_input_box)
                tabView.setTextColor(ContextCompat.getColor(requireContext(), R.color.teks_gelap))
            }
        }
    }

    private fun resetAndLoad() {
        llGroups.removeAllViews()
        pendingEntries.clear()
        nextBefore = null
        hasMore = true
        lastRenderedDate = null
        tvEmpty.visibility = View.GONE
        loadNextPage(isFirstPage = true)
    }

    private fun loadNextPage(isFirstPage: Boolean = false) {
        if (isLoading) return
        isLoading = true
        progressBarMore.visibility = View.VISIBLE

        // "Hari" HARUS berarti tanggal hari ini menurut jam perangkat saat ini -
        // bukan rentang "24 jam terakhir sejak kapan pengecekan dilakukan" seperti
        // sebelumnya. Begitu juga filter tanggal spesifik: harus cocok tanggal LOKAL
        // itu persis, bukan tanggal UTC mentah dari server.
        val targetDate: String? = when {
            currentDate != null -> currentDate
            currentRange == "day" -> apiDateFormat.format(Date())
            else -> null
        }
        // Kalau ada target tanggal spesifik, minta "all" ke backend (supaya tidak
        // ikut kena bug batas hari di server) dan biarkan CLIENT yang menyaring
        // persis ke tanggal lokal yang benar.
        val effectiveRange = if (targetDate != null) "all" else currentRange

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.historyApi.getHistory(
                    search = currentSearch,
                    range = effectiveRange,
                    date = null,
                    before = nextBefore,
                    daysPerPage = 5
                )
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    val allEntries = body.groups.flatMap { it.entries }

                    var passedTargetDate = false
                    for (entry in allEntries) {
                        val entryLocalDate = com.nutrilens.app.util.FoodDiaryCardBuilder.localDateOf(entry.scanned_at)
                            ?: continue
                        if (targetDate != null) {
                            when {
                                entryLocalDate == targetDate -> pendingEntries.addLast(entry to entryLocalDate)
                                entryLocalDate < targetDate -> passedTargetDate = true
                                // entryLocalDate > targetDate: data lebih baru dari target (jarang terjadi), lewati
                            }
                        } else {
                            pendingEntries.addLast(entry to entryLocalDate)
                        }
                    }

                    nextBefore = body.next_before
                    hasMore = body.has_more && !passedTargetDate

                    // Kalau sedang menyaring 1 tanggal spesifik dan halaman ini belum
                    // menghasilkan apa pun, otomatis lanjut ke halaman berikutnya
                    // (user tidak perlu scroll manual menembus banyak data lama).
                    if (targetDate != null && !passedTargetDate && hasMore && pendingEntries.isEmpty() && llGroups.childCount == 0) {
                        isLoading = false
                        loadNextPage(isFirstPage)
                        return@launch
                    }

                    // Tampilkan card sedikit dulu supaya halaman cepat muncul, terutama
                    // kalau riwayatnya sudah banyak. Sisa entry di antrian baru dirender
                    // saat user scroll (lihat renderNextBatch & scroll listener).
                    renderNextBatch(if (isFirstPage) initialRenderCount else renderBatchCount)

                    if (isFirstPage && llGroups.childCount == 0 && pendingEntries.isEmpty() && !hasMore) {
                        tvEmpty.visibility = View.VISIBLE
                    }

                    // Kalau card yang baru dirender belum cukup memenuhi layar, scroll
                    // tidak akan pernah ter-trigger (NestedScrollView tidak scrollable),
                    // jadi sisa data di antrian tidak akan pernah muncul. Isi terus
                    // sampai kontennya melebihi tinggi layar (atau datanya habis).
                    fillViewportIfNeeded()
                } else {
                    Toast.makeText(requireContext(), "Gagal memuat riwayat (${response.code()})", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal terhubung ke server: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                isLoading = false
                progressBarMore.visibility = View.GONE
                // Aman dipanggil selalu (bukan cuma saat ditrigger swipe) -
                // set isRefreshing=false saat sudah false itu no-op, tidak
                // memicu animasi apa pun.
                swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun renderNextBatch(count: Int) {
        var rendered = 0
        while (rendered < count && pendingEntries.isNotEmpty()) {
            val (entry, entryLocalDate) = pendingEntries.removeFirst()
            renderEntry(entry, entryLocalDate)
            rendered++
        }
    }

    // Dipanggil setelah setiap render supaya list selalu dalam kondisi bisa
    // di-scroll. Kalau tidak, OnScrollChangeListener tidak akan pernah
    // ter-trigger sehingga sisa data di antrian (atau halaman berikutnya)
    // tidak akan pernah muncul.
    private fun fillViewportIfNeeded() {
        scrollView.post {
            if (!isAdded) return@post
            val child = scrollView.getChildAt(0) ?: return@post
            if (child.height > scrollView.height) return@post // sudah cukup, bisa discroll

            if (pendingEntries.isNotEmpty()) {
                renderNextBatch(renderBatchCount)
                fillViewportIfNeeded()
            } else if (hasMore && !isLoading) {
                loadNextPage()
            }
        }
    }

    private fun renderEntry(entry: FoodDiaryEntryDto, entryLocalDate: String) {
        if (entryLocalDate != lastRenderedDate) {
            llGroups.addView(com.nutrilens.app.util.FoodDiaryCardBuilder.buildDateHeader(requireContext(), entryLocalDate))
            lastRenderedDate = entryLocalDate
        }
        llGroups.addView(
            com.nutrilens.app.util.FoodDiaryCardBuilder.buildRow(requireContext(), entry) { clickedEntry ->
                startActivity(FoodDiaryDetailActivity.newIntent(requireContext(), clickedEntry))
            }
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}