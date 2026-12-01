package com.lingguang.toolkit

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * Minimal single-threaded HTTP server that serves an extracted bundle from
 * 127.0.0.1 so [PreviewActivity]'s WebView can load it over http:// instead
 * of file:// (module scripts + import.meta.url assets behave the same as
 * the packaged APK's file:///android_asset player).
 */
class LocalPreviewServer(private val root: File) {

    private var socket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private var acceptThread: Thread? = null

    val port: Int get() = socket?.localPort ?: -1

    fun start(): Int {
        val s = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        socket = s
        acceptThread = Thread {
            while (!s.isClosed) {
                try {
                    val conn = s.accept()
                    pool.execute { handle(conn) }
                } catch (e: Exception) {
                    if (!s.isClosed) e.printStackTrace()
                }
            }
        }.also { it.isDaemon = true; it.start() }
        return s.localPort
    }

    fun stop() {
        try { socket?.close() } catch (e: Exception) { /* already closed */ }
        pool.shutdownNow()
    }

    private fun handle(conn: Socket) {
        conn.use { c ->
            val reader = BufferedReader(InputStreamReader(c.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            // Consume headers.
            var line: String?
            while (reader.readLine().also { line = it } != null && line!!.isNotEmpty()) { /* skip */ }
            val rawPath = URLDecoder.decode(parts[1].substringBefore('?'), "UTF-8")
            val rel = rawPath.trimStart('/').ifBlank { "index.html" }
            val file = File(root, rel).canonicalFile
            if (!file.path.startsWith(root.canonicalPath) || !file.isFile) {
                writeResponse(c.getOutputStream(), 404, "text/plain", "Not found".toByteArray())
                return
            }
            val bytes = file.readBytes()
            writeResponse(c.getOutputStream(), 200, mimeFor(file.name), bytes)
        }
    }

    private fun writeResponse(out: OutputStream, code: Int, mime: String, body: ByteArray) {
        val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "Not Found"}\r\n" +
            "Content-Type: $mime\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "js", "mjs" -> "text/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        else -> "application/octet-stream"
    }
}

/** One server at a time, owned by the preview flow; stopped when the preview closes. */
object PreviewServerHolder {
    private var server: LocalPreviewServer? = null

    fun start(root: File): Int {
        server?.stop()
        val s = LocalPreviewServer(root)
        server = s
        return s.start()
    }

    fun stop() {
        server?.stop()
        server = null
    }
}
