package com.linksaver.app.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * Minimal HTTP client built on HttpURLConnection.
 *
 * Why not OkHttp? The app deliberately has no third-party runtime dependencies so that it
 * builds offline with the cached Android toolchain. All three platforms serve plain
 * HTML + JSON over normal HTTPS redirects, which HttpURLConnection handles well.
 */
object HttpClient {
    // Desktop UA: WeChat article pages return the complete article (including videos) to it.
    const val UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    // iOS UA: used for Douyin/XHS share pages; both return their server-rendered data to mobile UAs.
    const val UA_IOS =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Mobile/15E148 Safari/604.1"
    // Android UA: used for MediaStore downloads and thumbnails.
    const val UA_ANDROID =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private const val MAX_HTML_BYTES = 24 * 1024 * 1024
    private const val DEFAULT_TIMEOUT_MS = 20_000

    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxRedirects: Int = 8,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): HttpResponse {
        val withGzip = LinkedHashMap(headers)
        if (withGzip.keys.none { it.equals("Accept-Encoding", ignoreCase = true) }) {
            withGzip["Accept-Encoding"] = "gzip"
        }
        open(url, withGzip, maxRedirects, timeoutMs).use { stream ->
            val body = readLimited(stream.input, MAX_HTML_BYTES)
            return HttpResponse(stream.finalUrl, stream.status, body, stream.contentType)
        }
    }

    /**
     * Opens a media URL and follows redirects. The caller owns the returned stream.
     * A non-2xx response closes the connection and throws [HttpStatusException].
     */
    fun openStream(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxRedirects: Int = 8,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): HttpStream = open(url, headers, maxRedirects, timeoutMs)

    private fun open(
        url: String,
        headers: Map<String, String>,
        maxRedirects: Int,
        timeoutMs: Int
    ): HttpStream {
        var current = url
        var redirects = 0
        while (true) {
            val connection = URL(current).openConnection() as? HttpURLConnection
                ?: throw IOException("不支持的链接协议")
            connection.instanceFollowRedirects = false
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.requestMethod = "GET"
            connection.useCaches = false

            val provided = headers.keys.map { it.lowercase() }.toSet()
            if ("user-agent" !in provided) connection.setRequestProperty("User-Agent", UA_ANDROID)
            if ("accept" !in provided) connection.setRequestProperty("Accept", "*/*")
            if ("accept-language" !in provided) {
                connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            }
            if ("accept-encoding" !in provided) connection.setRequestProperty("Accept-Encoding", "identity")
            if ("connection" !in provided) connection.setRequestProperty("Connection", "close")
            for ((key, value) in headers) connection.setRequestProperty(key, value)

            val status = try {
                connection.responseCode
            } catch (e: IOException) {
                connection.disconnect()
                throw e
            }

            val location = connection.getHeaderField("Location")
            if (status in 300..399 && status != 304 && !location.isNullOrBlank()) {
                connection.disconnect()
                if (redirects >= maxRedirects) throw IOException("重定向次数过多")
                val next = try {
                    URL(URL(current), location.trim().replace(" ", "%20"))
                } catch (e: Exception) {
                    throw IOException("服务器返回了无效的跳转地址")
                }
                // The app disallows cleartext traffic; upgrade a redirect target to HTTPS.
                current = if (next.protocol.equals("http", ignoreCase = true)) {
                    "https://" + next.toString().removePrefix("http://").removePrefix("HTTP://")
                } else {
                    next.toString()
                }
                redirects++
                continue
            }

            val encoding = connection.contentEncoding?.lowercase().orEmpty()
            val rawStream: InputStream? = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            if (status !in 200..299) {
                try {
                    rawStream?.close()
                } catch (_: Exception) {
                }
                connection.disconnect()
                throw HttpStatusException(status, current)
            }

            val stream: InputStream = when {
                rawStream == null -> ByteArrayInputStream(ByteArray(0))
                encoding.contains("gzip") -> GZIPInputStream(rawStream)
                else -> rawStream
            }
            val headerLength = connection.getHeaderField("Content-Length")?.toLongOrNull()
            // When gzip is transparently decoded, the header length no longer describes the bytes
            // the caller will read, so report "unknown" instead of lying about progress totals.
            val contentLength = if (encoding.contains("gzip")) -1L else (headerLength ?: -1L)
            return HttpStream(
                connection = connection,
                input = stream,
                finalUrl = current,
                status = status,
                contentType = connection.contentType,
                contentLength = contentLength
            )
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        var read: Int
        while (true) {
            read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IOException("服务器响应内容过大")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}

data class HttpResponse(
    val finalUrl: String,
    val status: Int,
    val body: ByteArray,
    val contentType: String?
) {
    fun text(): String = body.toString(Charsets.UTF_8)
}

class HttpStream(
    private val connection: HttpURLConnection,
    val input: InputStream,
    val finalUrl: String,
    val status: Int,
    val contentType: String?,
    val contentLength: Long
) : Closeable {
    override fun close() {
        try {
            input.close()
        } catch (_: Exception) {
        }
        connection.disconnect()
    }
}
