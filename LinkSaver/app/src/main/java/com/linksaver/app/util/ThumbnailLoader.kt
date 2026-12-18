package com.linksaver.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.linksaver.app.core.HttpClient
import com.linksaver.app.core.Platform
import com.linksaver.app.core.RequestHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Tiny image loader for list thumbnails.
 *
 * The app avoids Coil/Glide to keep the dependency set small; LazyColumn only requests visible
 * rows, results are down-sampled during decode and kept in a memory LruCache.
 */
object ThumbnailLoader {
    private const val MAX_DOWNLOAD_BYTES = 12 * 1024 * 1024
    private const val CACHE_BYTES = 24 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun load(url: String?, platform: Platform, maxSizePx: Int = 320): Bitmap? {
        if (url.isNullOrBlank()) return null
        val key = "${platform.name}:$url"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(key)?.let { return@withContext it }
            try {
                val stream = HttpClient.openStream(
                    url = url,
                    headers = RequestHeaders.forMedia(platform),
                    timeoutMs = 15_000
                )
                stream.use { media ->
                    val bytes = readLimited(media.input, MAX_DOWNLOAD_BYTES) ?: return@use null
                    val bitmap = decodeSampled(bytes, maxSizePx)
                    if (bitmap != null) cache.put(key, bitmap)
                    bitmap
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeSampled(bytes: ByteArray, maxSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxSizePx || bounds.outHeight / sampleSize > maxSizePx) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
