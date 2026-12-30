package com.reborn.launcher.net

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.reborn.launcher.data.MediaFiles
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread

object MediaImport {
    /** Validates the stream and saves it under the given name. Returns a message for the user. */
    fun save(context: Context, name: String, input: InputStream, length: Long = -1L): String {
        if (name !in listOf(MediaFiles.CAR, MediaFiles.BACKGROUND, MediaFiles.VOICE)) return "Unknown file"
        val limit = 15L * 1024 * 1024
        if (length > limit) return "File is larger than 15 MB"
        val temp = File.createTempFile("upload", ".tmp", context.cacheDir)
        try {
            var total = 0L
            temp.outputStream().use { out ->
                val buffer = ByteArray(16384)
                while (length < 0 || total < length) {
                    val want = if (length < 0) buffer.size else minOf(buffer.size.toLong(), length - total).toInt()
                    val n = input.read(buffer, 0, want)
                    if (n < 0) break
                    total += n
                    if (total > limit) return "File is larger than 15 MB"
                    out.write(buffer, 0, n)
                }
            }
            if (length >= 0 && total != length) return "Upload was interrupted"
            if (name == MediaFiles.CAR) {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(temp.absolutePath, options)
                if (options.outWidth <= 0) return "Not a readable image"
            } else {
                val duration = durationMs(temp) ?: return "Not a readable audio file"
                if (duration > 20_500) return "Audio must be 20 seconds or shorter"
            }
            temp.copyTo(MediaFiles.file(context, name), overwrite = true)
            return "Saved"
        } catch (e: Exception) {
            return "Failed: ${e.message}"
        } finally {
            temp.delete()
        }
    }

    private fun durationMs(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (e: Exception) {
            null
        } finally {
            retriever.release()
        }
    }
}

class UploadServer(private val context: Context) {
    private val token = UUID.randomUUID().toString().take(8)
    private var server: ServerSocket? = null

    /** Returns the URL to open on the phone, or null if there is no network. */
    fun start(): String? {
        val ip = localIp() ?: return null
        val socket = runCatching { ServerSocket(8080) }.getOrElse { ServerSocket(0) }
        server = socket
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                thread(isDaemon = true) { runCatching { handle(client) } }
            }
        }
        return "http://$ip:${socket.localPort}/$token"
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun localIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedByDescending { it.name.startsWith("wlan") || it.name.startsWith("ap") }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (line.length < 4096) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) line.append(b.toChar())
        }
        return line.toString()
    }

    private fun handle(client: Socket) = client.use { socket ->
        socket.soTimeout = 20_000
        val input = socket.getInputStream().buffered()
        val request = readLine(input).split(" ")
        if (request.size < 2) return@use
        var length = 0L
        while (true) {
            val header = readLine(input)
            if (header.isEmpty()) break
            if (header.startsWith("Content-Length:", ignoreCase = true)) {
                length = header.substringAfter(':').trim().toLongOrNull() ?: 0L
            }
        }
        val (method, path) = request
        val body = when {
            method == "GET" && path == "/$token" -> page()
            method == "POST" && path.startsWith("/$token/") && length > 0 ->
                MediaImport.save(context, path.substringAfterLast('/'), input, length)
            else -> "Not found"
        }
        val bytes = body.toByteArray()
        val out = socket.getOutputStream()
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    private fun page(): String {
        val rows = listOf(
            Triple(MediaFiles.CAR, "Car image", "image/*"),
            Triple(MediaFiles.BACKGROUND, "Background audio (max 20 s)", "audio/*"),
            Triple(MediaFiles.VOICE, "Voice greeting (max 20 s)", "audio/*")
        ).joinToString("") { (name, label, accept) ->
            "<p>$label<br><input type='file' accept='$accept' onchange=\"send(this,'$name')\"></p>"
        }
        return """<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
<body style="background:#08090C;color:#eee;font-family:sans-serif;padding:20px">
<h2>Reborn Launcher upload</h2>$rows<h3 id="status"></h3>
<script>
function send(el, name) {
  var s = document.getElementById('status');
  s.textContent = 'Uploading...';
  fetch(location.pathname + '/' + name, {method: 'POST', body: el.files[0]})
    .then(function (r) { return r.text(); })
    .then(function (t) { s.textContent = t; })
    .catch(function () { s.textContent = 'Upload failed'; });
}
</script>"""
    }
}

fun qrBitmap(text: String, size: Int = 512): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) {
        if (matrix.get(it % size, it / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
