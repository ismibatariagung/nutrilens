package com.nutrilens.app.ui.sensor

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.View
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.nutrilens.app.R
import com.nutrilens.app.bluetooth.BluetoothDeviceManager
import com.nutrilens.app.data.model.SensorReadingRequest
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.util.SensorSimulator
import kotlinx.coroutines.launch

class SensorMeasureActivity : AppCompatActivity(), BluetoothDeviceManager.Listener {

    private enum class Metric(val label: String) {
        GULA_DARAH("Gula Darah"),
        TEKANAN_DARAH("Tekanan Darah"),
        KOLESTEROL("Kolesterol")
    }

    private lateinit var tvSelectedMetric: TextView
    private lateinit var tvInstruction: TextView
    private lateinit var tvPreviewGulaLabel: TextView
    private lateinit var tvPreviewGula: TextView
    private lateinit var tvPreviewTekanan: TextView
    private lateinit var tvPreviewKolesterol: TextView
    private lateinit var progressCountdown: ProgressBar
    private lateinit var tvCountdown: TextView
    private lateinit var llBeforeMeasure: View
    private lateinit var btnDevice: MaterialButton
    private lateinit var tvBatal: TextView
    private lateinit var llAfterMeasure: View
    private lateinit var btnSimpan: MaterialButton
    private lateinit var btnBatalMeasure: MaterialButton

    private var selectedMetric = Metric.GULA_DARAH
    private var countDownTimer: CountDownTimer? = null

    // Nilai lama (dari pengukuran sebelumnya) untuk ditampilkan redup di preview
    private var oldGula: Double? = null
    private var oldSistolik: Int? = null
    private var oldDiastolik: Int? = null
    private var oldKolesterol: Double? = null

    // Nilai baru hasil pengukuran kali ini (null sampai selesai diukur)
    private var newGula: Double? = null
    private var newSistolik: Int? = null
    private var newDiastolik: Int? = null
    private var newKolesterol: Double? = null

    // ==== Bluetooth (KHUSUS Gula Darah) ====
    // Socket/koneksi Bluetooth SENDIRI sekarang hidup di BluetoothDeviceManager
    // (singleton, BUKAN field di Activity ini lagi) - supaya BERTAHAN lepas
    // dari layar ini (lihat catatan panjang di BluetoothDeviceManager.kt).
    // Activity ini cuma nge-listen status-nya lewat implements Listener di
    // atas, attach() di onCreate() dan detach() di onDestroy() - BUKAN
    // disconnect().
    private var bluetoothAdapter: BluetoothAdapter? = null

    // Izin BLUETOOTH_CONNECT WAJIB diminta lewat runtime permission dialog
    // di Android 12/API 31 ke atas - dideklarasikan di AndroidManifest.xml
    // SAJA TIDAK CUKUP (beda dari BLUETOOTH/BLUETOOTH_ADMIN versi lama).
    // Tanpa ini, bondedDevices/connect() melempar SecurityException dan
    // app force-close - persis crash yang dilaporkan user di HP lain
    // (Android 12+) yang belum pernah kasih izin ini sebelumnya.
    private val requestBluetoothConnectPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            BluetoothDeviceManager.connect(bluetoothAdapter)
        } else {
            Toast.makeText(
                this,
                "Izin Bluetooth diperlukan untuk terhubung ke alat pengukur gula darah.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        // Di bawah Android 12 (API < 31), BLUETOOTH_CONNECT belum ada -
        // izin BLUETOOTH/BLUETOOTH_ADMIN di manifest sudah cukup (granted
        // otomatis saat install), tidak perlu dialog runtime sama sekali.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val COUNTDOWN_SECONDS = 15
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_sensor_measure)
        com.nutrilens.app.util.InsetUtils.applyNavigationBarBottomPadding(findViewById(R.id.rootContainer))

        tvSelectedMetric = findViewById(R.id.tvSelectedMetric)
        tvInstruction = findViewById(R.id.tvInstruction)
        tvPreviewGulaLabel = findViewById(R.id.tvPreviewGulaLabel)
        tvPreviewGula = findViewById(R.id.tvPreviewGula)
        tvPreviewTekanan = findViewById(R.id.tvPreviewTekanan)
        tvPreviewKolesterol = findViewById(R.id.tvPreviewKolesterol)
        progressCountdown = findViewById(R.id.progressCountdown)
        tvCountdown = findViewById(R.id.tvCountdown)
        llBeforeMeasure = findViewById(R.id.llBeforeMeasure)
        btnDevice = findViewById(R.id.btnDevice)
        tvBatal = findViewById(R.id.tvBatal)
        llAfterMeasure = findViewById(R.id.llAfterMeasure)
        btnSimpan = findViewById(R.id.btnSimpan)
        btnBatalMeasure = findViewById(R.id.btnBatalMeasure)

        progressCountdown.max = COUNTDOWN_SECONDS
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
        // attach() BUKAN connect() - lihat catatan di BluetoothDeviceManager.kt.
        // Status koneksi yang SUDAH ADA dari sesi sebelumnya (kalau ada)
        // disinkronkan manual ke tampilan lewat syncBluetoothButtonState()
        // di startMetricSelection() di bawah - attach() sendiri cuma
        // daftar buat callback-callback BARU ke depannya.
        BluetoothDeviceManager.attach(this)

        findViewById<View>(R.id.btnSelectMetric).setOnClickListener { showMetricPicker(it) }
        tvBatal.setOnClickListener { finish() }
        btnBatalMeasure.setOnClickListener { finish() }
        btnSimpan.setOnClickListener { saveAndFinish() }
        btnDevice.setOnClickListener { onConnectDeviceClicked() }

        loadPreviousValues()
    }

    private fun loadPreviousValues() {
        lifecycleScope.launch {
            try {
                val response = ApiClient.sensorApi.getLatestPerMetric()
                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    oldGula = body.gula_darah?.value
                    oldSistolik = body.tekanan_darah?.sistolik
                    oldDiastolik = body.tekanan_darah?.diastolik
                    oldKolesterol = body.kolesterol?.value
                }
            } catch (_: Exception) {
                // biarkan tetap "—" kalau gagal ambil nilai lama, tidak fatal
            } finally {
                updatePreviewDisplay()
                startMetricSelection(Metric.GULA_DARAH)
            }
        }
    }

    private fun showMetricPicker(anchor: View) {
        val popup = PopupMenu(this, anchor)
        Metric.values().forEach { popup.menu.add(it.label) }
        popup.setOnMenuItemClickListener { item ->
            val metric = Metric.values().first { it.label == item.title }
            startMetricSelection(metric)
            true
        }
        popup.show()
    }

    /**
     * Dipanggil saat metrik dipilih dari dropdown. TIDAK langsung mengukur
     * apapun (beda dari versi sebelumnya) - cuma menyiapkan tampilan dan
     * mereset progress. Pengukuran baru mulai saat tombol "Connect to
     * Device" ditekan (lihat onConnectDeviceClicked()).
     */
    private fun startMetricSelection(metric: Metric) {
        countDownTimer?.cancel()

        selectedMetric = metric
        tvSelectedMetric.text = metric.label

        progressCountdown.progress = 0
        tvCountdown.text = "0/$COUNTDOWN_SECONDS Detik"
        progressCountdown.visibility = if (metric == Metric.GULA_DARAH) View.INVISIBLE else View.VISIBLE
        tvCountdown.visibility = progressCountdown.visibility

        if (metric == Metric.GULA_DARAH) {
            // Sinkronkan tampilan ke status koneksi Bluetooth yang SUNGGUHAN
            // ada sekarang (bisa saja SUDAH terhubung dari sesi sebelumnya -
            // lihat BluetoothDeviceManager) - bukan asumsi selalu "belum
            // terhubung" seperti sebelumnya.
            syncBluetoothButtonState(BluetoothDeviceManager.isConnected)
        } else {
            tvInstruction.text = "Tekan \"Connect to Device\" lalu lakukan pengukuran ${metric.label.lowercase()} sesuai prosedur pada alat tersebut."
            btnDevice.text = "Connect to Device"
            btnDevice.isEnabled = true
        }

        updatePreviewDisplay()
        updateActionButtons()
    }

    /** syncBluetoothButtonState() - satu-satunya tempat yang mengatur teks
     *  tombol & instruksi untuk metrik Gula Darah, dipanggil baik saat
     *  pindah ke metrik ini MAUPUN saat status koneksi berubah (lihat
     *  onConnectedChanged()) - supaya tombol "Connect to Device"/
     *  "Disconnect" SELALU cocok dengan status Bluetooth yang sungguhan,
     *  bukan cuma state lokal Activity ini. */
    private fun syncBluetoothButtonState(connected: Boolean) {
        btnDevice.isEnabled = true
        if (connected) {
            btnDevice.text = "Disconnect"
            tvInstruction.text = "Status: Terhubung ke ${BluetoothDeviceManager.TARGET_DEVICE_NAME}."
        } else {
            btnDevice.text = "Connect to Device"
            // Sesuai permintaan - kalau belum terhubung, cukup tulis "Medical
            // Device" saja, tidak perlu instruksi panjang seperti sebelumnya.
            tvInstruction.text = "Hubungkan alat dengan aplikasi menggunakan Bluetooth untuk memulai pengukuran"
        }
    }

    private fun onConnectDeviceClicked() {
        when (selectedMetric) {
            Metric.GULA_DARAH -> {
                if (BluetoothDeviceManager.isConnected) {
                    BluetoothDeviceManager.disconnect()
                } else {
                    hubungkanAlatGulaDarah()
                }
            }
            Metric.TEKANAN_DARAH, Metric.KOLESTEROL -> mulaiPengukuranDummy()
        }
    }

    // ===========================================================================
    // Tekanan Darah & Kolesterol - TETAP data dummy (SensorSimulator), TIDAK berubah
    // ===========================================================================
    private fun mulaiPengukuranDummy() {
        btnDevice.isEnabled = false
        countDownTimer?.cancel()
        countDownTimer = object : CountDownTimer(COUNTDOWN_SECONDS * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val elapsed = COUNTDOWN_SECONDS - (millisUntilFinished / 1000).toInt()
                progressCountdown.progress = elapsed
                tvCountdown.text = "$elapsed/$COUNTDOWN_SECONDS Detik"
            }

            override fun onFinish() {
                progressCountdown.progress = COUNTDOWN_SECONDS
                tvCountdown.text = "$COUNTDOWN_SECONDS/$COUNTDOWN_SECONDS Detik"
                when (selectedMetric) {
                    Metric.TEKANAN_DARAH -> {
                        val (sistolik, diastolik) = SensorSimulator.generateBloodPressure()
                        newSistolik = sistolik
                        newDiastolik = diastolik
                    }
                    Metric.KOLESTEROL -> newKolesterol = SensorSimulator.generateCholesterol()
                    else -> Unit
                }
                btnDevice.isEnabled = true
                updatePreviewDisplay()
                updateActionButtons()
            }
        }.start()
    }

    // ===========================================================================
    // Gula Darah - data SUNGGUHAN dari alat via Bluetooth (lewat BluetoothDeviceManager)
    // ===========================================================================

    @SuppressLint("MissingPermission")
    private fun hubungkanAlatGulaDarah() {
        // Cek & minta izin runtime DULU sebelum sentuh API Bluetooth apapun
        // (bondedDevices, createRfcommSocketToServiceRecord, connect - semua
        // butuh BLUETOOTH_CONNECT di Android 12+). Kalau belum diizinkan,
        // minta lewat dialog sistem lalu HENTIKAN eksekusi fungsi ini -
        // begitu user meng-izinkan, callback launcher akan panggil ulang
        // fungsi ini dari awal (lihat requestBluetoothConnectPermission).
        if (!hasBluetoothConnectPermission()) {
            requestBluetoothConnectPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        btnDevice.isEnabled = false
        BluetoothDeviceManager.connect(bluetoothAdapter)
    }

    // ==== BluetoothDeviceManager.Listener - callback dari koneksi yang
    // BERTAHAN lepas dari layar ini (lihat catatan di BluetoothDeviceManager.kt) ====

    override fun onStatusChanged(status: String) {
        if (selectedMetric == Metric.GULA_DARAH) tvInstruction.text = status
    }

    override fun onConnectedChanged(connected: Boolean) {
        if (selectedMetric == Metric.GULA_DARAH) {
            syncBluetoothButtonState(connected)
        }
        if (!connected) {
            Toast.makeText(this, "Terputus dari ${BluetoothDeviceManager.TARGET_DEVICE_NAME}.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Terhubung ke ${BluetoothDeviceManager.TARGET_DEVICE_NAME}!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onGlucoseReceived(glucose: Double) {
        newGula = glucose
        updatePreviewDisplay()
        updateActionButtons()
    }

    override fun onConnectError(message: String) {
        if (selectedMetric == Metric.GULA_DARAH) btnDevice.isEnabled = true
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    /** Metrik yang lagi dipilih ditampilkan terang (putih/bold), yang lain redup - dan
     * pakai nilai BARU kalau sudah selesai diukur, atau nilai LAMA kalau belum. */
    private fun updatePreviewDisplay() {
        val gulaValue = newGula ?: oldGula
        val tekananValue = if (newSistolik != null) "$newSistolik/$newDiastolik" else
            if (oldSistolik != null) "$oldSistolik/$oldDiastolik" else null
        val kolesterolValue = newKolesterol ?: oldKolesterol

        tvPreviewGula.text = gulaValue?.let { "${formatNum(it)}mg/dL" } ?: "—"
        tvPreviewTekanan.text = tekananValue?.let { "${it}mmHg" } ?: "—"
        tvPreviewKolesterol.text = kolesterolValue?.let { "${formatNum(it)}mg/dL" } ?: "—"

        val activeColor = getColor(R.color.white)
        val dimColor = android.graphics.Color.parseColor("#9CC7A2")

        tvPreviewGula.setTextColor(if (selectedMetric == Metric.GULA_DARAH) activeColor else dimColor)
        tvPreviewGulaLabel.setTextColor(if (selectedMetric == Metric.GULA_DARAH) activeColor else dimColor)
        tvPreviewTekanan.setTextColor(if (selectedMetric == Metric.TEKANAN_DARAH) activeColor else dimColor)
        tvPreviewKolesterol.setTextColor(if (selectedMetric == Metric.KOLESTEROL) activeColor else dimColor)
    }

    /** Tampilkan tombol Simpan+Batal kalau metrik yang SEDANG dipilih sudah punya
     * nilai baru hasil pengukuran; kalau belum, tampilkan tombol Connect to Device. */
    private fun updateActionButtons() {
        val hasNewValueForSelected = when (selectedMetric) {
            Metric.GULA_DARAH -> newGula != null
            Metric.TEKANAN_DARAH -> newSistolik != null
            Metric.KOLESTEROL -> newKolesterol != null
        }
        llBeforeMeasure.visibility = if (hasNewValueForSelected) View.GONE else View.VISIBLE
        llAfterMeasure.visibility = if (hasNewValueForSelected) View.VISIBLE else View.GONE
    }

    private fun saveAndFinish() {
        lifecycleScope.launch {
            try {
                val response = ApiClient.sensorApi.createReading(
                    SensorReadingRequest(
                        gula_darah_mgdl = newGula,
                        tekanan_sistolik = newSistolik,
                        tekanan_diastolik = newDiastolik,
                        kolesterol_total_mgdl = newKolesterol
                    )
                )
                if (response.isSuccessful) {
                    Toast.makeText(this@SensorMeasureActivity, "Hasil pengukuran tersimpan", Toast.LENGTH_SHORT).show()
                    // RESULT_OK - beri tahu SensorFragment (pemanggil) supaya
                    // bisa memaksa refresh dashboard Home juga (batas harian
                    // & banner GGL bergantung pada status TINGGI/NORMAL hasil
                    // pengukuran terakhir, lihat daily_limit.php) - bukan
                    // cuma refresh tab Device ini sendiri.
                    setResult(RESULT_OK)
                    finish()
                } else {
                    Toast.makeText(this@SensorMeasureActivity, "Gagal menyimpan (${response.code()})", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this@SensorMeasureActivity, "Gagal terhubung ke server: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun formatNum(value: Double): String {
        val rounded = kotlin.math.round(value * 10) / 10.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        // detach() SAJA - BUKAN disconnect(). Koneksi Bluetooth (kalau lagi
        // aktif) sengaja TETAP hidup di BluetoothDeviceManager walau layar
        // ini ditutup - lihat catatan panjang di BluetoothDeviceManager.kt.
        BluetoothDeviceManager.detach(this)
    }
}
