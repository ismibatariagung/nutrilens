package com.nutrilens.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.UUID

object BluetoothDeviceManager {

    private val bluetoothUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    const val TARGET_DEVICE_NAME = "Nutrilens-Device"

    interface Listener {
        fun onStatusChanged(status: String)
        fun onConnectedChanged(connected: Boolean)
        fun onGlucoseReceived(glucose: Double)
        fun onConnectError(message: String)
    }

    private var listener: Listener? = null

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var receiveThread: Thread? = null

    var isConnected: Boolean = false
        private set

    fun attach(listener: Listener) {
        this.listener = listener
    }

    fun detach(listener: Listener) {
        if (this.listener === listener) {
            this.listener = null
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(adapter: BluetoothAdapter?) {
        if (isConnected) return // sudah terhubung - tidak perlu connect ulang

        if (adapter == null || adapter.isEnabled != true) {
            listener?.onConnectError("Nyalakan Bluetooth HP kamu dulu!")
            return
        }

        val pairedDevices: Set<BluetoothDevice>? = adapter.bondedDevices
        val targetDevice = pairedDevices?.firstOrNull { it.name == TARGET_DEVICE_NAME }
        if (targetDevice == null) {
            listener?.onConnectError("Alat '$TARGET_DEVICE_NAME' belum di-pairing di HP kamu!")
            return
        }

        listener?.onStatusChanged("Status: Menghubungkan ke $TARGET_DEVICE_NAME...")

        Thread {
            try {
                val newSocket = targetDevice.createRfcommSocketToServiceRecord(bluetoothUuid)
                newSocket.connect()
                socket = newSocket
                inputStream = newSocket.inputStream
                isConnected = true

                Handler(Looper.getMainLooper()).post {
                    listener?.onStatusChanged("Status: Terhubung. Menunggu data dari alat...")
                    listener?.onConnectedChanged(true)
                }
                listenForData()
            } catch (e: IOException) {
                Handler(Looper.getMainLooper()).post {
                    listener?.onStatusChanged("Status: Koneksi gagal, coba lagi.")
                    listener?.onConnectError("Koneksi gagal, coba lagi.")
                }
            }
        }.start()
    }

    private fun listenForData() {
        receiveThread = Thread {
            try {
                val reader = BufferedReader(InputStreamReader(inputStream))
                while (isConnected) {
                    val line = reader.readLine()
                    if (line == null) {
                        // readLine() null = EOF - sisi lain (alatnya) menutup
                        // koneksi, biasanya karena alat dimatikan/baterai habis.
                        Handler(Looper.getMainLooper()).post { disconnectInternal(userInitiated = false) }
                        break
                    }
                    if (line.isBlank()) continue

                    try {
                        val json = JSONObject(line)
                        val glucose = json.getDouble("glucose")
                        Handler(Looper.getMainLooper()).post {
                            listener?.onStatusChanged("Status: Data diterima dari $TARGET_DEVICE_NAME.")
                            listener?.onGlucoseReceived(glucose)
                        }
                    } catch (e: Exception) {
                        Handler(Looper.getMainLooper()).post {
                            listener?.onConnectError("Data dari alat tidak dikenali: $line")
                        }
                    }
                }
            } catch (e: IOException) {
                Handler(Looper.getMainLooper()).post { disconnectInternal(userInitiated = false) }
            }
        }
        receiveThread?.start()
    }

    /** disconnect() - dipanggil user sendiri lewat tombol "Disconnect". */
    fun disconnect() {
        disconnectInternal(userInitiated = true)
    }

    private fun disconnectInternal(userInitiated: Boolean) {
        if (!isConnected && socket == null) return
        isConnected = false
        try {
            receiveThread?.interrupt()
            inputStream?.close()
            socket?.close()
        } catch (e: IOException) {
            e.printStackTrace()
        } finally {
            inputStream = null
            socket = null
            receiveThread = null
            listener?.onConnectedChanged(false)
            listener?.onStatusChanged(
                if (userInitiated) "Medical Device" else "Status: Alat terputus (mati/di luar jangkauan)."
            )
        }
    }
}
