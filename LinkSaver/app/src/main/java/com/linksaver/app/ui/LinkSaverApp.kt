package com.linksaver.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linksaver.app.DownloadState
import com.linksaver.app.MainViewModel
import com.linksaver.app.UiState
import com.linksaver.app.core.MediaItem
import com.linksaver.app.core.MediaType
import com.linksaver.app.core.ParsedMedia
import com.linksaver.app.core.Platform
import com.linksaver.app.data.DownloadRecord
import com.linksaver.app.data.HistoryEntry
import com.linksaver.app.data.StorageSettings
import com.linksaver.app.data.ThemeMode
import com.linksaver.app.data.normalizeStorageFolder
import com.linksaver.app.ui.components.IOSAlertDialog
import com.linksaver.app.ui.components.IOSCheckCircle
import com.linksaver.app.ui.components.IOSDivider
import com.linksaver.app.ui.components.IOSEmptyState
import com.linksaver.app.ui.components.IOSIcon
import com.linksaver.app.ui.components.IOSIconButton
import com.linksaver.app.ui.components.IOSInlineButton
import com.linksaver.app.ui.components.IOSLargeTitleHeader
import com.linksaver.app.ui.components.IOSPrimaryButton
import com.linksaver.app.ui.components.IOSProgressBar
import com.linksaver.app.ui.components.IOSSectionCard
import com.linksaver.app.ui.components.IOSSectionFooter
import com.linksaver.app.ui.components.IOSSectionHeader
import com.linksaver.app.ui.components.IOSSegmentedControl
import com.linksaver.app.ui.components.IOSSpinner
import com.linksaver.app.ui.components.IOSText
import com.linksaver.app.ui.components.IOSTintedButton
import com.linksaver.app.ui.components.PlatformBadge
import com.linksaver.app.ui.theme.LinkSaverDesign
import com.linksaver.app.util.ThumbnailLoader
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ACTION_SELECTED = "download_selected"
private const val ACTION_FAILED = "retry_failed"
private const val ACTION_ONE_PREFIX = "retry_one:"
private const val APP_VERSION = "Roxy 1.1"
private const val APP_AUTHOR = "Roxy"
private const val APP_LICENSE = "MIT License"

private enum class StorageField { IMAGE, VIDEO }

/**
 * Apple HIG-inspired single-activity UI.
 *
 * Three tabs (解析 / 历史 / 设置) share an iOS-like inset-grouped layout. The parsed
 * result list opens as a rounded bottom page sheet. Light/dark colours and all motion
 * (tab cross-fades, bottom bar selection, sheet slide, spring press feedback, theme
 * cross-fade) are custom Compose implementations so no Material look leaks through.
 */
@Composable
fun LinkSaverApp(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = LinkSaverDesign.colors

    var tab by rememberSaveable { mutableStateOf(0) }
    var showResult by rememberSaveable { mutableStateOf(false) }
    var pendingAction by rememberSaveable { mutableStateOf<String?>(null) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }

    // Android 10+ uses MediaStore and needs no storage permission. Android 8/9 need
    // WRITE_EXTERNAL_STORAGE for the public Pictures/Movies directories.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingAction
        pendingAction = null
        if (!granted) {
            permissionDenied = true
        } else if (action != null) {
            when {
                action == ACTION_SELECTED -> viewModel.downloadSelected()
                action == ACTION_FAILED -> viewModel.retryFailed()
                action.startsWith(ACTION_ONE_PREFIX) ->
                    viewModel.retryDownload(action.removePrefix(ACTION_ONE_PREFIX))
            }
        }
    }

    fun withPermission(action: String, block: () -> Unit) {
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingAction = action
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            block()
        }
    }

    fun pasteFromClipboard() {
        val text = clipboard.getText()?.text
        if (text.isNullOrBlank()) {
            Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
        } else {
            viewModel.onInputChange(text)
            showResult = false
        }
    }

    fun parseNow() {
        hideKeyboard(context)
        showResult = true
        viewModel.parse()
    }

    val activeDownloads = state.downloads.values.count {
        it is DownloadState.Queued || it is DownloadState.Downloading
    }

    BackHandler(enabled = showResult) { showResult = false }

    Box(modifier = Modifier.fillMaxSize().background(colors.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).statusBarsPadding()) {
                AnimatedContent(
                    targetState = tab,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val forward = targetState > initialState
                        (slideInHorizontally(
                            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
                        ) { width -> if (forward) width / 5 else -width / 5 } +
                            fadeIn(animationSpec = tween(durationMillis = 240))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing)
                            ) { width -> if (forward) -width / 6 else width / 6 } +
                                fadeOut(animationSpec = tween(durationMillis = 160)))
                    },
                    label = "tabContent"
                ) { currentTab ->
                    when (currentTab) {
                        0 -> ParseTab(
                            state = state,
                            onInput = { viewModel.onInputChange(it) },
                            onPaste = { pasteFromClipboard() },
                            onClear = {
                                viewModel.clear()
                                showResult = false
                                hideKeyboard(context)
                            },
                            onParse = { parseNow() },
                            onOpenResult = { showResult = true }
                        )

                        1 -> HistoryTab(
                            history = state.history,
                            downloadHistory = state.downloadHistory,
                            onOpenHistory = { id ->
                                if (viewModel.openHistory(id)) {
                                    hideKeyboard(context)
                                    tab = 0
                                    showResult = true
                                }
                            },
                            onReparseHistory = { id ->
                                viewModel.reparseHistory(id)
                                hideKeyboard(context)
                                tab = 0
                                showResult = true
                            },
                            onDeleteHistory = { id -> viewModel.deleteHistoryEntry(id) },
                            onClearHistory = { viewModel.clearHistory() },
                            onDeleteDownload = { id -> viewModel.deleteDownloadRecord(id) },
                            onClearDownloads = { viewModel.clearDownloadHistory() }
                        )

                        else -> SettingsTab(
                            state = state,
                            onThemeMode = { viewModel.setThemeMode(it) },
                            onUpdateStorage = { viewModel.updateStorage(it) },
                            onResetStorage = { viewModel.resetStorage() }
                        )
                    }
                }
            }
            IOSTabBar(
                selected = tab,
                showActivityDot = activeDownloads > 0,
                onSelect = { target ->
                    if (target != tab) {
                        hideKeyboard(context)
                        tab = target
                    }
                }
            )
        }

        // Result page sheet: the scrim fades while the rounded card springs up from the bottom.
        AnimatedVisibility(
            visible = showResult,
            enter = fadeIn(animationSpec = tween(durationMillis = 220)),
            exit = fadeOut(animationSpec = tween(durationMillis = 180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showResult = false }
                    )
            )
        }
        AnimatedVisibility(
            visible = showResult,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
            ) { height -> height } + fadeIn(animationSpec = tween(durationMillis = 200)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 280, easing = FastOutLinearInEasing)
            ) { height -> height } + fadeOut(animationSpec = tween(durationMillis = 180)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            ResultSheet(
                state = state,
                onDismiss = { showResult = false },
                onRetryParse = { parseNow() },
                onToggle = { viewModel.toggleSelection(it) },
                onSelectAll = { viewModel.setAllSelected(it) },
                onDownload = {
                    withPermission(ACTION_SELECTED) { viewModel.downloadSelected() }
                },
                onRetryDownload = { id ->
                    withPermission(ACTION_ONE_PREFIX + id) { viewModel.retryDownload(id) }
                },
                onRetryFailed = {
                    withPermission(ACTION_FAILED) { viewModel.retryFailed() }
                }
            )
        }
    }

    if (permissionDenied) {
        IOSAlertDialog(
            title = "需要存储权限",
            message = "Android 9 及以下系统需要「存储」权限，才能把图片和视频保存到系统相册。请在系统设置中为「链接收藏家」开启该权限。",
            confirmText = "前往设置",
            dismissText = "取消",
            onConfirm = {
                permissionDenied = false
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            },
            onDismiss = { permissionDenied = false }
        )
    }
}

// ---------------------------------------------------------------------------
// 解析 tab
// ---------------------------------------------------------------------------

@Composable
private fun ParseTab(
    state: UiState,
    onInput: (String) -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    onParse: () -> Unit,
    onOpenResult: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            IOSLargeTitleHeader(
                title = "链接收藏家",
                subtitle = "Roxy 1.1 · 保存分享中的图片与视频到系统相册"
            )
        }

        item {
            LinkInputCard(
                state = state,
                onInput = onInput,
                onPaste = onPaste,
                onClear = onClear,
                onParse = onParse
            )
        }

        item {
            IOSSectionFooter(
                text = "支持微信公众号文章、小红书笔记与抖音短视频的公开分享链接；短链、重定向和带口令的分享文案会自动提取链接。"
            )
        }

        if (state.parseError != null && state.result == null) {
            item {
                ParseErrorCard(message = state.parseError.orEmpty())
            }
        }

        val result = state.result
        if (result != null) {
            item {
                Column {
                    IOSSectionHeader(text = "解析结果")
                    ResultPreviewCard(result = result, onOpenResult = onOpenResult)
                    IOSSectionFooter(
                        text = "解析结果已自动保存到「历史」；平台媒体链接过期后可在历史中重新解析。"
                    )
                }
            }
        }

        item {
            UsageGuide()
        }
    }
}

@Composable
private fun LinkInputCard(
    state: UiState,
    onInput: (String) -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    onParse: () -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fieldBackground by animateColorAsState(
        targetValue = if (focused) colors.card else colors.secondaryFill,
        animationSpec = tween(durationMillis = 180),
        label = "linkFieldBackground"
    )
    val fieldBorder by animateColorAsState(
        targetValue = if (focused) colors.blue.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "linkFieldBorder"
    )
    val fieldShape = RoundedCornerShape(16.dp)

    IOSSectionCard {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(fieldShape)
                    .background(fieldBackground)
                    .border(1.5.dp, fieldBorder, fieldShape)
            ) {
                BasicTextField(
                    value = state.input,
                    onValueChange = onInput,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = type.body.copy(color = colors.label),
                    cursorBrush = SolidColor(colors.blue),
                    maxLines = 4,
                    interactionSource = interaction,
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            if (state.input.isEmpty()) {
                                IOSText(
                                    text = "粘贴分享链接或整段分享文案",
                                    style = type.body,
                                    color = colors.tertiaryLabel
                                )
                            }
                            innerTextField()
                        }
                    }
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val link = state.link
                if (link != null) {
                    PlatformBadge(platform = link.platform, size = 22.dp)
                    Spacer(Modifier.width(7.dp))
                    IOSText(
                        text = "已识别：${link.platform.displayName}",
                        style = type.subheadline,
                        color = colors.label,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    IOSText(
                        text = if (state.input.isBlank()) {
                            "自动识别公众号 · 小红书 · 抖音"
                        } else {
                            "未识别到受支持的平台链接"
                        },
                        style = type.subheadline,
                        color = if (state.input.isBlank()) colors.secondaryLabel else colors.red,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.input.isNotEmpty()) {
                    IOSInlineButton(text = "清空", onClick = onClear)
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IOSTintedButton(
                    text = "粘贴",
                    onClick = onPaste,
                    icon = Icons.Rounded.ContentPaste,
                    height = 48.dp,
                    modifier = Modifier.weight(1f)
                )
                IOSPrimaryButton(
                    text = "解析链接",
                    onClick = onParse,
                    loading = state.parsing,
                    enabled = state.input.isNotBlank(),
                    icon = Icons.Rounded.Link,
                    height = 48.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ParseErrorCard(message: String) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    IOSSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(colors.red.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                IOSIcon(
                    imageVector = Icons.Rounded.Warning,
                    tint = colors.red,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                IOSText(text = "解析失败", style = type.headline, color = colors.label)
                Spacer(Modifier.height(3.dp))
                IOSText(
                    text = message,
                    style = type.footnote,
                    color = colors.secondaryLabel
                )
            }
        }
    }
}

@Composable
private fun ResultPreviewCard(result: ParsedMedia, onOpenResult: () -> Unit) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    IOSSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlatformBadge(platform = result.platform, size = 36.dp)
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                IOSText(
                    text = result.title.ifBlank { "未命名内容" },
                    style = type.headline,
                    color = colors.label,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val byline = buildList {
                    result.author?.takeIf { it.isNotBlank() }?.let { add(it) }
                    add(mediaSummary(result))
                }.joinToString(" · ")
                IOSText(
                    text = byline,
                    style = type.footnote,
                    color = colors.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IOSDivider()
        Column(modifier = Modifier.padding(14.dp)) {
            IOSTintedButton(
                text = "查看 ${result.items.size} 项内容并下载",
                onClick = onOpenResult,
                icon = Icons.Rounded.Download,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun UsageGuide() {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Column {
        IOSSectionHeader(text = "使用方式")
        IOSSectionCard {
            GuideStep(number = "1", text = "粘贴分享链接，或带口令的整段分享文案")
            IOSDivider(indent = 48.dp)
            GuideStep(number = "2", text = "应用自动识别平台，解析出图片和视频列表")
            IOSDivider(indent = 48.dp)
            GuideStep(number = "3", text = "勾选需要的内容，下载保存到系统相册")
            IOSDivider(indent = 48.dp)
            GuideStep(number = "4", text = "在「历史」中回看解析记录，在「设置」中更改保存位置")
        }
        IOSSectionFooter(
            text = "解析与下载全部在本机完成，无需登录，也不经过任何后端服务器。"
        )
    }
}

@Composable
private fun GuideStep(number: String, text: String) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(colors.blue.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            IOSText(
                text = number,
                style = type.caption.copy(fontWeight = FontWeight.Bold),
                color = colors.blue,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(12.dp))
        IOSText(
            text = text,
            style = type.subheadline,
            color = colors.label,
            modifier = Modifier.weight(1f)
        )
    }
}

// ---------------------------------------------------------------------------
// 历史 tab
// ---------------------------------------------------------------------------

@Composable
private fun HistoryTab(
    history: List<HistoryEntry>,
    downloadHistory: List<DownloadRecord>,
    onOpenHistory: (String) -> Unit,
    onReparseHistory: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDeleteDownload: (String) -> Unit,
    onClearDownloads: () -> Unit
) {
    var section by rememberSaveable { mutableStateOf(0) }
    var pendingDeleteParsed by remember { mutableStateOf<HistoryEntry?>(null) }
    var pendingDeleteDownload by remember { mutableStateOf<DownloadRecord?>(null) }
    var confirmClearParsed by remember { mutableStateOf(false) }
    var confirmClearDownloads by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 4.dp)
        ) {
            IOSLargeTitleHeader(
                title = "历史",
                subtitle = "解析记录与已保存文件"
            )
            Spacer(Modifier.height(14.dp))
            IOSSegmentedControl(
                options = listOf("解析记录", "下载记录"),
                selectedIndex = section,
                onSelect = { section = it }
            )
        }

        AnimatedContent(
            targetState = section,
            modifier = Modifier.fillMaxWidth().weight(1f),
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                ) { width -> if (forward) width / 6 else -width / 6 } +
                    fadeIn(animationSpec = tween(durationMillis = 220))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(durationMillis = 200, easing = FastOutLinearInEasing)
                    ) { width -> if (forward) -width / 8 else width / 8 } +
                        fadeOut(animationSpec = tween(durationMillis = 150)))
            },
            label = "historySection"
        ) { currentSection ->
            if (currentSection == 0) {
                ParsedHistoryList(
                    entries = history,
                    onOpen = onOpenHistory,
                    onReparse = onReparseHistory,
                    onDeleteRequest = { pendingDeleteParsed = it },
                    onClearRequest = { confirmClearParsed = true }
                )
            } else {
                DownloadHistoryList(
                    records = downloadHistory,
                    onDeleteRequest = { pendingDeleteDownload = it },
                    onClearRequest = { confirmClearDownloads = true }
                )
            }
        }
    }

    pendingDeleteParsed?.let { entry ->
        IOSAlertDialog(
            title = "删除这条解析记录？",
            message = "只会删除本机的解析历史，不会删除已经保存到相册的文件。",
            confirmText = "删除",
            dismissText = "取消",
            destructive = true,
            onConfirm = {
                onDeleteHistory(entry.id)
                pendingDeleteParsed = null
            },
            onDismiss = { pendingDeleteParsed = null }
        )
    }

    pendingDeleteDownload?.let { record ->
        IOSAlertDialog(
            title = "删除这条下载记录？",
            message = "只会删除这条记录，不会删除相册中的文件。",
            confirmText = "删除",
            dismissText = "取消",
            destructive = true,
            onConfirm = {
                onDeleteDownload(record.id)
                pendingDeleteDownload = null
            },
            onDismiss = { pendingDeleteDownload = null }
        )
    }

    if (confirmClearParsed) {
        IOSAlertDialog(
            title = "清空解析记录？",
            message = "将删除全部 ${history.size} 条解析历史，不会删除已经保存到相册的文件。",
            confirmText = "清空",
            dismissText = "取消",
            destructive = true,
            onConfirm = {
                onClearHistory()
                confirmClearParsed = false
            },
            onDismiss = { confirmClearParsed = false }
        )
    }

    if (confirmClearDownloads) {
        IOSAlertDialog(
            title = "清空下载记录？",
            message = "将删除全部 ${downloadHistory.size} 条下载记录，不会删除相册中的文件。",
            confirmText = "清空",
            dismissText = "取消",
            destructive = true,
            onConfirm = {
                onClearDownloads()
                confirmClearDownloads = false
            },
            onDismiss = { confirmClearDownloads = false }
        )
    }
}

@Composable
private fun ParsedHistoryList(
    entries: List<HistoryEntry>,
    onOpen: (String) -> Unit,
    onReparse: (String) -> Unit,
    onDeleteRequest: (HistoryEntry) -> Unit,
    onClearRequest: () -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    if (entries.isEmpty()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                Spacer(Modifier.height(28.dp))
                IOSEmptyState(
                    imageVector = Icons.Rounded.History,
                    title = "还没有解析记录",
                    message = "在「解析」页粘贴并解析分享链接后，结果会自动保存在这里，可随时打开或重新解析。"
                )
            }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "parsed-header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IOSText(
                    text = "共 ${entries.size} 条 · 最多保留 30 条",
                    style = type.footnote,
                    color = colors.secondaryLabel,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                IOSInlineButton(
                    text = "清空",
                    onClick = onClearRequest,
                    color = colors.red
                )
            }
        }
        items(entries, key = { it.id }) { entry ->
            ParsedHistoryCard(
                entry = entry,
                onOpen = { onOpen(entry.id) },
                onReparse = { onReparse(entry.id) },
                onDelete = { onDeleteRequest(entry) },
                modifier = Modifier.animateItem()
            )
        }
    }
}

@Composable
private fun ParsedHistoryCard(
    entry: HistoryEntry,
    onOpen: () -> Unit,
    onReparse: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val media = entry.media
    IOSSectionCard(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                PlatformBadge(platform = media.platform, size = 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    IOSText(
                        text = media.title.ifBlank { "未命名内容" },
                        style = type.headline,
                        color = colors.label,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    val byline = buildList {
                        media.author?.takeIf { it.isNotBlank() }?.let { add(it) }
                        add(formatTimestamp(entry.savedAt))
                    }.joinToString(" · ")
                    IOSText(
                        text = byline,
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    IOSText(
                        text = mediaSummary(media),
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(4.dp))
                IOSIconButton(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "删除解析记录",
                    onClick = onDelete,
                    tint = colors.red,
                    background = colors.fill,
                    size = 36.dp,
                    iconSize = 17.dp
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IOSTintedButton(
                    text = "打开结果",
                    onClick = onOpen,
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    height = 44.dp,
                    modifier = Modifier.weight(1f)
                )
                IOSTintedButton(
                    text = "重新解析",
                    onClick = onReparse,
                    icon = Icons.Rounded.Refresh,
                    height = 44.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DownloadHistoryList(
    records: List<DownloadRecord>,
    onDeleteRequest: (DownloadRecord) -> Unit,
    onClearRequest: () -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val context = LocalContext.current
    if (records.isEmpty()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                Spacer(Modifier.height(28.dp))
                IOSEmptyState(
                    imageVector = Icons.Rounded.Download,
                    title = "还没有下载记录",
                    message = "成功保存到系统相册的图片和视频会记录在这里，方便回看保存位置。"
                )
            }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "downloads-header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IOSText(
                    text = "共 ${records.size} 条 · 最多保留 100 条",
                    style = type.footnote,
                    color = colors.secondaryLabel,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                IOSInlineButton(
                    text = "清空",
                    onClick = onClearRequest,
                    color = colors.red
                )
            }
        }
        items(records, key = { it.id }) { record ->
            DownloadHistoryCard(
                record = record,
                onOpen = { openInGallery(context, record) },
                onDelete = { onDeleteRequest(record) },
                modifier = Modifier.animateItem()
            )
        }
    }
}

@Composable
private fun DownloadHistoryCard(
    record: DownloadRecord,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    IOSSectionCard(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                PlatformBadge(platform = record.platform, size = 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    IOSText(
                        text = record.displayName,
                        style = type.headline,
                        color = colors.label,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    IOSText(
                        text = "${record.mediaType.label} · ${formatBytes(record.sizeBytes) ?: "大小未知"} · ${formatTimestamp(record.savedAt)}",
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    IOSText(
                        text = "${record.location}/${record.displayName}",
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(4.dp))
                IOSIconButton(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "删除下载记录",
                    onClick = onDelete,
                    tint = colors.red,
                    background = colors.fill,
                    size = 36.dp,
                    iconSize = 17.dp
                )
            }
            Spacer(Modifier.height(10.dp))
            IOSTintedButton(
                text = "在相册中查看",
                onClick = onOpen,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 设置 tab
// ---------------------------------------------------------------------------

@Composable
private fun SettingsTab(
    state: UiState,
    onThemeMode: (ThemeMode) -> Unit,
    onUpdateStorage: (StorageSettings) -> Unit,
    onResetStorage: () -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val saved = state.downloads.values.filterIsInstance<DownloadState.Success>()
    val failed = state.downloads.values.count { it is DownloadState.Failed }
    val active = state.downloads.values.count {
        it is DownloadState.Queued || it is DownloadState.Downloading
    }
    var editingField by remember { mutableStateOf<StorageField?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            IOSLargeTitleHeader(
                title = "设置",
                subtitle = "外观、保存位置与下载记录"
            )
        }

        item {
            Column {
                IOSSectionHeader(text = "外观")
                IOSSectionCard {
                    Column(modifier = Modifier.padding(12.dp)) {
                        IOSSegmentedControl(
                            options = ThemeMode.entries.map { it.label },
                            selectedIndex = state.themeMode.ordinal,
                            onSelect = { index -> onThemeMode(ThemeMode.entries[index]) }
                        )
                        Spacer(Modifier.height(10.dp))
                        IOSText(
                            text = when (state.themeMode) {
                                ThemeMode.SYSTEM -> "跟随系统：自动使用系统的浅色或深色外观。"
                                ThemeMode.LIGHT -> "浅色：始终使用浅色外观。"
                                ThemeMode.DARK -> "深色：始终使用深色外观。"
                            },
                            style = type.footnote,
                            color = colors.secondaryLabel,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
                IOSSectionFooter(
                    text = "切换外观时颜色会平滑过渡，并同步状态栏与导航栏图标；选择会立即保存。"
                )
            }
        }

        item {
            Column {
                IOSSectionHeader(text = "保存位置")
                IOSSectionCard {
                    StorageRow(
                        label = "图片",
                        directory = state.storage.imageDirectory,
                        onEdit = { editingField = StorageField.IMAGE }
                    )
                    IOSDivider()
                    StorageRow(
                        label = "视频",
                        directory = state.storage.videoDirectory,
                        onEdit = { editingField = StorageField.VIDEO }
                    )
                    IOSDivider()
                    SettingsRow(
                        label = "保存方式",
                        value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            "系统媒体库（MediaStore）"
                        } else {
                            "公共目录 + 存储权限"
                        }
                    )
                    if (!state.storage.isDefault) {
                        IOSDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IOSInlineButton(
                                text = "恢复默认位置",
                                onClick = { showResetConfirm = true },
                                color = colors.red
                            )
                        }
                    }
                }
                IOSSectionFooter(
                    text = buildString {
                        append("图片保存到 ${state.storage.imageDirectory}，视频保存到 ${state.storage.videoDirectory}。")
                        append(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                "文件通过系统媒体库写入，会出现在系统相册中。"
                            } else {
                                "Android 9 及以下系统会申请存储权限，文件写入公共相册目录。"
                            }
                        )
                    }
                )
            }
        }

        item {
            Column {
                IOSSectionHeader(text = "本次下载")
                SessionDownloadsCard(saved = saved, active = active, failed = failed)
                IOSSectionFooter(
                    text = "失败的项目可以在解析结果中单项重试，或点击「重试失败项」。完整的下载记录在「历史」中查看；文件保存到系统相册后不会随应用数据清除而删除。"
                )
            }
        }

        item {
            Column {
                IOSSectionHeader(text = "支持的平台")
                IOSSectionCard {
                    PlatformInfoRow(
                        platform = Platform.WECHAT,
                        title = "微信公众号文章",
                        subtitle = "文章内的图片与「视频」消息（mpvideo）"
                    )
                    IOSDivider()
                    PlatformInfoRow(
                        platform = Platform.XHS,
                        title = "小红书笔记",
                        subtitle = "图文笔记的图片、视频笔记的视频"
                    )
                    IOSDivider()
                    PlatformInfoRow(
                        platform = Platform.DOUYIN,
                        title = "抖音短视频",
                        subtitle = "公开视频的视频文件"
                    )
                }
                IOSSectionFooter(text = "在「解析」页粘贴链接或整段分享文案后会自动识别平台；无需登录账号。")
            }
        }

        item {
            Column {
                IOSSectionHeader(text = "已知限制")
                IOSSectionCard {
                    LimitRow(text = "需要登录、私密或已失效的链接无法解析")
                    IOSDivider()
                    LimitRow(text = "微信公众号「视频号」卡片、腾讯视频等外链暂不支持")
                    IOSDivider()
                    LimitRow(text = "平台媒体链接有时效签名，长时间后失效需重新解析")
                    IOSDivider()
                    LimitRow(text = "小红书部分笔记可能因平台风控返回空数据")
                }
            }
        }

        item {
            Column {
                IOSSectionHeader(text = "关于")
                IOSSectionCard {
                    SettingsRow(label = "应用", value = "链接收藏家")
                    IOSDivider()
                    SettingsRow(label = "版本", value = APP_VERSION)
                    IOSDivider()
                    SettingsRow(label = "署名", value = APP_AUTHOR)
                    IOSDivider()
                    SettingsRow(label = "开源许可", value = APP_LICENSE)
                    IOSDivider()
                    SettingsRow(label = "最低系统", value = "Android 8.0（API 26）")
                    IOSDivider()
                    SettingsRow(label = "界面风格", value = "Apple HIG · 圆角卡片")
                    IOSDivider()
                    SettingsRow(label = "当前外观", value = state.themeMode.label)
                }
                IOSSectionFooter(
                    text = "© 2026 Roxy · 以 MIT License 开源。欢迎学习、修改与再分发，请保留版权、署名与许可声明。"
                )
            }
        }

        item {
            Column {
                IOSSectionHeader(text = "开源提示")
                IOSSectionCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        IOSText(
                            text = "本项目源代码以 MIT License 公开，署名 Roxy。你可以自由使用、修改和再分发，但需保留版权与许可声明。",
                            style = type.footnote,
                            color = colors.secondaryLabel
                        )
                        Spacer(Modifier.height(8.dp))
                        IOSText(
                            text = "解析逻辑参考 wechat-article-parser、XHS-Downloader 与 douyin_parse，均为本地 Kotlin 实现；本应用与上述平台及参考项目作者无关联。",
                            style = type.footnote,
                            color = colors.tertiaryLabel
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IOSText(
                    text = APP_VERSION,
                    style = type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.secondaryLabel
                )
                Spacer(Modifier.height(2.dp))
                IOSText(
                    text = "Designed & developed by ${APP_AUTHOR} · ${APP_LICENSE}",
                    style = type.caption,
                    color = colors.tertiaryLabel
                )
            }
        }
    }

    editingField?.let { field ->
        val isImage = field == StorageField.IMAGE
        val storage = state.storage
        StorageFolderDialog(
            title = if (isImage) "更改图片保存位置" else "更改视频保存位置",
            baseDirectory = if (isImage) "Pictures" else "Movies",
            initialFolder = if (isImage) storage.imageFolder else storage.videoFolder,
            onDismiss = { editingField = null },
            onSave = { folder ->
                if (isImage) {
                    onUpdateStorage(storage.copy(imageFolder = folder))
                } else {
                    onUpdateStorage(storage.copy(videoFolder = folder))
                }
                editingField = null
            }
        )
    }

    if (showResetConfirm) {
        IOSAlertDialog(
            title = "恢复默认保存位置？",
            message = "图片和视频都将保存到 LinkSaver 文件夹（Pictures/LinkSaver 与 Movies/LinkSaver）。已经保存的文件不会被移动。",
            confirmText = "恢复默认",
            dismissText = "取消",
            destructive = true,
            onConfirm = {
                onResetStorage()
                showResetConfirm = false
            },
            onDismiss = { showResetConfirm = false }
        )
    }
}

@Composable
private fun SettingsRow(label: String, value: String) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IOSText(text = label, style = type.body, color = colors.label)
        Spacer(Modifier.width(16.dp))
        IOSText(
            text = value,
            style = type.subheadline.copy(textAlign = TextAlign.End),
            color = colors.secondaryLabel,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StorageRow(label: String, directory: String, onEdit: () -> Unit) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            IOSText(text = label, style = type.body, color = colors.label)
            Spacer(Modifier.height(2.dp))
            IOSText(
                text = directory,
                style = type.footnote,
                color = colors.secondaryLabel,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        IOSInlineButton(text = "更改", onClick = onEdit)
    }
}

@Composable
private fun SessionDownloadsCard(
    saved: List<DownloadState.Success>,
    active: Int,
    failed: Int
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    IOSSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            failed > 0 -> colors.orange
                            active > 0 -> colors.blue
                            saved.isNotEmpty() -> colors.green
                            else -> colors.gray
                        }
                    )
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                IOSText(
                    text = "已保存 ${saved.size} 项",
                    style = type.body,
                    color = colors.label
                )
                Spacer(Modifier.height(2.dp))
                IOSText(
                    text = "进行中 $active · 失败 $failed",
                    style = type.footnote,
                    color = colors.secondaryLabel
                )
            }
        }
        if (saved.isNotEmpty()) {
            IOSDivider()
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IOSText(
                    text = "最近保存",
                    style = type.footnote.copy(fontWeight = FontWeight.Medium),
                    color = colors.secondaryLabel
                )
                saved.takeLast(5).reversed().forEach { item ->
                    Column {
                        IOSText(
                            text = item.displayName,
                            style = type.subheadline,
                            color = colors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(1.dp))
                        IOSText(
                            text = "${item.location}/${item.displayName} · ${formatBytes(item.sizeBytes) ?: "大小未知"}",
                            style = type.caption,
                            color = colors.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlatformInfoRow(platform: Platform, title: String, subtitle: String) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlatformBadge(platform = platform, size = 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            IOSText(text = title, style = type.body, color = colors.label)
            Spacer(Modifier.height(2.dp))
            IOSText(text = subtitle, style = type.footnote, color = colors.secondaryLabel)
        }
    }
}

@Composable
private fun LimitRow(text: String) {
    val colors = LinkSaverDesign.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(colors.gray)
        )
        Spacer(Modifier.width(10.dp))
        IOSText(
            text = text,
            style = LinkSaverDesign.type.subheadline,
            color = colors.label,
            modifier = Modifier.weight(1f)
        )
    }
}

/** HIG-style modal card for editing the album folder under Pictures/Movies. */
@Composable
private fun StorageFolderDialog(
    title: String,
    baseDirectory: String,
    initialFolder: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    var value by remember { mutableStateOf(initialFolder) }
    var error by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val borderColor by animateColorAsState(
        targetValue = if (focused) colors.blue.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "storageFieldBorder"
    )
    val fieldShape = RoundedCornerShape(14.dp)
    val dialogShape = RoundedCornerShape(30.dp)

    LaunchedEffect(Unit) {
        // Wait for the dialog window to attach before asking the text field for focus.
        delay(150)
        runCatching { focusRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .imePadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .shadow(
                        elevation = 26.dp,
                        shape = dialogShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.18f),
                        spotColor = Color.Black.copy(alpha = 0.18f)
                    )
                    .clip(dialogShape)
                    .background(colors.alertBackground)
                    // Consume taps so they do not dismiss the dialog through the scrim.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(20.dp)
            ) {
                IOSText(text = title, style = type.title2, color = colors.label)
                Spacer(Modifier.height(6.dp))
                IOSText(
                    text = "保存到 $baseDirectory 下的相册文件夹。可用 / 创建多级文件夹，例如 LinkSaver/旅行。",
                    style = type.footnote,
                    color = colors.secondaryLabel
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(fieldShape)
                        .background(colors.fill)
                        .border(1.5.dp, borderColor, fieldShape)
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = {
                            if (it.length <= 96) {
                                value = it
                                error = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                        textStyle = type.body.copy(color = colors.label),
                        cursorBrush = SolidColor(colors.blue),
                        singleLine = true,
                        interactionSource = interaction,
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                if (value.isEmpty()) {
                                    IOSText(
                                        text = StorageSettings.DEFAULT_FOLDER,
                                        style = type.body,
                                        color = colors.tertiaryLabel
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                val preview = normalizeStorageFolder(value)
                IOSText(
                    text = if (preview != null) "最终位置：$baseDirectory/$preview" else "文件夹名称不合法",
                    style = type.caption,
                    color = if (preview != null) colors.secondaryLabel else colors.red,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                error?.let { message ->
                    Spacer(Modifier.height(4.dp))
                    IOSText(text = message, style = type.footnote, color = colors.red)
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IOSTintedButton(
                        text = "取消",
                        onClick = onDismiss,
                        height = 48.dp,
                        modifier = Modifier.weight(1f)
                    )
                    IOSPrimaryButton(
                        text = "保存",
                        onClick = {
                            val normalized = normalizeStorageFolder(value)
                            if (normalized == null) {
                                error = "名称不合法：最多 4 级，单级不超过 40 个字符，不能包含 \\ / : * ? \" < > | 等字符，也不能以 . 开头或结尾。"
                            } else {
                                onSave(normalized)
                            }
                        },
                        height = 48.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Bottom tab bar
// ---------------------------------------------------------------------------

@Composable
private fun IOSTabBar(
    selected: Int,
    showActivityDot: Boolean,
    onSelect: (Int) -> Unit
) {
    val colors = LinkSaverDesign.colors
    Column(modifier = Modifier.fillMaxWidth().background(colors.tabBar)) {
        Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(56.dp)
        ) {
            TabBarItem(
                label = "解析",
                icon = Icons.Rounded.Link,
                selected = selected == 0,
                showDot = showActivityDot,
                onClick = { onSelect(0) },
                modifier = Modifier.weight(1f)
            )
            TabBarItem(
                label = "历史",
                icon = Icons.Rounded.History,
                selected = selected == 1,
                showDot = false,
                onClick = { onSelect(1) },
                modifier = Modifier.weight(1f)
            )
            TabBarItem(
                label = "设置",
                icon = Icons.Rounded.Settings,
                selected = selected == 2,
                showDot = false,
                onClick = { onSelect(2) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TabBarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    showDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tint by animateColorAsState(
        targetValue = if (selected) colors.blue else colors.gray,
        animationSpec = tween(durationMillis = 200),
        label = "tabTint"
    )
    val pillColor by animateColorAsState(
        targetValue = if (selected) colors.blue.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = tween(durationMillis = 220),
        label = "tabPill"
    )
    val iconScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.90f
            selected -> 1.06f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tabIconScale"
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(52.dp)
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(pillColor)
                )
                IOSIcon(
                    imageVector = icon,
                    tint = tint,
                    modifier = Modifier
                        .size(23.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
                if (showDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 2.dp, y = (-1).dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.red)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            IOSText(
                text = label,
                style = type.tab,
                color = tint,
                maxLines = 1
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Result page sheet
// ---------------------------------------------------------------------------

/**
 * Rounded bottom sheet shown above the tab bar while [UiState.result] is being reviewed.
 * The parent animates its entry/exit; the sheet keeps the header and download dock fixed.
 */
@Composable
private fun ResultSheet(
    state: UiState,
    onDismiss: () -> Unit,
    onRetryParse: () -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onRetryDownload: (String) -> Unit,
    onRetryFailed: () -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val result = state.result

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(colors.card)
            // Consume taps so they do not dismiss the sheet through the scrim.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(colors.controlStroke.copy(alpha = 0.65f))
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                IOSText(
                    text = "解析结果",
                    style = type.title2,
                    color = colors.label,
                    maxLines = 1
                )
                if (result != null && !state.parsing) {
                    IOSText(
                        text = "${result.platform.displayName} · ${result.items.size} 项内容",
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        maxLines = 1
                    )
                }
            }
            IOSInlineButton(text = "完成", onClick = onDismiss)
        }

        when {
            state.parsing -> ParsingState()
            result == null -> ErrorState(
                message = state.parseError ?: "请检查链接后重试。",
                onDismiss = onDismiss,
                onRetry = onRetryParse
            )

            else -> ResultContent(
                state = state,
                result = result,
                onToggle = onToggle,
                onSelectAll = onSelectAll,
                onDownload = onDownload,
                onRetryDownload = onRetryDownload,
                onRetryFailed = onRetryFailed
            )
        }
    }
}

@Composable
private fun ColumnScope.ParsingState() {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Column(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        IOSSpinner(modifier = Modifier.size(30.dp), color = colors.blue, strokeWidth = 2.5.dp)
        Spacer(Modifier.height(16.dp))
        IOSText(
            text = "正在解析链接…",
            style = type.headline.copy(textAlign = TextAlign.Center),
            color = colors.label
        )
        Spacer(Modifier.height(4.dp))
        IOSText(
            text = "正在获取页面并提取图片与视频",
            style = type.footnote.copy(textAlign = TextAlign.Center),
            color = colors.secondaryLabel
        )
    }
}

@Composable
private fun ColumnScope.ErrorState(message: String, onDismiss: () -> Unit, onRetry: () -> Unit) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    Column(
        modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(colors.red.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            IOSIcon(
                imageVector = Icons.Rounded.Warning,
                tint = colors.red,
                modifier = Modifier.size(25.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        IOSText(
            text = "无法解析这个链接",
            style = type.headline.copy(textAlign = TextAlign.Center),
            color = colors.label
        )
        Spacer(Modifier.height(6.dp))
        IOSText(
            text = message,
            style = type.footnote.copy(textAlign = TextAlign.Center),
            color = colors.secondaryLabel
        )
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IOSTintedButton(
                text = "关闭",
                onClick = onDismiss,
                height = 46.dp,
                modifier = Modifier.weight(1f)
            )
            IOSPrimaryButton(
                text = "重试",
                onClick = onRetry,
                icon = Icons.Rounded.Refresh,
                height = 46.dp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ColumnScope.ResultContent(
    state: UiState,
    result: ParsedMedia,
    onToggle: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onRetryDownload: (String) -> Unit,
    onRetryFailed: () -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type

    val allSelected = result.items.isNotEmpty() && result.items.all { it.id in state.selected }
    val someSelected = result.items.any { it.id in state.selected }

    val downloadEntries = result.items.mapNotNull { item ->
        state.downloads[item.id]?.let { item to it }
    }
    val activeCount = downloadEntries.count { (_, d) ->
        d is DownloadState.Queued || d is DownloadState.Downloading
    }
    val successCount = downloadEntries.count { (_, d) -> d is DownloadState.Success }
    val failedCount = downloadEntries.count { (_, d) -> d is DownloadState.Failed }

    var totalKnown = true
    var denominator = 0L
    var numerator = 0L
    for ((item, download) in downloadEntries) {
        val denom = when (download) {
            is DownloadState.Downloading -> download.total ?: item.sizeBytes
            is DownloadState.Success -> download.sizeBytes
            is DownloadState.Queued -> item.sizeBytes
            is DownloadState.Failed -> item.sizeBytes
        }
        val num = when (download) {
            is DownloadState.Downloading -> download.downloaded
            is DownloadState.Success -> download.sizeBytes
            else -> 0L
        }
        if (denom == null || denom <= 0L) {
            totalKnown = false
        } else {
            denominator += denom
            numerator += num.coerceIn(0L, denom)
        }
    }
    val overallProgress: Float? = when {
        downloadEntries.isEmpty() -> null
        !totalKnown || denominator <= 0L -> null
        else -> (numerator.toFloat() / denominator.toFloat()).coerceIn(0f, 1f)
    }

    Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(platform = result.platform, size = 32.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    IOSText(
                        text = result.title.ifBlank { "未命名内容" },
                        style = type.headline,
                        color = colors.label,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    val byline = buildList {
                        result.author?.takeIf { it.isNotBlank() }?.let { add(it) }
                        add(mediaSummary(result))
                    }.joinToString(" · ")
                    IOSText(
                        text = byline,
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (result.warnings.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    result.warnings.forEach { warning ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(colors.orange)
                            )
                            Spacer(Modifier.width(7.dp))
                            IOSText(
                                text = warning,
                                style = type.footnote,
                                color = colors.secondaryLabel,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IOSCheckCircle(
                checked = allSelected,
                partial = someSelected && !allSelected,
                onClick = { onSelectAll(!allSelected) }
            )
            IOSText(
                text = "全选",
                style = type.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = colors.label
            )
            Spacer(Modifier.weight(1f))
            IOSText(
                text = "已选 ${state.selected.size}/${result.items.size}",
                style = type.footnote,
                color = colors.secondaryLabel,
                maxLines = 1
            )
        }

        Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 4.dp)
        ) {
            itemsIndexed(result.items, key = { _, item -> item.id }) { index, item ->
                MediaCard(
                    item = item,
                    index = index,
                    selected = item.id in state.selected,
                    download = state.downloads[item.id],
                    onToggle = { onToggle(item.id) },
                    onRetry = { onRetryDownload(item.id) }
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))

        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (downloadEntries.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusText = when {
                        activeCount > 0 -> buildString {
                            append("正在下载 $activeCount 项")
                            if (successCount > 0) append(" · 已保存 $successCount")
                            if (failedCount > 0) append(" · 失败 $failedCount")
                        }

                        successCount > 0 && failedCount > 0 -> "已保存 $successCount 项 · 失败 $failedCount 项"
                        successCount > 0 -> "已保存 $successCount 项到系统相册"
                        failedCount > 0 -> "有 $failedCount 项下载失败"
                        else -> ""
                    }
                    IOSText(
                        text = statusText,
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (failedCount > 0) {
                        IOSInlineButton(text = "重试失败项", onClick = onRetryFailed)
                    }
                }
                if (activeCount > 0) {
                    Spacer(Modifier.height(4.dp))
                    IOSProgressBar(progress = overallProgress, height = 5.dp)
                }
                Spacer(Modifier.height(8.dp))
            }

            val buttonText = when {
                state.selected.isEmpty() -> "下载所选"
                activeCount > 0 -> "正在下载（$activeCount）"
                else -> "下载所选（${state.selected.size}）"
            }
            IOSPrimaryButton(
                text = buttonText,
                onClick = onDownload,
                enabled = state.selected.isNotEmpty() && activeCount == 0,
                loading = activeCount > 0,
                icon = Icons.Rounded.Download,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Media list item
// ---------------------------------------------------------------------------

@Composable
private fun MediaCard(
    item: MediaItem,
    index: Int,
    selected: Boolean,
    download: DownloadState?,
    onToggle: () -> Unit,
    onRetry: () -> Unit
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    val rowBackground by animateColorAsState(
        targetValue = if (selected) colors.blue.copy(alpha = 0.06f) else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "mediaRowBackground"
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBackground)
                .padding(end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IOSCheckCircle(checked = selected, onClick = onToggle)
            MediaThumbnail(item = item)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(colors.fill)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        IOSText(
                            text = item.type.label,
                            style = type.caption2.copy(fontWeight = FontWeight.Medium),
                            color = colors.secondaryLabel,
                            maxLines = 1
                        )
                    }
                    if (!item.qualityLabel.isNullOrBlank()) {
                        Spacer(Modifier.width(6.dp))
                        IOSText(
                            text = item.qualityLabel,
                            style = type.caption,
                            color = colors.blue,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(6.dp))
                    IOSText(
                        text = formatBytes(item.sizeBytes) ?: "大小未知",
                        style = type.footnote,
                        color = colors.secondaryLabel,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(3.dp))
                IOSText(
                    text = mediaTitle(item, index),
                    style = type.body,
                    color = colors.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                IOSText(
                    text = mediaDetails(item),
                    style = type.footnote,
                    color = colors.secondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (download != null) {
                    Spacer(Modifier.height(6.dp))
                    DownloadStatusView(
                        state = download,
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        IOSDivider(indent = 12.dp)
    }
}

@Composable
private fun MediaThumbnail(item: MediaItem) {
    val colors = LinkSaverDesign.colors
    val thumbnailUrl = item.thumbnailUrl
        ?: item.url.takeIf { item.type == MediaType.IMAGE }
    var bitmap by remember(thumbnailUrl) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(thumbnailUrl) {
        if (thumbnailUrl != null) {
            val loaded = ThumbnailLoader.load(thumbnailUrl, item.platform)
            if (loaded != null) {
                bitmap = loaded
            }
        }
    }

    Box(
        modifier = Modifier
            .size(66.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.fill),
        contentAlignment = Alignment.Center
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else if (item.type == MediaType.IMAGE) {
            IOSIcon(
                imageVector = Icons.Rounded.Photo,
                tint = colors.gray,
                modifier = Modifier.size(26.dp)
            )
        }
        if (item.type == MediaType.VIDEO) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = if (current != null) 0.48f else 0.26f)),
                contentAlignment = Alignment.Center
            ) {
                IOSIcon(
                    imageVector = Icons.Rounded.PlayArrow,
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun DownloadStatusView(
    state: DownloadState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LinkSaverDesign.colors
    val type = LinkSaverDesign.type
    when (state) {
        DownloadState.Queued -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IOSSpinner(modifier = Modifier.size(12.dp), color = colors.secondaryLabel, strokeWidth = 1.5.dp)
            Spacer(Modifier.width(6.dp))
            IOSText(text = "等待下载", style = type.footnote, color = colors.secondaryLabel)
        }

        is DownloadState.Downloading -> Column(modifier = modifier) {
            val total = state.total
            val percent = total?.takeIf { it > 0 }?.let {
                ((state.downloaded * 100) / it).coerceIn(0L, 100L)
            }
            val sizeText = buildString {
                append(formatBytes(state.downloaded) ?: "${state.downloaded} B")
                if (total != null && total > 0) {
                    append(" / ")
                    append(formatBytes(total) ?: "$total B")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IOSText(
                    text = if (percent != null) "正在下载 $percent%" else "正在下载…",
                    style = type.footnote,
                    color = colors.secondaryLabel,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IOSText(
                    text = sizeText,
                    style = type.caption,
                    color = colors.tertiaryLabel,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(4.dp))
            IOSProgressBar(
                progress = if (total != null && total > 0) {
                    (state.downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                },
                height = 4.dp
            )
        }

        is DownloadState.Success -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.Top
        ) {
            IOSIcon(
                imageVector = Icons.Rounded.Check,
                tint = colors.green,
                modifier = Modifier.padding(top = 2.dp).size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            IOSText(
                text = "已保存到 ${state.location}/${state.displayName}",
                style = type.footnote,
                color = colors.secondaryLabel,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        is DownloadState.Failed -> Column(modifier = modifier) {
            IOSText(
                text = "失败：${state.message}",
                style = type.footnote,
                color = colors.red,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            IOSInlineButton(text = "重试", onClick = onRetry)
        }
    }
}

// ---------------------------------------------------------------------------
// Formatting / platform helpers
// ---------------------------------------------------------------------------

private fun mediaSummary(result: ParsedMedia): String {
    val images = result.items.count { it.type == MediaType.IMAGE }
    val videos = result.items.count { it.type == MediaType.VIDEO }
    return buildList {
        if (images > 0) add("$images 张图片")
        if (videos > 0) add("$videos 个视频")
        if (isEmpty()) add("0 项内容")
    }.joinToString(" · ")
}

private fun mediaTitle(item: MediaItem, index: Int): String {
    return item.nameHint.ifBlank { "${item.platform.displayName}${item.type.label} ${index + 1}" }
        .replace(Regex("[\\r\\n]+"), " ")
        .trim()
}

private fun mediaDetails(item: MediaItem): String {
    return buildList {
        if (item.width != null && item.height != null && item.width > 0 && item.height > 0) {
            add("${item.width}×${item.height}")
        }
        val duration = item.durationMs
        if (duration != null && duration > 0) {
            add(formatDuration(duration))
        }
        val extension = item.extension
            ?.takeIf { it.isNotBlank() }
            ?.uppercase(Locale.US)
            ?: if (item.type == MediaType.IMAGE) "图片" else "视频"
        add(extension)
    }.joinToString(" · ")
}

private fun formatBytes(bytes: Long?): String? {
    if (bytes == null || bytes < 0) return null
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (minutes > 0) {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    } else {
        "${seconds}秒"
    }
}

private fun formatTimestamp(millis: Long): String {
    if (millis <= 0L) return "时间未知"
    val date = Date(millis)
    val now = Date()
    val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.US)
    val time = SimpleDateFormat("HH:mm", Locale.US).format(date)
    return if (dayFormat.format(now) == dayFormat.format(date)) {
        "今天 $time"
    } else {
        SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA).format(date)
    }
}

private fun openInGallery(context: Context, record: DownloadRecord) {
    val uriString = record.uri
    if (uriString.isNullOrBlank() || !uriString.startsWith("content://")) {
        Toast.makeText(
            context,
            "文件保存在 ${record.location}，请在系统相册中查看",
            Toast.LENGTH_LONG
        ).show()
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(
            Uri.parse(uriString),
            if (record.mediaType == MediaType.VIDEO) "video/*" else "image/*"
        )
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(
            context,
            "没有找到可查看该文件的相册应用，文件位置：${record.location}",
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun hideKeyboard(context: Context) {
    val activity = context.findActivity() ?: return
    val inputMethodManager = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        ?: return
    val focus = activity.currentFocus
    if (focus != null) {
        inputMethodManager.hideSoftInputFromWindow(focus.windowToken, 0)
        focus.clearFocus()
    } else {
        inputMethodManager.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
    }
}
