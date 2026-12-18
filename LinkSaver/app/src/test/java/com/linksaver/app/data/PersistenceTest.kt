package com.linksaver.app.data

import com.linksaver.app.core.MediaItem
import com.linksaver.app.core.MediaType
import com.linksaver.app.core.ParsedMedia
import com.linksaver.app.core.Platform
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the local-only persistence helpers: folder validation for the
 * customisable gallery location and the JSON codecs behind parse/download history.
 * No Android framework code is needed here.
 */
class PersistenceTest {

    // ------------------------------------------------------------------
    // SettingsStore.normalizeStorageFolder / StorageSettings
    // ------------------------------------------------------------------

    @Test
    fun folderTrimsAndNormalisesSeparators() {
        assertEquals("旅行/2026", normalizeStorageFolder(" 旅行 / 2026 "))
        assertEquals("A/B/C", normalizeStorageFolder("A\\B\\C"))
        assertEquals("a/b", normalizeStorageFolder("a//b/"))
        assertEquals("My Album", normalizeStorageFolder("  My Album  "))
        assertEquals("相册/截图", normalizeStorageFolder("相册\\截图"))
    }

    @Test
    fun blankFolderFallsBackToDefaultOrProvidedFallback() {
        assertEquals("LinkSaver", normalizeStorageFolder(""))
        assertEquals("LinkSaver", normalizeStorageFolder("   "))
        assertEquals("LinkSaver", normalizeStorageFolder("///"))
        assertEquals("我的相册", normalizeStorageFolder("  ", "我的相册"))
    }

    @Test
    fun nestedFolderAllowsUpToFourSegments() {
        assertEquals("a/b/c/d", normalizeStorageFolder("a/b/c/d"))
        assertNull(normalizeStorageFolder("a/b/c/d/e"))
    }

    @Test
    fun folderRejectsTraversalHiddenAndIllegalNames() {
        val invalid = listOf(
            "..", ".", "a/../b", "a/./b", ".hidden", "trailing.", "a/b..",
            "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b", "a\u0000b", "a\nb",
            "x".repeat(41),
            "a".repeat(27) + "/" + "b".repeat(27) + "/" + "c".repeat(27) // > 80 chars
        )
        for (value in invalid) {
            assertNull("expected null for: $value", normalizeStorageFolder(value))
        }
    }

    @Test
    fun storageSettingsBuildsGalleryDirectories() {
        val defaults = StorageSettings()
        assertTrue(defaults.isDefault)
        assertEquals("Pictures/LinkSaver", defaults.imageDirectory)
        assertEquals("Movies/LinkSaver", defaults.videoDirectory)
        assertEquals("LinkSaver", defaults.folderFor(MediaType.IMAGE))
        assertEquals("LinkSaver", defaults.folderFor(MediaType.VIDEO))

        val custom = StorageSettings(imageFolder = "Roxy/旅行", videoFolder = "Roxy/视频")
        assertEquals(false, custom.isDefault)
        assertEquals("Roxy/旅行", custom.folderFor(MediaType.IMAGE))
        assertEquals("Roxy/视频", custom.folderFor(MediaType.VIDEO))
        assertEquals("Pictures/Roxy/旅行", custom.directoryFor(MediaType.IMAGE))
        assertEquals("Movies/Roxy/视频", custom.directoryFor(MediaType.VIDEO))
    }

    // ------------------------------------------------------------------
    // Parsed history codec
    // ------------------------------------------------------------------

    private fun sampleItem(id: String, type: MediaType = MediaType.IMAGE): MediaItem =
        if (type == MediaType.IMAGE) {
            MediaItem(
                id = id,
                platform = Platform.XHS,
                type = MediaType.IMAGE,
                url = "https://example.com/$id.jpg",
                backupUrls = listOf("https://backup.example.com/$id.jpg"),
                thumbnailUrl = "https://example.com/thumb/$id.jpg",
                nameHint = "note_$id",
                sizeBytes = 123456L,
                width = 1080,
                height = 1440,
                extension = "jpg",
                qualityLabel = "高清"
            )
        } else {
            MediaItem(
                id = id,
                platform = Platform.WECHAT,
                type = MediaType.VIDEO,
                url = "https://example.com/$id.mp4",
                backupUrls = listOf("https://backup.example.com/$id.mp4", "https://b2.example.com/$id.mp4"),
                thumbnailUrl = null,
                nameHint = "video_$id",
                sizeBytes = null,
                width = 1920,
                height = 1080,
                durationMs = 57000L,
                extension = "mp4",
                qualityLabel = "超清"
            )
        }

    private fun sampleParsed(): ParsedMedia = ParsedMedia(
        platform = Platform.XHS,
        title = "测试笔记标题",
        author = "Roxy",
        pageUrl = "https://www.xiaohongshu.com/discovery/item/abc",
        items = listOf(sampleItem("a"), sampleItem("b", MediaType.VIDEO)),
        warnings = listOf("示例警告", "地址可能过期")
    )

    @Test
    fun parsedHistoryRoundTripKeepsEveryField() {
        val original = listOf(
            HistoryEntry("entry-1", 1_700_000_000_000L, "https://xhslink.com/o/abc", sampleParsed())
        )
        val decoded = decodeParsedHistory(encodeParsedHistory(original))
        assertEquals(original, decoded)

        val decodedMedia = decoded.single().media
        assertEquals(Platform.XHS, decodedMedia.platform)
        assertEquals("测试笔记标题", decodedMedia.title)
        assertEquals("Roxy", decodedMedia.author)
        assertEquals(2, decodedMedia.items.size)
        assertEquals(MediaType.VIDEO, decodedMedia.items[1].type)
        assertEquals(57000L, decodedMedia.items[1].durationMs)
        assertNull(decodedMedia.items[1].sizeBytes)
        assertNull(decodedMedia.items[1].thumbnailUrl)
        assertEquals(2, decodedMedia.items[1].backupUrls.size)
    }

    @Test
    fun parsedHistoryHandlesInvalidJsonAndMissingValues() {
        assertTrue(decodeParsedHistory(null).isEmpty())
        assertTrue(decodeParsedHistory("").isEmpty())
        assertTrue(decodeParsedHistory("not json").isEmpty())
        assertTrue(decodeParsedHistory("{\"a\":1}").isEmpty())

        // Entry without id/sourceUrl, with an empty warning and a broken item.
        val media = JSONObject()
            .put("platform", "WECHAT")
            .put("title", "")
            .put("author", JSONObject.NULL)
            .put("pageUrl", "https://mp.weixin.qq.com/s/fallback")
            .put("warnings", JSONArray().put("").put("保留的警告"))
            .put("items", JSONArray().put(JSONObject().put("platform", "WECHAT").put("type", "IMAGE").put("url", "")))
        val raw = JSONArray()
            .put(JSONObject().put("savedAt", 42L).put("media", media))
            .put(JSONObject().put("savedAt", 1L).put("media", JSONObject().put("platform", "NOPE")))
            .put(JSONObject().put("savedAt", 2L)) // no media
            .put("not an object")
            .toString()

        val entries = decodeParsedHistory(raw)
        assertEquals(1, entries.size)
        val entry = entries.single()
        assertNotNull(entry.id)
        assertTrue(entry.id.isNotBlank())
        assertEquals(42L, entry.savedAt)
        assertEquals("https://mp.weixin.qq.com/s/fallback", entry.sourceUrl)
        assertEquals(Platform.WECHAT, entry.media.platform)
        assertNull(entry.media.author)
        assertTrue(entry.media.items.isEmpty())
        assertEquals(listOf("保留的警告"), entry.media.warnings)
    }

    @Test
    fun parsedHistoryIsCappedAtThirtyNewestEntries() {
        val entries = (1..35).map { i ->
            HistoryEntry("id-$i", i.toLong(), "https://example.com/$i", sampleParsed())
        }
        val encoded = JSONArray(encodeParsedHistory(entries))
        assertEquals(MAX_PARSED_HISTORY, encoded.length())

        val decoded = decodeParsedHistory(encoded.toString())
        assertEquals(MAX_PARSED_HISTORY, decoded.size)
        assertEquals("id-1", decoded.first().id)
        assertEquals("id-30", decoded.last().id)
    }

    // ------------------------------------------------------------------
    // Download history codec
    // ------------------------------------------------------------------

    private fun sampleRecord(id: String, uri: String?): DownloadRecord = DownloadRecord(
        id = id,
        savedAt = 1_700_000_000_000L,
        platform = Platform.DOUYIN,
        mediaType = MediaType.VIDEO,
        displayName = "抖音视频_$id.mp4",
        location = "Movies/Roxy/视频",
        sizeBytes = 5_334_938L,
        uri = uri
    )

    @Test
    fun downloadHistoryRoundTripKeepsOptionalUri() {
        val original = listOf(
            sampleRecord("1", "content://media/external/video/media/101"),
            sampleRecord("2", null)
        )
        assertEquals(original, decodeDownloadHistory(encodeDownloadHistory(original)))
    }

    @Test
    fun downloadHistorySkipsInvalidRecords() {
        assertTrue(decodeDownloadHistory(null).isEmpty())
        assertTrue(decodeDownloadHistory("nope").isEmpty())

        val valid = JSONObject()
            .put("platform", "XHS")
            .put("mediaType", "IMAGE")
            .put("displayName", "note.jpg")
            .put("location", "Pictures/Roxy")
            .put("sizeBytes", 10L)
        val raw = JSONArray()
            .put(valid)
            .put(JSONObject().put("platform", "TIKTOK").put("mediaType", "IMAGE").put("displayName", "x").put("location", "y"))
            .put(JSONObject().put("platform", "XHS").put("mediaType", "AUDIO").put("displayName", "x").put("location", "y"))
            .put(JSONObject().put("platform", "XHS").put("mediaType", "IMAGE").put("displayName", " ").put("location", "y"))
            .put(JSONObject().put("platform", "XHS").put("mediaType", "IMAGE").put("displayName", "x").put("location", ""))
            .put("bad")
            .toString()

        val records = decodeDownloadHistory(raw)
        assertEquals(1, records.size)
        assertEquals(Platform.XHS, records.single().platform)
        assertEquals(MediaType.IMAGE, records.single().mediaType)
        assertTrue(records.single().id.isNotBlank())
        assertEquals(10L, records.single().sizeBytes)
    }

    @Test
    fun downloadHistoryIsCappedAtOneHundredNewestRecords() {
        val records = (1..120).map { i -> sampleRecord("r$i", null) }
        val encoded = JSONArray(encodeDownloadHistory(records))
        assertEquals(MAX_DOWNLOAD_HISTORY, encoded.length())
        val decoded = decodeDownloadHistory(encoded.toString())
        assertEquals(MAX_DOWNLOAD_HISTORY, decoded.size)
        assertEquals("r1", decoded.first().id)
        assertEquals("r100", decoded.last().id)
    }
}
