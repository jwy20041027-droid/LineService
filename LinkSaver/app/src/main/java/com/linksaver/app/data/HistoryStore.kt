package com.linksaver.app.data

import android.content.Context
import com.linksaver.app.core.MediaItem
import com.linksaver.app.core.MediaType
import com.linksaver.app.core.ParsedMedia
import com.linksaver.app.core.Platform
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

const val MAX_PARSED_HISTORY = 30
const val MAX_DOWNLOAD_HISTORY = 100

/** One successful parse, stored so the result can be reopened or re-parsed later. */
data class HistoryEntry(
    val id: String,
    val savedAt: Long,
    val sourceUrl: String,
    val media: ParsedMedia
)

/** One successfully saved file. Deleting the record never deletes the file in the gallery. */
data class DownloadRecord(
    val id: String,
    val savedAt: Long,
    val platform: Platform,
    val mediaType: MediaType,
    val displayName: String,
    val location: String,
    val sizeBytes: Long,
    val uri: String?
)

/**
 * Local-only history persistence backed by SharedPreferences + JSON.
 *
 * Parse history keeps the newest record per (platform, page URL), capped at
 * [MAX_PARSED_HISTORY], and contains the full parsed media list so the result page can
 * be reopened without network access (media URLs may still expire, in which case the
 * user can re-parse). Download history is an append-only log capped at
 * [MAX_DOWNLOAD_HISTORY]. Both lists are newest-first.
 */
class HistoryStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadParsed(): List<HistoryEntry> =
        decodeParsedHistory(prefs.getString(KEY_PARSED, null))

    fun loadDownloads(): List<DownloadRecord> =
        decodeDownloadHistory(prefs.getString(KEY_DOWNLOADS, null))

    fun addParsed(
        sourceUrl: String,
        media: ParsedMedia,
        now: Long = System.currentTimeMillis()
    ): List<HistoryEntry> {
        val current = loadParsed()
        val entry = HistoryEntry(
            id = UUID.randomUUID().toString(),
            savedAt = now,
            sourceUrl = sourceUrl.ifBlank { media.pageUrl },
            media = media
        )
        val updated = (listOf(entry) + current.filterNot {
            it.media.platform == media.platform && it.media.pageUrl == media.pageUrl
        }).take(MAX_PARSED_HISTORY)
        saveParsed(updated)
        return updated
    }

    fun addDownload(record: DownloadRecord): List<DownloadRecord> {
        val current = loadDownloads()
        val updated = (listOf(record) + current).take(MAX_DOWNLOAD_HISTORY)
        saveDownloads(updated)
        return updated
    }

    fun saveParsed(entries: List<HistoryEntry>) {
        prefs.edit().putString(KEY_PARSED, encodeParsedHistory(entries)).apply()
    }

    fun saveDownloads(records: List<DownloadRecord>) {
        prefs.edit().putString(KEY_DOWNLOADS, encodeDownloadHistory(records)).apply()
    }

    companion object {
        private const val PREFS_NAME = "link_saver_history"
        private const val KEY_PARSED = "parsed_history_v1"
        private const val KEY_DOWNLOADS = "download_history_v1"
    }
}

// ---------------------------------------------------------------------------
// JSON codec (also exercised by JVM unit tests with the org.json artifact)
// ---------------------------------------------------------------------------

private inline fun <reified T : Enum<T>> enumOrNull(name: String): T? =
    try {
        enumValueOf<T>(name)
    } catch (_: IllegalArgumentException) {
        null
    }

private fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).takeIf { it.isNotEmpty() }
}

private fun JSONObject.longOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return optLong(key)
}

private fun JSONObject.intOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return optInt(key)
}

private fun mediaItemToJson(item: MediaItem): JSONObject = JSONObject().apply {
    put("id", item.id)
    put("platform", item.platform.name)
    put("type", item.type.name)
    put("url", item.url)
    put("backupUrls", JSONArray().apply { item.backupUrls.forEach { put(it) } })
    put("thumbnailUrl", item.thumbnailUrl ?: JSONObject.NULL)
    put("nameHint", item.nameHint)
    put("sizeBytes", item.sizeBytes ?: JSONObject.NULL)
    put("width", item.width ?: JSONObject.NULL)
    put("height", item.height ?: JSONObject.NULL)
    put("durationMs", item.durationMs ?: JSONObject.NULL)
    put("extension", item.extension ?: JSONObject.NULL)
    put("qualityLabel", item.qualityLabel ?: JSONObject.NULL)
}

private fun mediaItemFromJson(obj: JSONObject): MediaItem? {
    val platform = enumOrNull<Platform>(obj.optString("platform")) ?: return null
    val type = enumOrNull<MediaType>(obj.optString("type")) ?: return null
    val url = obj.optString("url")
    if (url.isBlank()) return null
    val backups = mutableListOf<String>()
    obj.optJSONArray("backupUrls")?.let { array ->
        for (i in 0 until array.length()) {
            val backup = array.optString(i)
            if (backup.isNotBlank()) backups.add(backup)
        }
    }
    return MediaItem(
        id = obj.optString("id").ifBlank { url },
        platform = platform,
        type = type,
        url = url,
        backupUrls = backups,
        thumbnailUrl = obj.stringOrNull("thumbnailUrl"),
        nameHint = obj.optString("nameHint", ""),
        sizeBytes = obj.longOrNull("sizeBytes"),
        width = obj.intOrNull("width"),
        height = obj.intOrNull("height"),
        durationMs = obj.longOrNull("durationMs"),
        extension = obj.stringOrNull("extension"),
        qualityLabel = obj.stringOrNull("qualityLabel")
    )
}

private fun mediaToJson(media: ParsedMedia): JSONObject = JSONObject().apply {
    put("platform", media.platform.name)
    put("title", media.title)
    put("author", media.author ?: JSONObject.NULL)
    put("pageUrl", media.pageUrl)
    put("warnings", JSONArray().apply { media.warnings.forEach { put(it) } })
    put("items", JSONArray().apply { media.items.forEach { put(mediaItemToJson(it)) } })
}

private fun mediaFromJson(obj: JSONObject): ParsedMedia? {
    val platform = enumOrNull<Platform>(obj.optString("platform")) ?: return null
    val items = mutableListOf<MediaItem>()
    obj.optJSONArray("items")?.let { array ->
        for (i in 0 until array.length()) {
            val itemObj = array.optJSONObject(i) ?: continue
            mediaItemFromJson(itemObj)?.let { items.add(it) }
        }
    }
    val warnings = mutableListOf<String>()
    obj.optJSONArray("warnings")?.let { array ->
        for (i in 0 until array.length()) {
            val warning = array.optString(i)
            if (warning.isNotBlank()) warnings.add(warning)
        }
    }
    return ParsedMedia(
        platform = platform,
        title = obj.optString("title", ""),
        author = obj.stringOrNull("author"),
        pageUrl = obj.optString("pageUrl", ""),
        items = items,
        warnings = warnings
    )
}

fun encodeParsedHistory(entries: List<HistoryEntry>): String {
    val array = JSONArray()
    for (entry in entries.take(MAX_PARSED_HISTORY)) {
        array.put(JSONObject().apply {
            put("id", entry.id)
            put("savedAt", entry.savedAt)
            put("sourceUrl", entry.sourceUrl)
            put("media", mediaToJson(entry.media))
        })
    }
    return array.toString()
}

fun decodeParsedHistory(raw: String?): List<HistoryEntry> {
    if (raw.isNullOrBlank()) return emptyList()
    val array = try {
        JSONArray(raw)
    } catch (_: Exception) {
        return emptyList()
    }
    val entries = ArrayList<HistoryEntry>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val mediaObj = obj.optJSONObject("media") ?: continue
        val media = mediaFromJson(mediaObj) ?: continue
        val entry = HistoryEntry(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            savedAt = obj.optLong("savedAt", 0L),
            sourceUrl = obj.optString("sourceUrl").ifBlank { media.pageUrl },
            media = media
        )
        entries.add(entry)
        if (entries.size >= MAX_PARSED_HISTORY) break
    }
    return entries
}

fun encodeDownloadHistory(records: List<DownloadRecord>): String {
    val array = JSONArray()
    for (record in records.take(MAX_DOWNLOAD_HISTORY)) {
        array.put(JSONObject().apply {
            put("id", record.id)
            put("savedAt", record.savedAt)
            put("platform", record.platform.name)
            put("mediaType", record.mediaType.name)
            put("displayName", record.displayName)
            put("location", record.location)
            put("sizeBytes", record.sizeBytes)
            put("uri", record.uri ?: JSONObject.NULL)
        })
    }
    return array.toString()
}

fun decodeDownloadHistory(raw: String?): List<DownloadRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    val array = try {
        JSONArray(raw)
    } catch (_: Exception) {
        return emptyList()
    }
    val records = ArrayList<DownloadRecord>()
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val platform = enumOrNull<Platform>(obj.optString("platform")) ?: continue
        val mediaType = enumOrNull<MediaType>(obj.optString("mediaType")) ?: continue
        val displayName = obj.optString("displayName")
        val location = obj.optString("location")
        if (displayName.isBlank() || location.isBlank()) continue
        records.add(
            DownloadRecord(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                savedAt = obj.optLong("savedAt", 0L),
                platform = platform,
                mediaType = mediaType,
                displayName = displayName,
                location = location,
                sizeBytes = obj.optLong("sizeBytes", 0L),
                uri = obj.stringOrNull("uri")
            )
        )
        if (records.size >= MAX_DOWNLOAD_HISTORY) break
    }
    return records
}
