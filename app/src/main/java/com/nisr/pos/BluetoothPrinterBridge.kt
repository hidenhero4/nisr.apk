package com.nisr.pos

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class BluetoothPrinterBridge(
    private val context: Context,
    private val webView: WebView,
    private val onRequestBtPermission: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private fun adapter(): BluetoothAdapter? {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    private fun hasConnectPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    @JavascriptInterface
    fun isAvailable(): Boolean = adapter() != null

    @SuppressLint("MissingPermission")
    @JavascriptInterface
    fun listPaired(): String {
        val bt = adapter() ?: return JSONObject().put("error", "unsupported").toString()
        if (!hasConnectPermission()) {
            mainHandler.post { onRequestBtPermission() }
            return JSONObject().put("error", "permission").toString()
        }
        if (!bt.isEnabled) {
            return JSONObject().put("error", "off").toString()
        }
        return try {
            val arr = JSONArray()
            val bonded: Set<BluetoothDevice> = bt.bondedDevices ?: emptySet()
            for (d in bonded) {
                val major = d.bluetoothClass?.majorDeviceClass ?: 0
                arr.put(
                    JSONObject()
                        .put("name", d.name ?: "")
                        .put("address", d.address ?: "")
                        .put("major", major)
                )
            }
            JSONObject().put("devices", arr).toString()
        } catch (_: SecurityException) {
            mainHandler.post { onRequestBtPermission() }
            JSONObject().put("error", "permission").toString()
        } catch (_: Exception) {
            JSONObject().put("error", "error").toString()
        }
    }

    @SuppressLint("MissingPermission")
    @JavascriptInterface
    fun print(jobId: String, address: String, base64Bytes: String): Boolean {
        val bt = adapter()
        if (bt == null || !bt.isEnabled) {
            dispatchCallback(jobId, false, if (bt == null) "unsupported" else "off")
            return false
        }
        if (!hasConnectPermission()) {
            mainHandler.post { onRequestBtPermission() }
            dispatchCallback(jobId, false, "permission")
            return false
        }
        if (address.isBlank() || base64Bytes.isBlank()) {
            dispatchCallback(jobId, false, "invalid")
            return false
        }
        val payload = try {
            Base64.decode(base64Bytes, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            dispatchCallback(jobId, false, "decode")
            return false
        }

        executor.execute {
            var socket: BluetoothSocket? = null
            try {
                if (bt.isDiscovering) {
                    try {
                        bt.cancelDiscovery()
                    } catch (_: Exception) {
                    }
                }
                val device = bt.getRemoteDevice(address.trim())
                socket = openSocket(device)
                val out = socket.outputStream
                var offset = 0
                val chunkSize = 1024
                while (offset < payload.size) {
                    val len = minOf(chunkSize, payload.size - offset)
                    out.write(payload, offset, len)
                    out.flush()
                    offset += len
                    if (offset < payload.size) {
                        Thread.sleep(15)
                    }
                }
                Thread.sleep(120)
                dispatchCallback(jobId, true, "")
            } catch (se: SecurityException) {
                dispatchCallback(jobId, false, "permission")
            } catch (e: Exception) {
                dispatchCallback(jobId, false, e.message ?: "connect")
            } finally {
                try {
                    socket?.close()
                } catch (_: IOException) {
                }
            }
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun openSocket(device: BluetoothDevice): BluetoothSocket {
        return try {
            val secure = device.createRfcommSocketToServiceRecord(sppUuid)
            secure.connect()
            secure
        } catch (_: Exception) {
            val insecure = device.createInsecureRfcommSocketToServiceRecord(sppUuid)
            insecure.connect()
            insecure
        }
    }

    private fun dispatchCallback(jobId: String, ok: Boolean, msg: String) {
        val js = "try{if(typeof window.NisrPrinterCallback==='function')window.NisrPrinterCallback(${JSONObject.quote(jobId)},$ok,${JSONObject.quote(msg)});}catch(e){}"
        mainHandler.post {
            webView.evaluateJavascript(js, null)
        }
    }

    fun shutdown() {
        executor.shutdownNow()
    }
}
