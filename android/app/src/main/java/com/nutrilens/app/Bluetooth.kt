package com.nutrilens.app


import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.io.BufferedReader
import java.io.InputStreamReader
import org.json.JSONObject

class Bluetooth : AppCompatActivity() {

    private var receiveThread: Thread? = null

    // UUID standar Serial Port Profile (SPP) untuk komunikasi RFCOMM
    private val mUUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bluetoothSocket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var isConnected = false

    // Variabel global untuk menampung nilai glukosa terakhir yang masuk
    private var nilaiGlucoseTerakhir: String = ""

    private lateinit var tvStatus: TextView
    private lateinit var tvDataGlucose: TextView
    private lateinit var btnConnect: Button
    private lateinit var btnSendBack: Button // Tambahan Tombol Kirim Kembali

    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bluetooth)

        tvStatus = findViewById(R.id.tvStatus)
        tvDataGlucose = findViewById(R.id.tvDataGlucose)
        btnConnect = findViewById(R.id.btnConnect)
        btnSendBack = findViewById(R.id.btnSendBack) // Inisialisasi tombol baru

        // Sembunyikan tombol kirim data di awal sebelum ada data masuk
        btnSendBack.visibility = View.GONE

        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter()

        btnConnect.setOnClickListener {
            if (!isConnected) {
                hubungkanAlat()
            } else {
                putuskanKoneksi()
            }
        }

        // Aksi ketika tombol Kirim Data diklik
        btnSendBack.setOnClickListener {
            if (nilaiGlucoseTerakhir.isNotEmpty()) {
                val resultIntent = Intent()
                // Masukkan data glucose ke dalam intent bawaan
                resultIntent.putExtra("GLUCOSE_RESULT", nilaiGlucoseTerakhir)
                setResult(Activity.RESULT_OK, resultIntent)

                // Tutup activity bluetooth dan kembali ke form utama
                finish()
            } else {
                Toast.makeText(this, "No glucose data has been obtained yet", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun hubungkanAlat() {
        if (bluetoothAdapter == null || !bluetoothAdapter!!.isEnabled) {
            Toast.makeText(this, "Turn on your phone's Bluetooth first!", Toast.LENGTH_SHORT).show()
            return
        }

        val pairedDevices: Set<BluetoothDevice>? = bluetoothAdapter?.bondedDevices
        var targetDevice: BluetoothDevice? = null

        pairedDevices?.forEach { device ->
            if (device.name == "Nutrilens-Device") {
                targetDevice = device
            }
        }

        if (targetDevice != null) {
            tvStatus.text = "Status: Connecting..."

            Thread {
                try {
                    bluetoothSocket = targetDevice!!.createRfcommSocketToServiceRecord(mUUID)
                    bluetoothSocket?.connect()
                    inputStream = bluetoothSocket?.inputStream
                    isConnected = true

                    Handler(Looper.getMainLooper()).post {
                        tvStatus.text = "Status: Connected"
                        tvStatus.setTextColor(resources.getColor(android.R.color.holo_green_light))
                        btnConnect.text = "Disconnect"
                        Toast.makeText(this, "Connected to Nutrilens Device!", Toast.LENGTH_SHORT).show()

                        mulaiMenerimaData()
                    }
                } catch (e: IOException) {
                    e.printStackTrace()
                    Handler(Looper.getMainLooper()).post {
                        tvStatus.text = "Status: Connection Failed"
                        tvStatus.setTextColor(resources.getColor(android.R.color.holo_red_light))
                        Toast.makeText(this, "Connection failed, try again.", Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
        } else {
            Toast.makeText(this, "'Nutrilens-Device' is not paired on your phone!", Toast.LENGTH_LONG).show()
        }
    }

    private fun mulaiMenerimaData() {

        receiveThread = Thread {

            try {

                val reader = BufferedReader(
                    InputStreamReader(inputStream)
                )

                while (isConnected) {

                    val line = reader.readLine()

                    if (line.isNullOrBlank()) {
                        continue
                    }

                    try {

                        val jsonObject = JSONObject(line)

                        val glucose =
                            jsonObject.getDouble("glucose")

                        Handler(Looper.getMainLooper()).post {

                            nilaiGlucoseTerakhir =
                                glucose.toString()

                            tvDataGlucose.text =
                                "Blood Glucose: $glucose mg/dL"

                            btnSendBack.visibility =
                                View.VISIBLE
                        }

                    } catch (e: Exception) {

                        e.printStackTrace()

                        Handler(Looper.getMainLooper()).post {

                            Toast.makeText(
                                this,
                                "Invalid JSON: $line",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }

            } catch (e: IOException) {

                e.printStackTrace()

                Handler(Looper.getMainLooper()).post {

                    putuskanKoneksi()
                }
            }
        }

        receiveThread?.start()
    }

//    private fun mulaiMenerimaData() {
//        val buffer = ByteArray(1024)
//        var bytes: Int
//
//        Thread {
//            while (isConnected) {
//                try {
//                    bytes = inputStream?.read(buffer) ?: 0
//                    if (bytes > 0) {
//                        // Menghilangkan whitespace atau karakter baris baru (\n atau \r) dari sensor
//                        val dataMasuk = String(buffer, 0, bytes).trim()
//
//                        Handler(Looper.getMainLooper()).post {
//                            nilaiGlucoseTerakhir = dataMasuk
//                            tvDataGlucose.text = "Blood Glucose: $dataMasuk mg/dL"
//
//                            // Munculkan tombol kirim data ke form utama setelah data sukses diterima
//                            btnSendBack.visibility = View.VISIBLE
//                        }
//                    }
//                } catch (e: IOException) {
//                    e.printStackTrace()
//                    Handler(Looper.getMainLooper()).post { putuskanKoneksi() }
//                    break
//                }
//            }
//        }.start()
//    }

//    private fun putuskanKoneksi() {
//        try {
//            isConnected = false
//            inputStream?.close()
//            bluetoothSocket?.close()
//
//            tvStatus.text = "Status: Disconnected"
//            tvStatus.setTextColor(resources.getColor(android.R.color.holo_red_light))
//            tvDataGlucose.text = "Waiting data from the device..."
//            btnConnect.text = "Connect to device"
//            btnSendBack.visibility = View.GONE // Sembunyikan kembali tombol
//        } catch (e: IOException) {
//            e.printStackTrace()
//        }
//    }

    private fun putuskanKoneksi() {

        try {

            isConnected = false

            receiveThread?.interrupt()

            inputStream?.close()
            bluetoothSocket?.close()

            tvStatus.text = "Status: Disconnected"

            tvStatus.setTextColor(
                resources.getColor(
                    android.R.color.holo_red_light
                )
            )

            tvDataGlucose.text =
                "Waiting data from the device..."

            btnConnect.text =
                "Connect to device"

            btnSendBack.visibility =
                View.GONE

        } catch (e: IOException) {

            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        putuskanKoneksi()
    }
}