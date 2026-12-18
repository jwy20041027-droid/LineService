package com.linksaver.app.core

/** The three supported share-link platforms. */
enum class Platform(val displayName: String) {
    WECHAT("微信公众号"),
    XHS("小红书"),
    DOUYIN("抖音")
}

enum class MediaType(val label: String) {
    IMAGE("图片"),
    VIDEO("视频")
}

/**
 * A downloadable image/video extracted from a shared page.
 *
 * @param url primary HTTPS media URL
 * @param backupUrls alternative CDN URLs tried when the primary URL fails
 * @param sizeBytes size reported by the page when available (never guessed)
 * @param extension format hint; the downloader still trusts the real Content-Type
 */
data class MediaItem(
    val id: String,
    val platform: Platform,
    val type: MediaType,
    val url: String,
    val backupUrls: List<String> = emptyList(),
    val thumbnailUrl: String? = null,
    val nameHint: String = "",
    val sizeBytes: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val durationMs: Long? = null,
    val extension: String? = null,
    val qualityLabel: String? = null
)

data class ParsedMedia(
    val platform: Platform,
    val title: String,
    val author: String?,
    val pageUrl: String,
    val items: List<MediaItem>,
    val warnings: List<String> = emptyList()
)

data class LinkInfo(val platform: Platform, val url: String)

/** A user-facing, expected parsing failure (bad link, expired token, unsupported content...). */
open class ParseException(message: String) : Exception(message)

/** A non-2xx HTTP response after redirects were followed. */
open class HttpStatusException(
    val status: Int,
    val url: String,
    message: String = "HTTP $status"
) : java.io.IOException(message)
