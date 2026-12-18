package com.linksaver.app.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.linksaver.app.core.HttpClient
import com.linksaver.app.core.HttpStatusException
import com.linksaver.app.core.HttpStream
import com.linksaver.app.core.MediaItem
import com.linksaver.app.core.MediaType
import com.linksaver.app.core.RequestHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DownloadException(message: String) : Exception(message)

data class DownloadOutcome(
    val displayName: String,
    val relativePath: String,
    val sizeBytes: Long,
    val uri: String?
)

/**
 * Saves parsed media into the system gallery through MediaStore.
 *
 * Scoped storage rules handled here:
 *  - Android 10 (API 29)+: insert into MediaStore Images/Video with RELATIVE_PATH
 *    Pictures/<album> or Movies/<album>, write with IS_PENDING=1, publish with IS_PENDING=0.
 *    No storage permission is required because the app only writes media items it owns.
 *  - Android 8/9 (API 26-28): write to the public Pictures/Movies directory directly (the caller
 *    asks for WRITE_EXTERNAL_STORAGE first), then ask MediaScannerConnection to index the file so
 *    it appears in the gallery.
 *  - A failed or cancelled write always deletes the half-written item/file so the gallery never
 *    shows a broken image/video.
 */
class MediaDownloader(private val context: Context) {

    suspend fun download(
        item: MediaItem,
        storage: StorageSettings = StorageSettings(),
        onProgress: (downloaded: Long, total: Long?) -> Unit
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        val stream = openMedia(item)
        try {
            val rawContentType = stream.contentType?.substringBefore(';')?.trim()?.lowercase()
            val mime = resolveMime(item, rawContentType, stream.finalUrl)
            val displayName = buildDisplayName(item, mime)
            val total = stream.contentLength.takeIf { it > 0 }
                ?: item.sizeBytes?.takeIf { it > 0 }
                ?: -1L

            val relativeDir = storage.directoryFor(item.type)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveScoped(stream, item, mime, displayName, total, relativeDir, onProgress)
            } else {
                saveLegacy(stream, item, mime, displayName, total, storage, relativeDir, onProgress)
            }
        } finally {
            try {
                stream.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun openMedia(item: MediaItem): HttpStream {
        val headers = RequestHeaders.forMedia(item.platform)
        val urls = (listOf(item.url) + item.backupUrls).distinct()
        var lastError: Exception? = null
        for (url in urls) {
            try {
                return HttpClient.openStream(url, headers)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: DownloadException("下载地址无效。")
    }

    private suspend fun saveScoped(
        stream: HttpStream,
        item: MediaItem,
        mime: String,
        displayName: String,
        total: Long,
        relativeDir: String,
        onProgress: (Long, Long?) -> Unit
    ): DownloadOutcome {
        val resolver = context.contentResolver
        val collection: Uri = if (item.type == MediaType.VIDEO) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(collection, values)
        } catch (e: SecurityException) {
            throw DownloadException("没有权限写入系统相册，请检查系统设置后重试。")
        } ?: throw DownloadException("无法在系统相册中创建文件。")

        var completed = false
        var copied = 0L
        try {
            val output = resolver.openOutputStream(uri)
                ?: throw DownloadException("无法打开相册文件的写入流。")
            output.use { out ->
                copied = copyMedia(stream.input, out, total, onProgress)
            }
            val publish = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
                put(MediaStore.MediaColumns.SIZE, copied)
            }
            resolver.update(uri, publish, null, null)
            completed = true
        } catch (e: SecurityException) {
            throw DownloadException("没有权限写入系统相册，请检查系统设置后重试。")
        } finally {
            if (!completed) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
            }
        }
        return DownloadOutcome(displayName, relativeDir, copied, uri.toString())
    }

    @Suppress("DEPRECATION")
    private suspend fun saveLegacy(
        stream: HttpStream,
        item: MediaItem,
        mime: String,
        displayName: String,
        total: Long,
        storage: StorageSettings,
        relativeDir: String,
        onProgress: (Long, Long?) -> Unit
    ): DownloadOutcome {
        val publicDirectory = Environment.getExternalStoragePublicDirectory(
            if (item.type == MediaType.VIDEO) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        )
        // storage.folderFor() may be a nested path such as "LinkSaver/旅行"; File mkdirs()
        // creates every intermediate directory, and MediaStore accepts the same nested path.
        val albumDirectory = File(publicDirectory, storage.folderFor(item.type))
        if (!albumDirectory.exists() && !albumDirectory.mkdirs()) {
            throw DownloadException("无法创建保存目录（请确认已授予存储权限）：${albumDirectory.absolutePath}")
        }
        var file = File(albumDirectory, displayName)
        var suffix = 1
        while (file.exists()) {
            val stem = displayName.substringBeforeLast('.')
            val extension = displayName.substringAfterLast('.', "")
            file = File(albumDirectory, if (extension.isEmpty()) "${stem}_$suffix" else "${stem}_$suffix.$extension")
            suffix++
        }

        var completed = false
        var copied = 0L
        try {
            FileOutputStream(file).use { out ->
                copied = copyMedia(stream.input, out, total, onProgress)
            }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
            completed = true
        } catch (e: SecurityException) {
            throw DownloadException("没有存储权限，请在系统设置中授予存储权限后重试。")
        } finally {
            if (!completed) {
                try {
                    file.delete()
                } catch (_: Exception) {
                }
            }
        }
        return DownloadOutcome(file.name, relativeDir, copied, Uri.fromFile(file).toString())
    }

    private suspend fun copyMedia(
        input: InputStream,
        output: OutputStream,
        total: Long,
        onProgress: (Long, Long?) -> Unit
    ): Long {
        val totalOrNull = total.takeIf { it > 0 }
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        var lastReportAt = 0L
        onProgress(0L, totalOrNull)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            copied += read
            val now = System.currentTimeMillis()
            if (now - lastReportAt >= 120 || copied == total) {
                onProgress(copied, totalOrNull)
                lastReportAt = now
            }
        }
        output.flush()
        onProgress(copied, totalOrNull)
        return copied
    }

    private fun resolveMime(item: MediaItem, rawContentType: String?, finalUrl: String): String {
        val contentType = rawContentType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val genericTypes = setOf(
            "application/octet-stream",
            "binary/octet-stream",
            "application/download",
            "application/force-download",
            "application/x-download",
            "application/mp4"
        )
        if (contentType == null || contentType in genericTypes) {
            val inferred = mimeFromExtension(item.extension)
                ?: mimeFromUrl(finalUrl)
                ?: defaultMime(item.type)
            return ensureTypeMatches(item.type, inferred)
        }
        if (contentType.startsWith("text/") ||
            contentType == "application/json" ||
            contentType == "application/xml" ||
            contentType == "application/javascript"
        ) {
            throw DownloadException("服务器返回的是网页而不是媒体文件，下载地址可能已失效，请重新解析链接后再试。")
        }
        val normalized = when (contentType) {
            "image/jpg", "image/pjpeg" -> "image/jpeg"
            "image/x-png" -> "image/png"
            "video/x-m4v", "video/m4v" -> "video/mp4"
            "image/svg+xml" -> throw DownloadException("该资源是 SVG 矢量图，暂不支持保存到相册。")
            else -> contentType
        }
        return when {
            normalized.startsWith("image/") && item.type == MediaType.VIDEO ->
                throw DownloadException("下载地址返回的是图片而不是视频，链接可能已失效，请重新解析后再试。")
            normalized.startsWith("video/") && item.type == MediaType.IMAGE ->
                throw DownloadException("下载地址返回的是视频而不是图片，链接可能已失效，请重新解析后再试。")
            normalized.startsWith("image/") || normalized.startsWith("video/") -> normalized
            else -> throw DownloadException("下载地址返回了不支持的媒体类型（$normalized），链接可能已失效。")
        }
    }

    private fun ensureTypeMatches(type: MediaType, mime: String): String {
        return when {
            type == MediaType.VIDEO && mime.startsWith("video/") -> mime
            type == MediaType.IMAGE && mime.startsWith("image/") -> mime
            else -> defaultMime(type)
        }
    }

    private fun mimeFromExtension(extension: String?): String? {
        return when (extension?.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "avif" -> "image/avif"
            "mp4", "m4v" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "3gp" -> "video/3gpp"
            "flv" -> "video/x-flv"
            else -> null
        }
    }

    private fun mimeFromUrl(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val extension = Regex("""\.([a-z0-9]{2,5})$""").find(path)?.groupValues?.get(1) ?: return null
        return mimeFromExtension(extension)
    }

    private fun defaultMime(type: MediaType): String =
        if (type == MediaType.VIDEO) "video/mp4" else "image/jpeg"

    private fun extensionForMime(mime: String): String {
        return when (mime) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/bmp" -> "bmp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/avif" -> "avif"
            "video/mp4" -> "mp4"
            "video/quicktime" -> "mov"
            "video/webm" -> "webm"
            "video/x-matroska" -> "mkv"
            "video/3gpp" -> "3gp"
            "video/x-flv" -> "flv"
            else -> if (mime.startsWith("image/")) "jpg" else "mp4"
        }
    }

    private fun buildDisplayName(item: MediaItem, mime: String): String {
        val extension = extensionForMime(mime)
        val fallback = "LinkSaver_${item.platform.name.lowercase()}_${item.type.label}"
        var base = sanitizeBaseName(item.nameHint.ifBlank { fallback })
        if (base.isEmpty()) base = fallback
        base = base.take(48).trimEnd('.', ' ')
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return "${base}_${timestamp}.$extension"
    }

    private fun sanitizeBaseName(raw: String): String {
        var value = raw.replace(Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]"""), "_")
        value = value.replace(Regex("""\s+"""), " ").trim().trim('.')
        return value
    }

    companion object {
        const val ALBUM_FOLDER = StorageSettings.DEFAULT_FOLDER
        const val IMAGE_DIRECTORY = "Pictures/$ALBUM_FOLDER"
        const val VIDEO_DIRECTORY = "Movies/$ALBUM_FOLDER"

        /** Default gallery directory, kept for callers that do not use custom folders. */
        fun relativePathFor(type: MediaType, storage: StorageSettings = StorageSettings()): String =
            storage.directoryFor(type)
    }
}

/** Maps download exceptions to short, actionable UI messages. */
fun downloadErrorMessage(error: Throwable): String {
    return when (error) {
        is DownloadException -> error.message ?: "下载失败"
        is HttpStatusException -> when (error.status) {
            403 -> "下载地址已过期或拒绝访问（HTTP 403），请重新解析链接后再试。"
            404 -> "下载地址不存在（HTTP 404），资源可能已失效，请重新解析链接。"
            416 -> "下载请求被服务器拒绝（HTTP 416），请重试或重新解析链接。"
            429 -> "下载请求过于频繁（HTTP 429），请稍后重试。"
            else -> "下载失败：服务器返回 HTTP ${error.status}。"
        }
        is UnknownHostException, is ConnectException -> "网络连接失败，请检查网络后点击重试。"
        is SocketTimeoutException -> "下载超时，请检查网络后点击重试。"
        is SecurityException -> "没有存储权限，请在系统设置中授予存储权限后重试。"
        is FileNotFoundException -> "无法写入相册目录（可能存储空间不足或没有存储权限）：${error.message ?: "请重试"}"
        is IllegalArgumentException -> "下载地址无效，请重新解析链接。"
        is IOException -> "下载中断：${error.message ?: "网络或存储错误"}，可点击重试。"
        else -> "下载失败：${error.message ?: error.javaClass.simpleName}"
    }
}
