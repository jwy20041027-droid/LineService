package com.linksaver.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * End-to-end parser checks against the real platform pages.
 *
 * These tests need the public internet and are skipped unless LIVE_TESTS=1 is set:
 *   LIVE_TESTS=1 ./gradlew :app:testDebugUnitTest --tests "com.linksaver.app.core.LiveParseTest"
 */
class LiveParseTest {
    @Before
    fun requireLiveNetwork() {
        assumeTrue("Set LIVE_TESTS=1 to run live network tests", System.getenv("LIVE_TESTS") == "1")
    }

    @Test
    fun wechatArticle() {
        val media = ParserRepository.parse("https://mp.weixin.qq.com/s/GlNS_Lzf6pacqqNCGGXD4A")
        println("WECHAT title=${media.title} author=${media.author} items=${media.items.size} warnings=${media.warnings}")
        media.items.forEach { println("  ${it.type} ${it.extension} ${it.width}x${it.height} size=${it.sizeBytes} q=${it.qualityLabel} ${it.url.take(110)}") }
        assertEquals(Platform.WECHAT, media.platform)
        assertTrue(media.items.any { it.type == MediaType.IMAGE })
        assertTrue(media.items.any { it.type == MediaType.VIDEO })
        assertTrue(media.items.all { it.url.startsWith("https://") })
        assertFalse(media.items.any { it.url.contains("\\x26") || it.url.contains("&amp;") })
    }

    @Test
    fun xhsVideoNote() {
        val media = ParserRepository.parse("https://xhslink.com/o/8ad8wY8euPr")
        println("XHS video title=${media.title} author=${media.author} items=${media.items.size}")
        media.items.forEach { println("  ${it.type} ${it.width}x${it.height} size=${it.sizeBytes} q=${it.qualityLabel} backups=${it.backupUrls.size} ${it.url.take(110)}") }
        assertEquals(Platform.XHS, media.platform)
        assertEquals(1, media.items.size)
        assertEquals(MediaType.VIDEO, media.items[0].type)
        assertTrue(media.items[0].url.startsWith("https://"))
        assertNotNull(media.items[0].thumbnailUrl)
    }

    @Test
    fun xhsImageNote() {
        val media = ParserRepository.parse("https://xhslink.com/o/8C75kvb5lwC")
        println("XHS image title=${media.title} author=${media.author} items=${media.items.size}")
        media.items.forEach { println("  ${it.type} ${it.width}x${it.height} cond=${it.extension} thumb=${it.thumbnailUrl?.take(80)} ${it.url.take(110)}") }
        assertEquals(Platform.XHS, media.platform)
        assertTrue(media.items.isNotEmpty())
        assertTrue(media.items.all { it.type == MediaType.IMAGE })
        assertTrue(media.items.all { it.url.startsWith("https://") })
        assertTrue(media.items.all { it.thumbnailUrl != null })
    }

    @Test
    fun douyinShortLink() {
        val media = ParserRepository.parse("看看这个作品 https://v.douyin.com/nWzAJk8H0-E/ 复制此链接")
        println("DOUYIN title=${media.title} author=${media.author} items=${media.items.size}")
        media.items.forEach { println("  ${it.type} ${it.width}x${it.height} size=${it.sizeBytes} backups=${it.backupUrls.size} ${it.url.take(130)}") }
        assertEquals(Platform.DOUYIN, media.platform)
        assertEquals(1, media.items.size)
        assertEquals(MediaType.VIDEO, media.items[0].type)
        assertFalse(media.items[0].url.contains("playwm"))
        assertTrue(media.items[0].url.startsWith("https://"))
        assertNotNull(media.items[0].thumbnailUrl)
    }

    @Test
    fun wechatMediaDownloadHeaders() {
        val media = ParserRepository.parse("https://mp.weixin.qq.com/s/GlNS_Lzf6pacqqNCGGXD4A")
        val image = media.items.first { it.type == MediaType.IMAGE }
        val video = media.items.first { it.type == MediaType.VIDEO }
        verifyMedia(image, readAll = true)
        verifyMedia(video, readAll = true)
    }

    @Test
    fun xhsMediaDownloadHeaders() {
        val video = ParserRepository.parse("https://xhslink.com/o/8ad8wY8euPr").items.first()
        verifyMedia(video, readAll = true)
        val image = ParserRepository.parse("https://xhslink.com/o/8C75kvb5lwC").items.first()
        verifyMedia(image, readAll = true)
    }

    @Test
    fun douyinMediaDownloadHeaders() {
        val video = ParserRepository.parse("https://v.douyin.com/nWzAJk8H0-E/").items.first()
        verifyMedia(video, readAll = false)
    }

    private fun verifyMedia(item: MediaItem, readAll: Boolean) {
        val headers = RequestHeaders.forMedia(item.platform)
        var attempts = 0
        var lastError: Throwable? = null
        for (url in (listOf(item.url) + item.backupUrls).distinct()) {
            attempts++
            try {
                HttpClient.openStream(url, headers).use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    val out = ByteArrayOutputStream()
                    while (readAll || out.size() < 256 * 1024) {
                        val wanted = if (readAll) buffer.size else minOf(buffer.size, 256 * 1024 - out.size())
                        val read = stream.input.read(buffer, 0, wanted)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                    val bytes = out.size()
                    println("DOWNLOAD ${item.platform} ${item.type} status=${stream.status} type=${stream.contentType} len=${stream.contentLength} read=$bytes url=${stream.finalUrl.take(100)}")
                    assertTrue("No data downloaded", bytes > 0)
                    val expectedPrefix = if (item.type == MediaType.VIDEO) "video/" else "image/"
                    val contentType = stream.contentType.orEmpty().lowercase()
                    if (contentType.isNotBlank()) {
                        assertTrue("Unexpected content type: $contentType", contentType.startsWith(expectedPrefix))
                    }
                    return
                }
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw AssertionError("All $attempts media URLs failed", lastError)
    }
}
