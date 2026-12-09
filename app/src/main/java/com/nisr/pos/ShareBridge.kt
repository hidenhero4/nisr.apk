package com.nisr.pos

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

class ShareBridge(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun isAvailable(): Boolean = true

    @JavascriptInterface
    fun shareImage(dataUrl: String, fileName: String): Boolean {
        return try {
            val (mime, bytes) = decodePayload(dataUrl, "image/png")
            val safeName = sanitizeName(fileName.ifBlank { "nisr-invoice.png" })
            val dir = File(context.cacheDir, "shared")
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, safeName)
            FileOutputStream(outFile).use { it.write(bytes) }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "مشاركة الفاتورة").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            mainHandler.post { context.startActivity(chooser) }
            true
        } catch (_: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun saveBase64(dataUrlOrBase64: String, fileName: String, mimeType: String): Boolean {
        return try {
            val (detectedMime, bytes) = decodePayload(
                dataUrlOrBase64,
                mimeType.ifBlank { "application/octet-stream" }
            )
            val safeName = sanitizeName(fileName.ifBlank { "nisr-export-${System.currentTimeMillis()}" })
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, detectedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Nisr")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dlDir.exists()) dlDir.mkdirs()
                val outFile = File(dlDir, safeName)
                FileOutputStream(outFile).use { it.write(bytes) }
            }
            mainHandler.post {
                Toast.makeText(context, "تم حفظ الملف في التنزيلات: $safeName", Toast.LENGTH_LONG).show()
            }
            true
        } catch (_: Exception) {
            mainHandler.post {
                Toast.makeText(context, "تعذّر حفظ الملف", Toast.LENGTH_SHORT).show()
            }
            false
        }
    }

    private fun decodePayload(raw: String, fallbackMime: String): Pair<String, ByteArray> {
        val comma = raw.indexOf(',')
        return if (raw.startsWith("data:") && comma > 0) {
            val header = raw.substring(5, comma)
            val mime = header.substringBefore(';').ifBlank { fallbackMime }
            val b64 = raw.substring(comma + 1)
            mime to Base64.decode(b64, Base64.DEFAULT)
        } else {
            fallbackMime to Base64.decode(raw, Base64.DEFAULT)
        }
    }

    private fun sanitizeName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80).ifBlank { "nisr-file" }
    }
}
