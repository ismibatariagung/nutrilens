package com.nutrilens.app.ui.sensor

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.nutrilens.app.R
import com.nutrilens.app.data.model.LatestPerMetricResponse
import com.nutrilens.app.data.model.SensorReadingDto
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.ui.main.MainActivity
import com.nutrilens.app.util.InsetUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.round

/** SensorFragment.kt - konversi dari SensorActivity.kt (dulu Activity
 *  sendiri, dipindah antar-tab pakai Intent). Sekarang jadi salah satu tab
 *  ("Device") di MainActivity - lihat MainActivity.kt untuk bottom nav &
 *  pergantian tab. */
class SensorFragment : Fragment() {

    private lateinit var llKondisiTubuh: LinearLayout
    private lateinit var tvLimitGula: TextView
    private lateinit var tvLimitGaram: TextView
    private lateinit var tvLimitLemak: TextView
    private lateinit var tvBatasNote: TextView
    private lateinit var tvPembacaanTerakhirTitle: TextView
    private lateinit var llReadings: LinearLayout
    private lateinit var tvEmptyReadings: TextView

    // registerForActivityResult (bukan startActivity biasa) - supaya begitu
    // SensorMeasureActivity (Activity terpisah, BUKAN Fragment di alur ini)
    // selesai dengan RESULT_OK (pengukuran berhasil disimpan), Home juga
    // dipaksa refresh - lihat callback di bawah. Tab Device ini sendiri
    // SUDAH otomatis refresh lewat onResume() di bawah terlepas dari hasil
    // ini (Activity transition selalu memicu onResume), jadi launcher ini
    // KHUSUS untuk menutup celah refresh di Home.
    private val measureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            (activity as? MainActivity)?.refreshHomeDashboard()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.activity_sensor, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        InsetUtils.applyStatusBarTopPadding(view.findViewById(R.id.headerContainer))

        llKondisiTubuh = view.findViewById(R.id.llKondisiTubuh)
        tvLimitGula = view.findViewById(R.id.tvLimitGula)
        tvLimitGaram = view.findViewById(R.id.tvLimitGaram)
        tvLimitLemak = view.findViewById(R.id.tvLimitLemak)
        tvBatasNote = view.findViewById(R.id.tvBatasNote)
        tvPembacaanTerakhirTitle = view.findViewById(R.id.tvPembacaanTerakhirTitle)
        llReadings = view.findViewById(R.id.llReadings)
        tvEmptyReadings = view.findViewById(R.id.tvEmptyReadings)

        view.findViewById<View>(R.id.btnUkur).setOnClickListener {
            measureLauncher.launch(Intent(requireContext(), SensorMeasureActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        loadKondisiTubuh()
        loadDailyLimit()
        loadReadings()
    }

    private fun loadKondisiTubuh() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.sensorApi.getLatestPerMetric()
                if (response.isSuccessful && response.body() != null) {
                    renderKondisiTubuh(response.body()!!)
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal memuat kondisi tubuh: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderKondisiTubuh(data: LatestPerMetricResponse) {
        llKondisiTubuh.removeAllViews()

        // Gula Darah
        val gula = data.gula_darah
        val gulaStatus = statusForGds(gula?.value)
        llKondisiTubuh.addView(
            buildMetricRow(
                iconRes = R.drawable.ic_droplet,
                iconBgRes = R.drawable.bg_icon_box_cream,
                title = "Gula Darah",
                valueText = if (gula != null) "${formatNum(gula.value)} mg/dL" else "Belum diukur",
                dateText = if (gula != null) formatDateTime(gula.measured_at) else "",
                status = gulaStatus,
                thresholdText = "Batas: ≥140"
            )
        )

        // Tekanan Darah
        val tekanan = data.tekanan_darah
        val tekananStatus = statusForTekanan(tekanan?.sistolik, tekanan?.diastolik)
        llKondisiTubuh.addView(
            buildMetricRow(
                iconRes = R.drawable.ic_monitor,
                iconBgRes = R.drawable.bg_icon_box_red,
                title = "Tekanan Darah",
                valueText = if (tekanan != null) "${tekanan.sistolik}/${tekanan.diastolik} mmHg" else "Belum diukur",
                dateText = if (tekanan != null) formatDateTime(tekanan.measured_at) else "",
                status = tekananStatus,
                thresholdText = "Batas: ≥130/80"
            )
        )

        // Kolesterol
        val kolesterol = data.kolesterol
        val kolesterolStatus = statusForKolesterol(kolesterol?.value)
        llKondisiTubuh.addView(
            buildMetricRow(
                iconRes = R.drawable.ic_pulse,
                iconBgRes = R.drawable.bg_icon_box_cream,
                title = "Kolesterol Total",
                valueText = if (kolesterol != null) "${formatNum(kolesterol.value)} mg/dL" else "Belum diukur",
                dateText = if (kolesterol != null) formatDateTime(kolesterol.measured_at) else "",
                status = kolesterolStatus,
                thresholdText = "Batas: ≥200",
                isLast = true
            )
        )
    }

    private data class StatusInfo(val label: String, val bgRes: Int, val textColor: Int)

    private fun statusForGds(value: Double?): StatusInfo {
        if (value == null) return StatusInfo("-", R.drawable.bg_pill_green, ContextCompat.getColor(requireContext(), R.color.abu_teks))
        return when {
            value >= 200 -> StatusInfo("TINGGI", R.drawable.bg_pill_red, ContextCompat.getColor(requireContext(), R.color.merah_pill_teks))
            value >= 140 -> StatusInfo("WASPADA", R.drawable.bg_pill_yellow, ContextCompat.getColor(requireContext(), R.color.kuning_pill_teks))
            else -> StatusInfo("NORMAL", R.drawable.bg_pill_green, ContextCompat.getColor(requireContext(), R.color.hijau_pill_teks))
        }
    }

    private fun statusForTekanan(sistolik: Int?, diastolik: Int?): StatusInfo {
        if (sistolik == null || diastolik == null) return StatusInfo("-", R.drawable.bg_pill_green, ContextCompat.getColor(requireContext(), R.color.abu_teks))
        // Ambang TUNGGAL 130/80 mmHg sesuai flowchart "Penentuan batas
        // konsumsi garam" (Kemenkes) - SAMA PERSIS dengan threshold
        // $td_tinggi di daily_limit.php (backend, penentu batas garam
        // 1500mg vs 5000mg).
        return if (sistolik >= 130 || diastolik >= 80) {
            StatusInfo("TINGGI", R.drawable.bg_pill_red, ContextCompat.getColor(requireContext(), R.color.merah_pill_teks))
        } else {
            StatusInfo("NORMAL", R.drawable.bg_pill_green, ContextCompat.getColor(requireContext(), R.color.hijau_pill_teks))
        }
    }

    private fun statusForKolesterol(value: Double?): StatusInfo {
        if (value == null) return StatusInfo("-", R.drawable.bg_pill_green, ContextCompat.getColor(requireContext(), R.color.abu_teks))
        // Ambang TUNGGAL 200 mg/dL sesuai flowchart "Penentuan batas
        // konsumsi lemak" - SAMA PERSIS dengan threshold $kolesterol_tinggi
        // di daily_limit.php.
        return if (value >= 200) {
            StatusInfo("TINGGI", R.drawable.bg_pill_red, ContextCompat.getColor(requireContext(), R.color.merah_pill_teks))
        } else {
            StatusInfo("NORMAL", R.drawable.bg_pill_green, ContextCompat.getColor(requireContext(), R.color.hijau_pill_teks))
        }
    }

    private fun buildMetricRow(
        iconRes: Int,
        iconBgRes: Int,
        title: String,
        valueText: String,
        dateText: String,
        status: StatusInfo,
        thresholdText: String,
        isLast: Boolean = false
    ): View {
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(12), dp(10), dp(12))
        }

        val iconBox = LinearLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setBackgroundResource(iconBgRes)
            gravity = Gravity.CENTER
        }
        iconBox.addView(ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            setImageResource(iconRes)
        })

        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        }
        textCol.addView(TextView(ctx).apply {
            text = title
            setTextColor(ContextCompat.getColor(ctx, R.color.abu_teks))
            textSize = 12f
        })
        textCol.addView(TextView(ctx).apply {
            text = valueText
            setTextColor(ContextCompat.getColor(ctx, R.color.teks_gelap))
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        if (dateText.isNotEmpty()) {
            textCol.addView(TextView(ctx).apply {
                text = dateText
                setTextColor(ContextCompat.getColor(ctx, R.color.abu_teks))
                textSize = 11f
            })
        }

        val statusCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        statusCol.addView(TextView(ctx).apply {
            text = status.label
            setTextColor(status.textColor)
            textSize = 11f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(10), dp(3), dp(10), dp(3))
            setBackgroundResource(status.bgRes)
        })
        statusCol.addView(TextView(ctx).apply {
            text = thresholdText
            setTextColor(ContextCompat.getColor(ctx, R.color.abu_teks))
            textSize = 10f
            gravity = Gravity.END
            setPadding(0, dp(4), 0, 0)
        })

        row.addView(iconBox)
        row.addView(textCol)
        row.addView(statusCol)

        if (!isLast) {
            val wrapper = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            wrapper.addView(row)
            wrapper.addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                    marginStart = dp(10); marginEnd = dp(10)
                }
                setBackgroundColor(ContextCompat.getColor(ctx, R.color.abu_border))
            })
            return wrapper
        }
        return row
    }

    private fun loadDailyLimit() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.dashboardApi.getDashboard()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    tvLimitGula.text = "${formatNum(body.daily_limit.gula_g)}g"
                    tvLimitGaram.text = "${formatNum(body.daily_limit.garam_g)}g"
                    tvLimitLemak.text = "${formatNum(body.daily_limit.lemak_g)}g"

                    val warnings = body.health_warnings
                    if (warnings.isNotEmpty()) {
                        tvBatasNote.text = warnings.joinToString("\n") { "↘ $it" }
                        tvBatasNote.visibility = View.VISIBLE
                    } else {
                        tvBatasNote.visibility = View.GONE
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal memuat batas harian: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadReadings() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.sensorApi.listReadings(10)
                if (response.isSuccessful && response.body() != null) {
                    val readings = response.body()!!.readings
                    if (readings.isNotEmpty()) {
                        tvPembacaanTerakhirTitle.text = "RIWAYAT PENGUKURAN"
                    }
                    renderReadings(readings)
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Gagal memuat riwayat: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderReadings(readings: List<SensorReadingDto>) {
        llReadings.removeAllViews()
        if (readings.isEmpty()) {
            tvEmptyReadings.visibility = View.VISIBLE
            return
        }
        tvEmptyReadings.visibility = View.GONE

        for (reading in readings) {
            llReadings.addView(buildReadingRow(reading))
        }
    }

    /** Satu entri metrik di dalam satu reading (biasanya 1 reading = 1 metrik,
     *  tapi struktur ini tetap mendukung kalau suatu saat 1 reading berisi >1
     *  metrik sekaligus, mis. device kombo). */
    private data class MetricEntry(
        val iconRes: Int,
        val iconBgRes: Int,
        val title: String,
        val valueText: String,
        val status: StatusInfo
    )

    private fun metricEntriesForReading(reading: SensorReadingDto): List<MetricEntry> {
        val entries = mutableListOf<MetricEntry>()
        reading.gula_darah_mgdl?.let { value ->
            entries.add(
                MetricEntry(
                    iconRes = R.drawable.ic_droplet,
                    iconBgRes = R.drawable.bg_icon_box_cream,
                    title = "Gula Darah",
                    valueText = "${formatNum(value)} mg/dL",
                    status = statusForGds(value)
                )
            )
        }
        if (reading.tekanan_sistolik != null && reading.tekanan_diastolik != null) {
            entries.add(
                MetricEntry(
                    iconRes = R.drawable.ic_monitor,
                    iconBgRes = R.drawable.bg_icon_box_red,
                    title = "Tekanan Darah",
                    valueText = "${reading.tekanan_sistolik}/${reading.tekanan_diastolik} mmHg",
                    status = statusForTekanan(reading.tekanan_sistolik, reading.tekanan_diastolik)
                )
            )
        }
        reading.kolesterol_total_mgdl?.let { value ->
            entries.add(
                MetricEntry(
                    iconRes = R.drawable.ic_pulse,
                    iconBgRes = R.drawable.bg_icon_box_cream,
                    title = "Kolesterol Total",
                    valueText = "${formatNum(value)} mg/dL",
                    status = statusForKolesterol(value)
                )
            )
        }
        return entries
    }

    /** Kartu riwayat: tanggal+waktu pengukuran di atas, lalu satu baris per
     *  metrik yang ada di reading ini - masing-masing menampilkan JENIS
     *  pengukuran (ikon+judul), NILAI ASLI dari alat (bukan cuma status),
     *  dan status (normal/waspada/tinggi) di ujung kanan. */
    private fun buildReadingRow(reading: SensorReadingDto): View {
        val ctx = requireContext()
        val entries = metricEntriesForReading(reading)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_input_box)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        // Tanggal & waktu pengukuran - SEKALI di atas kartu (satu reading =
        // satu momen pengukuran, meski struktur di atas tetap mendukung
        // >1 metrik per reading kalau device kirim gabungan sekaligus).
        card.addView(TextView(ctx).apply {
            text = formatDateTime(reading.measured_at)
            setTextColor(ContextCompat.getColor(ctx, R.color.abu_teks))
            textSize = 12f
        })

        entries.forEachIndexed { index, entry ->
            val metricRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }

            val iconBox = LinearLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                setBackgroundResource(entry.iconBgRes)
                gravity = Gravity.CENTER
            }
            iconBox.addView(ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                setImageResource(entry.iconRes)
            })

            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12)
                }
            }
            textCol.addView(TextView(ctx).apply {
                text = entry.title
                setTextColor(ContextCompat.getColor(ctx, R.color.teks_gelap))
                textSize = 14f
            })
            // Nilai ASLI dari alat (mis. "145 mg/dL", "130/85 mmHg") - BUKAN
            // cuma label status.
            textCol.addView(TextView(ctx).apply {
                text = entry.valueText
                setTextColor(ContextCompat.getColor(ctx, R.color.teks_gelap))
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })

            val statusView = TextView(ctx).apply {
                text = (if (entry.status.label == "NORMAL") "✓ " else "⚠ ") + entry.status.label
                setTextColor(entry.status.textColor)
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }

            metricRow.addView(iconBox)
            metricRow.addView(textCol)
            metricRow.addView(statusView)
            card.addView(metricRow)
        }

        return card
    }

    /**
     * Backend menyimpan measured_at sebagai UTC "naive" (sama seperti scanned_at
     * di Food Diary). Sebelumnya keempat fungsi di bawah ini langsung membaca
     * jam mentahnya tanpa konversi ke zona waktu perangkat, sehingga jam/label
     * waktu (Pagi/Siang/Sore/Malam) yang tampil di halaman Sensor salah.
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

    private fun formatTimeOnly(isoString: String?): String {
        val parsed = parseUtcIso(isoString) ?: return ""
        val fmt = SimpleDateFormat("HH.mm", Locale.getDefault())
        fmt.timeZone = java.util.TimeZone.getDefault()
        return fmt.format(parsed)
    }

    private fun formatDateTime(isoString: String?): String {
        val parsed = parseUtcIso(isoString) ?: return ""
        val fmt = SimpleDateFormat("EEEE, d MMM yyyy - HH.mm", Locale("id", "ID"))
        fmt.timeZone = java.util.TimeZone.getDefault()
        return fmt.format(parsed)
    }

    private fun formatNum(value: Double): String {
        val rounded = round(value * 10) / 10.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
