package com.linksaver.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linksaver.app.core.LinkExtractor
import com.linksaver.app.core.LinkInfo
import com.linksaver.app.core.MediaItem
import com.linksaver.app.core.ParsedMedia
import com.linksaver.app.core.ParserRepository
import com.linksaver.app.data.MediaDownloader
import com.linksaver.app.data.DownloadRecord
import com.linksaver.app.data.HistoryEntry
import com.linksaver.app.data.HistoryStore
import com.linksaver.app.data.SettingsStore
import com.linksaver.app.data.StorageSettings
import com.linksaver.app.data.ThemeMode
import com.linksaver.app.data.downloadErrorMessage
import com.linksaver.app.data.normalizeStorageFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface DownloadState {
    data object Queued : DownloadState
    data class Downloading(val downloaded: Long, val total: Long?) : DownloadState
    data class Success(val displayName: String, val location: String, val sizeBytes: Long) : DownloadState
    data class Failed(val message: String) : DownloadState
}

data class UiState(
    val input: String = "",
    val link: LinkInfo? = null,
    val parsing: Boolean = false,
    val result: ParsedMedia? = null,
    val parseError: String? = null,
    val selected: Set<String> = emptySet(),
    val downloads: Map<String, DownloadState> = emptyMap(),
    val storage: StorageSettings = StorageSettings(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val history: List<HistoryEntry> = emptyList(),
    val downloadHistory: List<DownloadRecord> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val downloader = MediaDownloader(appContext)
    private val settingsStore = SettingsStore(appContext)
    private val historyStore = HistoryStore(appContext)
    private val _uiState = MutableStateFlow(
        UiState(
            storage = settingsStore.load(),
            themeMode = settingsStore.loadThemeMode(),
            history = historyStore.loadParsed(),
            downloadHistory = historyStore.loadDownloads()
        )
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val downloadJobs = HashMap<String, Job>()
    private val downloadPermits = Semaphore(2)
    private var parseJob: Job? = null

    /** Clears the input, parse result, selection and cancels all running work. */
    fun clear() {
        cancelParse()
        cancelDownloads()
        _uiState.update { current ->
            UiState(
                storage = current.storage,
                themeMode = current.themeMode,
                history = current.history,
                downloadHistory = current.downloadHistory
            )
        }
    }

    fun onInputChange(text: String) {
        val current = _uiState.value
        if (text == current.input) return
        if (current.parsing) {
            parseJob?.cancel()
            parseJob = null
            _uiState.update {
                it.copy(
                    input = text,
                    link = LinkExtractor.find(text),
                    parsing = false,
                    parseError = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    input = text,
                    link = LinkExtractor.find(text),
                    parseError = null
                )
            }
        }
    }

    fun parse() {
        val state = _uiState.value
        val text = state.input
        val link = LinkExtractor.find(text)
        if (link == null) {
            cancelParse()
            cancelDownloads()
            _uiState.update {
                it.copy(
                    link = null,
                    parsing = false,
                    result = null,
                    parseError = "没有找到微信公众号、小红书或抖音链接，请粘贴包含分享链接的完整文案。",
                    selected = emptySet(),
                    downloads = emptyMap()
                )
            }
            return
        }

        cancelParse()
        cancelDownloads()
        _uiState.update {
            it.copy(
                link = link,
                parsing = true,
                result = null,
                parseError = null,
                selected = emptySet(),
                downloads = emptyMap()
            )
        }
        parseJob = viewModelScope.launch {
            try {
                val (parsed, history) = withContext(Dispatchers.IO) {
                    val media = ParserRepository.parse(text)
                    media to historyStore.addParsed(link.url, media)
                }
                _uiState.update { current ->
                    if (current.parsing) {
                        current.copy(
                            parsing = false,
                            result = parsed,
                            parseError = null,
                            selected = parsed.items.map { item -> item.id }.toSet(),
                            history = history
                        )
                    } else {
                        current
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update { current ->
                    if (current.parsing) {
                        current.copy(
                            parsing = false,
                            result = null,
                            parseError = ParserRepository.friendlyMessage(e)
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun toggleSelection(id: String) {
        _uiState.update { current ->
            if (current.result?.items?.none { it.id == id } != false) return@update current
            val selected = if (id in current.selected) current.selected - id else current.selected + id
            current.copy(selected = selected)
        }
    }

    fun setAllSelected(selected: Boolean) {
        _uiState.update { current ->
            val result = current.result ?: return@update current
            current.copy(selected = if (selected) result.items.map { it.id }.toSet() else emptySet())
        }
    }

    fun downloadSelected() {
        val state = _uiState.value
        val result = state.result ?: return
        val targets = result.items.filter { item ->
            item.id in state.selected && isDownloadable(state.downloads[item.id])
        }
        targets.forEach { enqueueDownload(it) }
    }

    fun retryDownload(id: String) {
        val state = _uiState.value
        val item = state.result?.items?.firstOrNull { it.id == id } ?: return
        if (state.downloads[id] is DownloadState.Success) return
        if (downloadJobs[id]?.isActive == true) return
        enqueueDownload(item)
    }

    fun retryFailed() {
        val state = _uiState.value
        val result = state.result ?: return
        result.items
            .filter { state.downloads[it.id] is DownloadState.Failed }
            .forEach { enqueueDownload(it) }
    }

    // ------------------------------------------------------------------ history & settings

    /** Opens a stored parse result as if it had just been parsed. Returns false if it vanished. */
    fun openHistory(id: String): Boolean {
        val entry = _uiState.value.history.firstOrNull { it.id == id } ?: return false
        cancelParse()
        cancelDownloads()
        _uiState.update { current ->
            current.copy(
                input = entry.sourceUrl,
                link = LinkInfo(entry.media.platform, entry.sourceUrl),
                parsing = false,
                result = entry.media,
                parseError = null,
                selected = entry.media.items.map { it.id }.toSet(),
                downloads = emptyMap()
            )
        }
        return true
    }

    /** Re-runs parsing for a history entry (fresh network request, fresh media URLs). */
    fun reparseHistory(id: String) {
        val entry = _uiState.value.history.firstOrNull { it.id == id } ?: return
        cancelParse()
        cancelDownloads()
        _uiState.update { current ->
            current.copy(
                input = entry.sourceUrl,
                link = LinkInfo(entry.media.platform, entry.sourceUrl),
                parsing = false,
                result = null,
                parseError = null,
                selected = emptySet(),
                downloads = emptyMap()
            )
        }
        parse()
    }

    fun deleteHistoryEntry(id: String) {
        val updated = _uiState.value.history.filterNot { it.id == id }
        _uiState.update { it.copy(history = updated) }
        historyStore.saveParsed(updated)
    }

    fun clearHistory() {
        historyStore.saveParsed(emptyList())
        _uiState.update { it.copy(history = emptyList()) }
    }

    fun deleteDownloadRecord(id: String) {
        val updated = _uiState.value.downloadHistory.filterNot { it.id == id }
        _uiState.update { it.copy(downloadHistory = updated) }
        historyStore.saveDownloads(updated)
    }

    fun clearDownloadHistory() {
        historyStore.saveDownloads(emptyList())
        _uiState.update { it.copy(downloadHistory = emptyList()) }
    }

    /** Saves user-defined album folders. Already-running downloads keep their original target. */
    fun updateStorage(settings: StorageSettings) {
        val normalized = StorageSettings(
            imageFolder = normalizeStorageFolder(settings.imageFolder) ?: StorageSettings.DEFAULT_FOLDER,
            videoFolder = normalizeStorageFolder(settings.videoFolder) ?: StorageSettings.DEFAULT_FOLDER
        )
        settingsStore.save(normalized)
        _uiState.update { it.copy(storage = normalized) }
    }

    fun resetStorage() {
        updateStorage(StorageSettings())
    }

    /** Persists the appearance choice; MainActivity observes it to pick light/dark colours. */
    fun setThemeMode(mode: ThemeMode) {
        settingsStore.saveThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
    }

    private fun isDownloadable(download: DownloadState?): Boolean =
        download == null || download is DownloadState.Failed

    private fun enqueueDownload(item: MediaItem) {
        if (downloadJobs[item.id]?.isActive == true) return
        if (_uiState.value.result?.items?.any { it.id == item.id } != true) return
        if (!isDownloadable(_uiState.value.downloads[item.id])) return

        _uiState.update { current ->
            if (current.result?.items?.any { it.id == item.id } != true) return@update current
            current.copy(downloads = current.downloads + (item.id to DownloadState.Queued))
        }
        // Capture the folder now so a settings change cannot move a download mid-flight.
        val storage = _uiState.value.storage

        val job = viewModelScope.launch {
            val selfJob = coroutineContext[Job]
            try {
                val outcome = withContext(Dispatchers.IO) {
                    downloadPermits.withPermit {
                        downloader.download(item, storage) { downloaded, total ->
                            _uiState.update { state ->
                                val active = state.downloads[item.id]
                                if (state.result?.items?.any { it.id == item.id } == true &&
                                    (active is DownloadState.Queued || active is DownloadState.Downloading)
                                ) {
                                    state.copy(
                                        downloads = state.downloads + (
                                            item.id to DownloadState.Downloading(downloaded, total)
                                        )
                                    )
                                } else {
                                    state
                                }
                            }
                        }
                    }
                }
                // The file is already in the gallery at this point; persist its record even if
                // the user has cleared the current result while the download was finishing.
                val record = DownloadRecord(
                    id = UUID.randomUUID().toString(),
                    savedAt = System.currentTimeMillis(),
                    platform = item.platform,
                    mediaType = item.type,
                    displayName = outcome.displayName,
                    location = outcome.relativePath,
                    sizeBytes = outcome.sizeBytes,
                    uri = outcome.uri
                )
                val downloadHistory = withContext(NonCancellable + Dispatchers.IO) {
                    historyStore.addDownload(record)
                }
                _uiState.update { state ->
                    val inCurrentResult = state.result?.items?.any { it.id == item.id } == true
                    state.copy(
                        downloads = if (inCurrentResult) {
                            state.downloads + (
                                item.id to DownloadState.Success(
                                    displayName = outcome.displayName,
                                    location = outcome.relativePath,
                                    sizeBytes = outcome.sizeBytes
                                )
                            )
                        } else {
                            state.downloads
                        },
                        downloadHistory = downloadHistory
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (state.result?.items?.any { it.id == item.id } == true) {
                        state.copy(
                            downloads = state.downloads + (
                                item.id to DownloadState.Failed(downloadErrorMessage(e))
                            )
                        )
                    } else {
                        state
                    }
                }
            } finally {
                if (downloadJobs[item.id] === selfJob) downloadJobs.remove(item.id)
            }
        }
        downloadJobs[item.id] = job
    }

    private fun cancelParse() {
        parseJob?.cancel()
        parseJob = null
    }

    private fun cancelDownloads() {
        val running = downloadJobs.values.toList()
        downloadJobs.clear()
        running.forEach { it.cancel() }
    }
}
