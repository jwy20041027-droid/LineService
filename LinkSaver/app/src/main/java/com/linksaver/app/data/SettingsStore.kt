package com.linksaver.app.data

import android.content.Context
import com.linksaver.app.core.MediaType

/** Appearance preference shown under Settings → 外观. */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

/**
 * User-configurable gallery save locations.
 *
 * The top-level media directory stays Pictures (images) / Movies (videos) so that
 * MediaStore and every gallery app recognise the files. Only the album folder below
 * those directories is customisable; nested folders such as "LinkSaver/旅行" are allowed.
 */
data class StorageSettings(
    val imageFolder: String = DEFAULT_FOLDER,
    val videoFolder: String = DEFAULT_FOLDER
) {
    val imageDirectory: String
        get() = "$GALLERY_IMAGE_DIRECTORY/$imageFolder"

    val videoDirectory: String
        get() = "$GALLERY_VIDEO_DIRECTORY/$videoFolder"

    val isDefault: Boolean
        get() = imageFolder == DEFAULT_FOLDER && videoFolder == DEFAULT_FOLDER

    fun folderFor(type: MediaType): String =
        if (type == MediaType.VIDEO) videoFolder else imageFolder

    /** Gallery-relative directory, e.g. "Pictures/LinkSaver" or "Movies/LinkSaver/旅行". */
    fun directoryFor(type: MediaType): String =
        "${if (type == MediaType.VIDEO) GALLERY_VIDEO_DIRECTORY else GALLERY_IMAGE_DIRECTORY}/" +
            folderFor(type)

    companion object {
        // Environment.DIRECTORY_PICTURES / DIRECTORY_MOVIES are fixed platform values ("Pictures" /
        // "Movies"). Spelling them out keeps StorageSettings usable from plain JVM unit tests where
        // android.jar fields are not initialised, while MediaStore receives the exact same paths.
        const val GALLERY_IMAGE_DIRECTORY = "Pictures"
        const val GALLERY_VIDEO_DIRECTORY = "Movies"
        const val DEFAULT_FOLDER = "LinkSaver"
        const val MAX_FOLDER_LENGTH = 80
        fun default(): StorageSettings = StorageSettings()
    }
}

/**
 * Normalises a folder entered by the user below Pictures/Movies.
 *
 * Accepts one to four path segments separated by "/" or "\". Returns null when the
 * value is too long, contains path traversal or characters that are illegal on common
 * filesystems, or has more than four levels. Blank input falls back to the default.
 */
fun normalizeStorageFolder(
    raw: String,
    fallback: String = StorageSettings.DEFAULT_FOLDER
): String? {
    val cleaned = raw.trim().replace('\\', '/').trim('/')
    if (cleaned.isEmpty()) return fallback
    if (cleaned.length > StorageSettings.MAX_FOLDER_LENGTH) return null
    val segments = cleaned.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    if (segments.isEmpty() || segments.size > 4) return null
    for (segment in segments) {
        if (segment.length > 40) return null
        if (segment == "." || segment == "..") return null
        if (segment.startsWith('.') || segment.endsWith('.')) return null
        for (ch in segment) {
            if (ch.code < 0x20 || ch.code == 0x7F) return null
            if (ch in "\\/:*?\"<>|") return null
        }
    }
    return segments.joinToString("/")
}

/** Persists storage preferences in SharedPreferences. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): StorageSettings {
        val image = normalizeStorageFolder(
            prefs.getString(KEY_IMAGE_FOLDER, null).orEmpty(),
            StorageSettings.DEFAULT_FOLDER
        ) ?: StorageSettings.DEFAULT_FOLDER
        val video = normalizeStorageFolder(
            prefs.getString(KEY_VIDEO_FOLDER, null).orEmpty(),
            StorageSettings.DEFAULT_FOLDER
        ) ?: StorageSettings.DEFAULT_FOLDER
        return StorageSettings(imageFolder = image, videoFolder = video)
    }

    fun save(settings: StorageSettings) {
        val image = normalizeStorageFolder(settings.imageFolder) ?: StorageSettings.DEFAULT_FOLDER
        val video = normalizeStorageFolder(settings.videoFolder) ?: StorageSettings.DEFAULT_FOLDER
        prefs.edit()
            .putString(KEY_IMAGE_FOLDER, image)
            .putString(KEY_VIDEO_FOLDER, video)
            .apply()
    }

    fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        return try {
            ThemeMode.valueOf(raw)
        } catch (_: IllegalArgumentException) {
            ThemeMode.SYSTEM
        }
    }

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    companion object {
        private const val PREFS_NAME = "link_saver_settings"
        private const val KEY_IMAGE_FOLDER = "image_folder"
        private const val KEY_VIDEO_FOLDER = "video_folder"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
