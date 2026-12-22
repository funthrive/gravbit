package cn.funthrive.gravbit.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import android.graphics.BitmapFactory
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.ImageBitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.IncomingShares
import cn.funthrive.gravbit.R
import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.chat.ChatEngine
import cn.funthrive.gravbit.chat.ChatError
import cn.funthrive.gravbit.chat.ErrorNotice
import cn.funthrive.gravbit.chat.ChatMessage
import cn.funthrive.gravbit.chat.AttImage
import cn.funthrive.gravbit.chat.Citation
import cn.funthrive.gravbit.chat.ImagePrep
import cn.funthrive.gravbit.chat.PhotoPixels
import cn.funthrive.gravbit.chat.Fragment
import cn.funthrive.gravbit.chat.Role
import cn.funthrive.gravbit.chat.MsgStatus
import cn.funthrive.gravbit.chat.SearchResult
import cn.funthrive.gravbit.chat.ShareImportErrorKind
import cn.funthrive.gravbit.chat.ShareImportException
import cn.funthrive.gravbit.chat.SplitSource
import cn.funthrive.gravbit.data.FirstRun
import cn.funthrive.gravbit.data.SessionStore
import cn.funthrive.gravbit.data.SettingsStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs

private data class ShareImportWait(
    val kind: ShareImportErrorKind,
    val seconds: Long,
    val startedAtMs: Long = android.os.SystemClock.elapsedRealtime(),
) {
    fun remainingSeconds(): Long {
        val elapsedSeconds = (android.os.SystemClock.elapsedRealtime() - startedAtMs) / 1_000L
        return (seconds - elapsedSeconds).coerceAtLeast(0L)
    }
}

private fun ShareImportErrorKind.importMessage(): String = when (this) {
    ShareImportErrorKind.INVALID_LINK -> "请输入完整的 DeepSeek 公开分享链接"
    ShareImportErrorKind.AUTH_REQUIRED -> "登录已失效，请重新登录后再导入"
    ShareImportErrorKind.NOT_FOUND -> "分享不存在"
    ShareImportErrorKind.UNAVAILABLE -> "分享已删除或停用"
    ShareImportErrorKind.TIMEOUT -> "读取超时，请稍后重试"
    ShareImportErrorKind.RETRY -> "暂时无法完成导入，请稍后重试"
    ShareImportErrorKind.TOO_LARGE -> "分享内容过大"
    ShareImportErrorKind.INVALID_DATA -> "分享内容格式异常"
    ShareImportErrorKind.UPSTREAM -> "暂时无法读取 DeepSeek 分享，请稍后重试"
    ShareImportErrorKind.UPSTREAM_BUSY -> "DeepSeek 分享暂时繁忙"
    ShareImportErrorKind.RATE_LIMITED -> "导入请求过于频繁"
    ShareImportErrorKind.IMPORT_DELETED -> "该导入会话已删除"
    ShareImportErrorKind.IMPORT_RESET -> "账户云历史已清空，请重新导入"
    ShareImportErrorKind.CLOUD_LOAD -> "分享已保存到云端，此设备暂未加载，请重试"
    ShareImportErrorKind.STORAGE -> "保存失败，请检查存储空间"
    ShareImportErrorKind.BUSY -> "正在对话或账号已切换，请重试"
    ShareImportErrorKind.NETWORK -> "读取失败，请检查网络或稍后重试"
}

private data class DrawerMotion(
    val target: Float,
    val animate: Boolean = false,
    val velocity: Float = 0f,
    val from: Float? = null,
)

/** 聊天主界面：卡片式会话抽屉 + 消息流 + 输入区 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ChatScreen(shareMessageSelection: MutableState<ShareMessageSelection?>) {
    val strings = interfaceStrings()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val config = LocalConfiguration.current
    // The window may be smaller than the device in split screen or freeform mode.
    val useTabletLayout = config.screenWidthDp >= 600 && config.screenHeightDp >= 480
    val currentTabletLayout by rememberUpdatedState(useTabletLayout)
    val leftSystemGestureInset = WindowInsets.systemGestures.getLeft(density, layoutDirection)
    val rightSystemGestureInset = WindowInsets.systemGestures.getRight(density, layoutDirection)
    var tabletSidebarVisible by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val dockedSidebarVisible = useTabletLayout && (tabletSidebarVisible ?: (config.screenWidthDp >= 720))
    val tabletSidebarWidth = (config.screenWidthDp * 0.27f).coerceIn(220f, 286f).dp
    val dockedSidebarWidth = if (dockedSidebarVisible) tabletSidebarWidth else 0.dp
    val showTabletTitle = useTabletLayout && config.screenWidthDp.dp - dockedSidebarWidth >= 620.dp
    val sessionsScroll = rememberLazyListState()
    val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
    // Round 4：官方留 ~15-20% 底层露边→86% 收窄到 80%
    val drawerWidthPx = screenWidthPx * 0.80f
    // 抽屉进度 0=主页 1=列表全开；主页常驻不消失，卡片浮层推开，右侧始终留一条边
    val progress = remember { Animatable(0f).apply { updateBounds(0f, 1f) } }
    // 卡片水平行程=抽屉宽+右侧 12px 露边；手指位移按这个行程换算才是 1:1
    val dragRange = drawerWidthPx + 12f
    // 拖动、松手和按钮共用同一个动画驱动，后来的动作接管进度。
    val drawerMotion = remember { kotlinx.coroutines.flow.MutableStateFlow(DrawerMotion(0f)) }
    LaunchedEffect(drawerMotion) {
        drawerMotion.collectLatest { motion ->
            if (motion.animate) {
                motion.from?.let { progress.snapTo(it) }
                progress.animateTo(
                    motion.target,
                    spring(stiffness = 400f, dampingRatio = 0.92f),
                    initialVelocity = motion.velocity,
                )
            } else {
                progress.snapTo(motion.target)
            }
        }
    }
    LaunchedEffect(useTabletLayout) {
        if (useTabletLayout) drawerMotion.value = DrawerMotion(0f)
    }
    val incomingShare = IncomingShares.next
    LaunchedEffect(incomingShare) {
        if (incomingShare != null) {
            drawerMotion.value = DrawerMotion(0f)
        }
    }
    // 进入会话列表时收起键盘（图2：列表与键盘同屏）
    val keyboardC = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val drawerVisible by remember { androidx.compose.runtime.derivedStateOf { progress.value > 0.02f } }
    val scrimVisible by remember { androidx.compose.runtime.derivedStateOf { progress.value > 0.001f } }
    val backEnabled by remember { androidx.compose.runtime.derivedStateOf { progress.value > 0.01f } }
    LaunchedEffect(drawerVisible) {
        if (drawerVisible) {
            BlockSelectState.close()
            keyboardC?.hide()
        }
    }

    fun settleTo(target: Float, velocityNorm: Float = 0f, from: Float? = null) {
        if (!currentTabletLayout) {
            drawerMotion.value = DrawerMotion(target, animate = true, velocity = velocityNorm, from = from)
        }
    }

    BackLayer("drawer", 10) {
        if (!useTabletLayout && backEnabled) { settleTo(0f); true } else false
    }

    // Round 3 抽屉：会话长按=底部圆角弹层（置顶/重命名/删除/多选），弹层状态提到 ChatScreen 级免被卡片裁切
    var longPressId by remember { mutableStateOf<String?>(null) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    val shareImportByok = cn.funthrive.gravbit.data.ByokStore.isByok
    val shareImportAccount = Session.me?.id?.takeUnless { shareImportByok }
    var shareImportOpen by remember(shareImportByok, shareImportAccount) { mutableStateOf(false) }
    var shareGuideVisible by remember { mutableStateOf(false) }
    var shareLink by remember(shareImportByok, shareImportAccount) { mutableStateOf("") }
    var shareImportBusy by remember { mutableStateOf(false) }
    var shareImportError by remember(shareImportByok, shareImportAccount) { mutableStateOf<ShareImportErrorKind?>(null) }
    var shareImportWait by remember(shareImportByok, shareImportAccount) { mutableStateOf<ShareImportWait?>(null) }
    var shareImportSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(shareImportOpen, shareImportWait) {
        val wait = shareImportWait
        if (shareImportOpen && wait != null) {
            var seconds = wait.remainingSeconds()
            while (seconds > 0L) {
                shareImportSeconds = seconds
                kotlinx.coroutines.delay(1_000L)
                seconds = wait.remainingSeconds()
            }
            shareImportSeconds = 0L
        }
    }
    BackLayer("longPressSheet", 40) {
        if (longPressId != null) { longPressId = null; true } else false
    }
    BackLayer("rename", 40) {
        if (renameId != null) { renameId = null; true } else false
    }
    BackLayer("msgMenu", 50) {
        if (MsgMenuRequest.target != null) { MsgMenuRequest.clear(); true } else false
    }
    // Round 4 多选态（官方 2a351410=全选圆+行首勾选圆+底部动作条）
    var selMode by remember { mutableStateOf(false) }
    var messageViewport by remember { mutableStateOf(Rect.Zero) }
    var chatCoordinates by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val selectedIds = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val ctxS = LocalContext.current
    val shareTheme = currentShareTheme()
    fun bulkShare() {
        val ids = selectedIds.toList()
        val sessions = AppChat.sessions.filter { it.id in ids }
        if (sessions.isEmpty()) return
        ShareRequest.openFull(ShareContent.Sessions(shareSessions(sessions)), shareTheme)
        selMode = false
        selectedIds.clear()
        settleTo(0f)
    }
    fun bulkPin() {
        val ids = selectedIds.toList()
        ids.forEach { AppChat.setPinned(it, true) }
        GravitToast.show(strings.text(R.string.chat_pinned))
        selMode = false; selectedIds.clear()
        // R22：批量编辑完成→变更会话 push-chunk（platform）
        if (!cn.funthrive.gravbit.data.ByokStore.isByok && ids.isNotEmpty()) {
            scope.launch { cn.funthrive.gravbit.net.Sync.pushSessions(AppChat.storeForSync(), ids) }
        }
    }
    fun bulkDelete() {
        val n = selectedIds.size
        selectedIds.toList().forEach { AppChat.delete(it) }
        GravitToast.show(strings.text(R.string.chat_deleted_count, n))
        selMode = false; selectedIds.clear()
    }

    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { chatCoordinates = it }
            .then(
                if (useTabletLayout) Modifier else Modifier.drawerSwipe(
                    leftSystemInset = leftSystemGestureInset,
                    rightSystemInset = rightSystemGestureInset,
                    dragRange = dragRange,
                    canSwipe = { BlockSelectState.msgId == null && shareMessageSelection.value == null },
                    progress = { progress.value },
                    onDrag = { drawerMotion.value = DrawerMotion(it) },
                    onSettle = ::settleTo,
                ),
            )
            .pointerInput(Unit) {
                // 观察整页点击，包括已由标题、链接或输入框消费的点击。
                // 选区工具的按下、长按、双击重新选段及拖动由子控件先处理。
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (BlockSelectState.msgId == null) return@awaitEachGesture
                    val revision = BlockSelectState.gestureRevision
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.singleOrNull { it.id == down.id } ?: break
                        if (event.changes.size != 1 ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                            change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                        ) break
                        if (change.pressed) continue
                        if (BlockSelectState.gestureRevision == revision && !BlockSelectState.isControlTap(down)) {
                            val coordinates = chatCoordinates?.takeIf { it.isAttached } ?: break
                            if (BlockSelectState.containsSelectedText(coordinates.localToRoot(change.position), messageViewport)) {
                                BlockSelectState.menuHidden = false
                            } else {
                                BlockSelectState.close()
                            }
                        }
                        break
                    }
                }
            },
    ) {
        val paneInsets = if (useTabletLayout) {
            Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        } else {
            Modifier
        }
        Box(Modifier.fillMaxSize().then(paneInsets)) {
            // 主页常驻；推进中 iOS 式推后缩放+圆角（官方=底层右侧露边带圆角，对照 05fa4a06）
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = dockedSidebarWidth)
                    .graphicsLayer {
                        if (!useTabletLayout) {
                            shape = SafeRoundedShape((22 * progress.value).coerceAtLeast(0f).dp)
                            clip = true
                            scaleX = 1f - 0.04f * progress.value
                            scaleY = scaleX
                        }
                    },
            ) {
                HomeContent(
                    onMenu = {
                        if (useTabletLayout) {
                            BlockSelectState.close()
                            tabletSidebarVisible = !dockedSidebarVisible
                        } else {
                            settleTo(1f)
                        }
                    },
                    drawerVisible = !useTabletLayout && drawerVisible,
                    useTabletLayout = useTabletLayout,
                    dockedSidebarVisible = dockedSidebarVisible,
                    showTabletTitle = showTabletTitle,
                    shareMessageSelection = shareMessageSelection,
                    onMessageViewportPositioned = { messageViewport = it },
                )
            }

            // Tap the scrim to close. The root modifier handles swipes on both surfaces.
            if (!useTabletLayout && scrimVisible) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind { drawRect(Color.Black.copy(alpha = 0.36f * progress.value)) }
                        .pointerInput(Unit) { detectTapGestures { settleTo(0f) } }
                )
            }

            if (dockedSidebarVisible || (!useTabletLayout && scrimVisible)) {
                ChatDrawerPanel(
                    width = if (dockedSidebarVisible) tabletSidebarWidth else with(density) { drawerWidthPx.toDp() },
                    modifier = if (dockedSidebarVisible) {
                        Modifier.align(Alignment.CenterStart)
                    } else {
                        Modifier.graphicsLayer { translationX = (progress.value - 1f) * dragRange }
                    },
                    docked = dockedSidebarVisible,
                ) {
                    SessionsDrawer(
                        docked = dockedSidebarVisible,
                        listScroll = sessionsScroll,
                        onOpen = {
                            BlockSelectState.close()
                            AppChat.open(it)
                            settleTo(0f)
                        },
                        onNew = {
                            BlockSelectState.close()
                            AppChat.enterNewChat()
                            settleTo(0f)
                        },
                        onAccount = {
                            drawerMotion.value = DrawerMotion(0f)
                            Session.navigateInstant(if (cn.funthrive.gravbit.data.ByokStore.isByok) Screen.Settings else Screen.Account)
                        },
                        onLongPress = { longPressId = it },
                        selMode = selMode,
                        selected = selectedIds.toList(),
                        onToggle = { id -> if (selectedIds.contains(id)) selectedIds.remove(id) else selectedIds.add(id) },
                        onSetSelected = { id, want ->
                            if (want) {
                                if (!selectedIds.contains(id)) selectedIds.add(id)
                            } else {
                                selectedIds.remove(id)
                            }
                        },
                        onSelectAll = {
                            if (selectedIds.size == AppChat.sessions.size) selectedIds.clear()
                            else { selectedIds.clear(); selectedIds.addAll(AppChat.sessions.map { it.id }) }
                        },
                        onExitSelect = { selMode = false; selectedIds.clear() },
                        onEnterSelect = {
                            selMode = true
                            selectedIds.clear()
                        },
                        onBulkPin = { bulkPin() },
                        onBulkDelete = { bulkDelete() },
                        onBulkShare = { bulkShare() },
                        onShareImport = {
                            shareImportSeconds = shareImportWait?.remainingSeconds() ?: 0L
                            if (shareImportWait == null) shareLink = ""
                            shareImportError = null
                            shareGuideVisible = !FirstRun.shareImportTutorialDone(ctxS)
                            shareImportOpen = true
                        },
                    )
                }
            }
        }

        if (shareImportOpen) {
            val dismiss = { if (!shareImportBusy) shareImportOpen = false }
            val wait = shareImportWait
            val shareImportHint = if (wait == null) {
                shareImportError?.importMessage()
            } else if (shareImportSeconds > 0L) {
                "${wait.kind.importMessage()}，${shareImportSeconds} 秒后可重试"
            } else {
                "${wait.kind.importMessage()}，可以手动重试"
            }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = dismiss,
                title = { Text(strings.text(R.string.chat_share_import)) },
                text = {
                    if (shareGuideVisible) {
                        Text(strings.text(R.string.chat_share_import_steps))
                    } else {
                        OutlinedTextField(
                            value = shareLink,
                            onValueChange = { shareLink = it; shareImportError = null },
                            enabled = !shareImportBusy,
                            singleLine = true,
                            placeholder = { Text("https://chat.deepseek.com/share/…") },
                            isError = shareImportHint != null,
                            supportingText = shareImportHint?.let { { Text(it) } },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (shareImportBusy) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(strings.text(R.string.chat_share_in_progress), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !shareImportBusy && (shareGuideVisible || (shareLink.isNotBlank() && shareImportSeconds == 0L)),
                        onClick = {
                            if (shareGuideVisible) {
                                FirstRun.markShareImportTutorialDone(ctxS)
                                shareGuideVisible = false
                            } else if (!shareImportBusy && (shareImportWait?.remainingSeconds() ?: 0L) == 0L) {
                                shareImportBusy = true
                                shareImportError = null
                                shareImportWait = null
                                scope.launch {
                                    try {
                                        val result = AppChat.importDeepSeekShare(shareLink)
                                        shareImportOpen = false
                                        shareLink = ""
                                        selMode = false
                                        selectedIds.clear()
                                        GravitToast.show(if (result.changed) strings.text(R.string.chat_share_imported) else strings.text(R.string.chat_share_import_open_existing))
                                        settleTo(0f)
                                    } catch (e: ShareImportException) {
                                        shareImportError = e.kind
                                        e.retryAfterSeconds?.let { seconds ->
                                            shareImportSeconds = seconds
                                            shareImportWait = ShareImportWait(e.kind, seconds)
                                        }
                                    } finally {
                                        shareImportBusy = false
                                    }
                                }
                            }
                        },
                    ) { Text(if (shareGuideVisible) strings.text(R.string.chat_got_it) else strings.text(R.string.chat_import)) }
                },
                dismissButton = if (shareGuideVisible) null else {
                    { TextButton(enabled = !shareImportBusy, onClick = dismiss) { Text(strings.text(R.string.ui_cancel)) } }
                },
            )
        }

        // 长按会话：底部圆角弹层（置顶/删除，官方形态=对照规范二.3）
        if (longPressId != null) {
            val target = AppChat.sessions.firstOrNull { it.id == longPressId }
            if (target == null) {
                longPressId = null
            } else {
                val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
                androidx.compose.material3.ModalBottomSheet(
                    onDismissRequest = { longPressId = null },
                    sheetState = sheetState,
                    containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
                ) {
                    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                        Text(target.title ?: strings.text(R.string.chat_new_conversation), style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.padding(start = 16.dp, bottom = 10.dp))
                        SheetActionRow(
                            label = if (target.pinned) strings.text(R.string.chat_unpin) else strings.text(R.string.chat_pin),
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcPin(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            AppChat.setPinned(target.id, !target.pinned)
                            longPressId = null
                        }
                        SheetActionRow(
                            label = strings.text(R.string.chat_rename),
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            renameId = target.id
                            renameDraft = target.title ?: ""
                            longPressId = null
                        }
                        SheetActionRow(
                            label = strings.text(R.string.chat_multiple),
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            selMode = true
                            selectedIds.clear()
                            selectedIds.add(target.id)
                            longPressId = null
                        }  // Round 5：多选态=选择对话标题+日期分组头+平铺动作条
                        SheetActionRow(
                            label = strings.text(R.string.ui_delete),
                            danger = true,
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcTrash(Modifier.size(22.dp), color = MaterialTheme.colorScheme.error) },
                        ) {
                            AppChat.delete(target.id)
                            longPressId = null
                        }
                    }
                }
            }
        }

        // 长按会话重命名：对话框（标题同步到服务端）
        if (renameId != null) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { renameId = null },
                title = { Text(strings.text(R.string.chat_rename_conversation)) },
                text = {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it.take(80) },
                        singleLine = true,
                        placeholder = { Text(strings.text(R.string.chat_conversation_title)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val id = renameId
                        renameId = null
                        if (id != null) AppChat.rename(id, renameDraft)
                    }) { Text(strings.text(R.string.chat_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { renameId = null }) { Text(strings.text(R.string.ui_cancel)) }
                },
            )
        }

        ShareExcerptHost()
        LaunchedEffect(longPressId, renameId, SourcePanelState.data, MsgMenuRequest.target, ShareRequest.excerpt) {
            if (longPressId != null || renameId != null || SourcePanelState.data != null ||
                MsgMenuRequest.target != null || ShareRequest.excerpt != null
            ) BlockSelectState.close()
        }

        // R32（#041-⑤）：引用来源面板
        val src = SourcePanelState.data
        BackLayer("sourcePanel", 40) {
            if (SourcePanelState.data != null) { SourcePanelState.clear(); true } else false
        }
        if (src != null) {
            val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
            androidx.compose.material3.ModalBottomSheet(
                onDismissRequest = { SourcePanelState.clear() },
                sheetState = sheetState,
                containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
            ) {
                Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 28.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CitationNumberBadge(src.number.toString(), MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(10.dp))
                        Text(src.title, style = MaterialTheme.typography.titleMedium)
                    }
                    if (!src.site.isNullOrBlank()) {
                        Text(src.site, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                    Text(src.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                    if (!src.snippet.isNullOrBlank()) {
                        Text(src.snippet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                ctxS.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(src.url)))
                            }
                            SourcePanelState.clear()
                        },
                        modifier = Modifier.padding(top = 12.dp),
                    ) { Text(strings.text(R.string.chat_open_source)) }
                }
            }
        }

        // R31：自绘选段浮层（手柄+复制/全选/分享）
        SelectionOverlayHost(messageViewport)

        // R9-1 返修：菜单改消息锚定浮动圆角卡（DropdownMenu，见 MessageRow.MessageMenu）
        // R9-4(e_020/023) 官方编辑形态：底部锚定编辑卡（预填原文）+ 上下文变暗
        if (MsgMenuRequest.editing && MsgMenuRequest.target != null) {
            val editTarget = MsgMenuRequest.target!!
            var editValue by remember(editTarget.id) { mutableStateOf(Archive.questionText(editTarget)) }
            // 项6 官方 e_026：＋ 入口=编辑时可补附图（相册；主 composer 另有拍照/文件）
            val editImgs = remember(editTarget.id) { androidx.compose.runtime.mutableStateListOf<AttImage>() }
            val editPicker = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null && editImgs.size < 50) {
                    val att = AttImage(
                        id = java.util.UUID.randomUUID().toString().replace("-", ""),
                        name = uri.lastPathSegment?.substringAfterLast('/') ?: "image",
                        sizeBytes = 0,
                        mime = "image/jpeg",
                        localUri = uri.toString(),
                    )
                    editImgs.add(att)
                    AppChat.ioScope.launch {
                        try {
                            // R20：长图切片（1..N 片逐片上传；附件卡仍 1 张原图）
                            val batch = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ImagePrep.prepareBatch(ctxS, uri, editImgs.size) }
                            att.slices = batch.size
                            att.sizeBytes = batch.sumOf { it.bytes.size }
                            att.mime = batch.first().mime
                            val ids = ArrayList<String>()
                            var err: String? = null
                            when (val r = cn.funthrive.gravbit.chat.ImageUploader.uploadBatch(batch, att.name)) {
                                is Api.Result.Ok -> ids.addAll(r.data)
                                is Api.Result.Err -> err = r.message.ifBlank { r.code }
                            }
                            if (err == null) {
                                att.fileIds = ids
                                att.fileId = ids.firstOrNull()
                                att.state = "ready"
                                att.rev.intValue += 1
                                if (batch.size > 20) GravitToast.show("长图已切为 " + batch.size + " 片，消耗较多额度", 2200)
                            } else {
                                att.state = "failed"; att.error = err ?: strings.text(R.string.chat_attachment_upload_failed)
                                att.rev.intValue += 1
                            }
                        } catch (e: Exception) {
                            att.state = "failed"
                            att.error = e.message ?: strings.text(R.string.chat_attachment_upload_failed)
                            att.rev.intValue += 1
                        }
                    }
                }
            }
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            androidx.compose.runtime.LaunchedEffect(editTarget.id) {
                runCatching { focus.requestFocus() }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFFF7F8FA).copy(alpha = 0.94f))
                    .clickable { MsgMenuRequest.clear() },
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = SafeRoundedShape(18.dp),
                    color = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
                    tonalElevation = 0.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier.padding(horizontal = 10.dp).padding(bottom = 6.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                strings.text(R.string.chat_edit_input),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                modifier = Modifier.weight(1f),
                            )
                            // 官方 e_026：× 在浅灰圆底内
                            Box(
                                Modifier.size(30.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                IconButton(onClick = { MsgMenuRequest.clear() }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Filled.Close, contentDescription = strings.text(R.string.chat_close), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        if (editImgs.isNotEmpty()) {
                            androidx.compose.foundation.layout.FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (att in editImgs.toList()) {
                                    @Suppress("UNUSED_VARIABLE") val revTick = att.rev.intValue
                                    Surface(
                                        shape = SafeRoundedShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.clickable { editImgs.remove(att) },
                                    ) {
                                        Text(
                                            when (att.state) {
                                                "ready" -> "✓ " + att.name.take(12)
                                                "failed" -> "✗ " + (att.error.ifBlank { strings.text(R.string.chat_attachment_failure) }).take(12)
                                                else -> "↑ " + att.name.take(12)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                        androidx.compose.material3.TextField(
                            value = editValue,
                            onValueChange = { editValue = it },
                            minLines = 2,
                            maxLines = 6,
                            shape = SafeRoundedShape(14.dp),
                            colors = androidx.compose.material3.TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus)
                                .onFocusChanged { if (it.isFocused) BlockSelectState.close() },
                        )
                        // e_023 同构：胶囊行 + 右圆发送（× 在上方标题行）
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CapsuleToggle(strings.text(R.string.chat_reasoning), SettingsStore.thinking, {
                                Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Thinking, contentDescription = null, modifier = Modifier.size(16.dp))
                            }) {
                                SettingsStore.updateThinking(!SettingsStore.thinking)
                            }
                            CapsuleToggle(strings.text(R.string.chat_web_search), SettingsStore.search, {
                                Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Globe, contentDescription = null, modifier = Modifier.size(16.dp))
                            }) {
                                SettingsStore.updateSearch(!SettingsStore.search)
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { BlockSelectState.close(); editPicker.launch("image/*") }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.Add, contentDescription = strings.text(R.string.chat_add_images), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp),
                            ) {
                                IconButton(onClick = {
                                    val t = editValue.trim()
                                    val ready = editImgs.filter { it.state == "ready" }
                                    MsgMenuRequest.clear()
                                    if (t.isNotEmpty() || ready.isNotEmpty()) {
                                        MsgVariantState.indexById.remove(editTarget.id)
                                        AppChat.editResend(editTarget.id, t, ready)
                                    }
                                }) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = strings.text(R.string.chat_send),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

    // Round 4 深色胶囊 Toast 已上移 AppRoot（全局唯一 host）

    }
}

internal data class ShareMessageSelection(val sessionId: String, val groupIds: Set<Long>)

/** 主页内容：顶栏（汉堡+品牌+模型）+ 消息流/欢迎页 + 输入区 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(
    onMenu: () -> Unit,
    drawerVisible: Boolean,
    useTabletLayout: Boolean,
    dockedSidebarVisible: Boolean,
    showTabletTitle: Boolean,
    shareMessageSelection: MutableState<ShareMessageSelection?>,
    onMessageViewportPositioned: (Rect) -> Unit,
) {
    val strings = interfaceStrings()
    val session = AppChat.activeSession()
    val streamingMessageId = session?.takeIf { AppChat.streamingId == it.id }?.messages?.lastOrNull()
        ?.takeIf { it.role == Role.ASSISTANT && it.status == MsgStatus.WIP }?.id
    val shareGroups = remember(session, session?.revision, streamingMessageId) {
        shareMessageGroups(session?.messages?.toList().orEmpty(), streamingMessageId)
    }
    val messageGroupIds = remember(shareGroups) {
        shareGroups.flatMap { (id, messages) -> messages.map { it.id to id } }.toMap()
    }
    val shareTheme = currentShareTheme()
    var shareSelection by shareMessageSelection
    val activeShareGroups = shareSelection?.takeIf { it.sessionId == session?.id }?.groupIds?.intersect(shareGroups.keys)
    val focus = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    BackLayer("shareMessageSelection", 45) {
        if (Session.screen == Screen.Home && activeShareGroups != null) {
            shareSelection = null
            true
        } else false
    }
    LaunchedEffect(session?.id, drawerVisible) {
        if (drawerVisible || shareSelection?.sessionId != session?.id) shareSelection = null
    }
    fun enterShareMode(groupId: Long) {
        if (session == null) return
        BlockSelectState.close()
        focus.clearFocus()
        keyboard?.hide()
        shareSelection = ShareMessageSelection(session.id, setOf(groupId))
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    LaunchedEffect(imeBottom) {
        if (imeBottom > 0) BlockSelectState.close()
    }
    // R23：presence chatting 随流式开始/结束切换（服务端 SSE 判定优先，本端仅即时态）
    LaunchedEffect(AppChat.streamingId) {
        cn.funthrive.gravbit.net.Presence.setChatting(AppChat.streamingId != null)
    }
    // R16-5：自动朗读——回复完成（FINISHED）时朗读整条回答
    val autoReadCtx = LocalContext.current
    var prevStream by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(AppChat.streamingId) {
        val cur = AppChat.streamingId
        if (prevStream != null && cur == null && VoiceCalls.allowOrdinaryRead(prevStream) && cn.funthrive.gravbit.data.AutoRead.enabled) {
            val last = AppChat.activeSession()?.messages?.lastOrNull()
            if (last != null && last.role == Role.ASSISTANT && last.status == MsgStatus.FINISHED) {
                TtsHelper.speak(autoReadCtx, ChatSanitize.sanitize(Archive.replyText(last)))
            }
        }
        // R25（令 #026-B）：每条回复完成刷新今日/余额（platform；BYOK 零请求）
        if (prevStream != null && cur == null) BalanceCaps.refresh()
        prevStream = cur
    }
    // R25：进入会话页拉一次余额胶囊（失败静默用旧值）
    LaunchedEffect(Unit) { BalanceCaps.refresh() }
    Scaffold(
        topBar = {
            if (activeShareGroups != null) {
                val allSelected = shareGroups.isNotEmpty() && activeShareGroups.size == shareGroups.size
                TopAppBar(
                    title = { Text(strings.text(R.string.chat_share_choose_turns), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = { shareSelection = null }) {
                            Icon(Icons.Filled.Close, contentDescription = strings.text(R.string.chat_share_cancel_selection))
                        }
                    },
                    actions = {
                        TextButton(
                            enabled = shareGroups.isNotEmpty(),
                            onClick = {
                                shareSelection = shareSelection?.copy(groupIds = if (allSelected) emptySet() else shareGroups.keys)
                            },
                        ) { Text(if (allSelected) strings.text(R.string.chat_deselect_all) else strings.text(R.string.chat_select_all)) }
                    },
                )
            } else {
                // 汉堡显式入口：家人用户不依赖边缘手势（系统返回手势占左缘）
                ChatTopBar(
                    onMenu = onMenu,
                    onNew = { AppChat.enterNewChat() },
                    menuLabel = if (dockedSidebarVisible) strings.text(R.string.chat_drawer_collapse) else strings.text(R.string.chat_drawer_expand),
                    showNewAction = !dockedSidebarVisible,
                    title = {
                        if (showTabletTitle) {
                            Text(
                                session?.title ?: strings.text(R.string.chat_new_conversation),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            StatusCapsules(onBalanceClick = { Session.navigate(if (cn.funthrive.gravbit.data.ByokStore.isByok) Screen.Settings else Screen.Account) }, showPeak = true)
                        }
                    },
                    actions = {
                        if (showTabletTitle) {
                            StatusCapsules(onBalanceClick = { Session.navigate(if (cn.funthrive.gravbit.data.ByokStore.isByok) Screen.Settings else Screen.Account) }, showPeak = true)
                        }
                        if (!localHistoryOnly) AutoReadButton()
                    },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .then(
                    if (useTabletLayout) {
                        Modifier.wrapContentWidth().widthIn(max = 800.dp).fillMaxWidth().padding(horizontal = 8.dp)
                    } else {
                        Modifier
                    },
                ),
        ) {
            val error = AppChat.lastError
            // gate error.notice 或拥挤/繁忙类走输入框上方提示条，顶部横幅只留余额/授权等常规错误
            if (error != null && !showsBusyNotice(error)) {
                ErrorBanner(
                    code = error.code,
                    message = error.message,
                    onDismiss = { AppChat.lastError = null },
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (session == null || session.messages.isEmpty()) {
                    // R16-4：新建会话空态=品牌+欢迎语（非空列表）
                    WelcomeView()
                } else {
                    // Message IDs are session-local. A new chat must not reuse another chat’s row state.
                    key(session.id) {
                        MessageList(
                            session = session,
                            modifier = Modifier.fillMaxSize().onGloballyPositioned {
                                onMessageViewportPositioned(it.boundsInRoot())
                            },
                            messageGroupIds = messageGroupIds,
                            selectedGroups = activeShareGroups,
                            onEnterShareMode = ::enterShareMode,
                            onToggleShareGroup = { id ->
                                shareSelection = shareSelection?.let { selection ->
                                    val ids = selection.groupIds.intersect(shareGroups.keys)
                                    selection.copy(groupIds = if (id in ids) ids - id else ids + id)
                                }
                            },
                        )
                    }
                }
            }
            if (activeShareGroups != null) {
                ShareMessageSelectionBar(activeShareGroups.size) {
                    val content = shareSelectedMessageGroups(session?.title, shareGroups, activeShareGroups)
                    if (content != null && Session.screen == Screen.Home) {
                        ShareRequest.openFull(content, shareTheme)
                    }
                }
            } else {
                if (cn.funthrive.gravbit.data.ByokStore.isByok && AppChat.streamingId != null) {
                    Text(
                        strings.text(R.string.chat_byok_stay_foreground),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                    )
                }
                val owner = AppChat.accountScope
                key(owner, session?.id) {
                    Composer(owner, session?.id)
                }
            }
        }
    }
}

@Composable
private fun ShareMessageSelectionBar(selectedCount: Int, onPreview: () -> Unit) {
    val strings = interfaceStrings()
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(strings.text(R.string.chat_selected_count, selectedCount), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onPreview, enabled = selectedCount > 0) {
                cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.text(R.string.chat_share_preview))
            }
        }
    }
}

/* ── 错误横幅（402 引导充值等） ── */

@Composable
private fun ErrorBanner(code: String, message: String, onDismiss: () -> Unit) {
    val strings = interfaceStrings()
    val english = interfaceIsEnglish()
    val byokIssue = if (code.startsWith("BYOK_")) {
        cn.funthrive.gravbit.data.ByokIssue.entries.firstOrNull { "BYOK_" + it.name == code }
    } else null
    Surface(
        color = if (code == "INSUFFICIENT_BALANCE") {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
        shape = SafeRoundedShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                byokIssue?.guidance(english) ?: if (cn.funthrive.gravbit.data.ByokStore.isByok &&
                    code in setOf("PROVIDER_FAILURE", "STREAM_ERROR")) {
                    cn.funthrive.gravbit.data.byokProviderFailure(500).localized(english)
                } else when (code) {
                    "INSUFFICIENT_BALANCE" -> strings.text(R.string.chat_balance_low)
                    "RATE_LIMITED" -> message.ifBlank { strings.text(R.string.chat_retry_rate) }
                    else -> message.ifBlank { strings.text(R.string.chat_generic_error) }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (code == "INSUFFICIENT_BALANCE") {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
                modifier = Modifier.weight(1f),
            )
            if (byokIssue == cn.funthrive.gravbit.data.ByokIssue.AUTH) {
                TextButton(onClick = { onDismiss(); Session.navigate(Screen.Settings) }) {
                    Text(if (english) "Settings" else "设置")
                }
            } else if (code == "INSUFFICIENT_BALANCE") {
                TextButton(onClick = {
                    onDismiss()
                    Session.navigate(Screen.Account)
                }) { Text(strings.text(R.string.chat_top_up)) }
            } else {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = strings.text(R.string.chat_close), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** 拥挤/繁忙类异常：429、503、上游过载、容量用尽 */
private fun isCrowdedError(code: String, message: String): Boolean {
    when (code.uppercase()) {
        "RATE_LIMITED", "SERVER_BUSY", "UPSTREAM_BUSY", "OVERLOADED",
        "SERVICE_UNAVAILABLE", "CAPACITY_EXCEEDED" -> return true
    }
    val m = message.lowercase()
    return m.contains("繁忙") || m.contains("拥挤") || m.contains("过载") ||
        m.contains("已达上限") || m.contains("overloaded") || m.contains("server is busy") ||
        m.contains("capacity") || m.contains("rate limit") || m.contains("too many requests") ||
        m.contains("service unavailable") || m.contains("temporarily unavailable")
}

/** gate 下发 notice 时无条件走提示条；无 notice 时仅拥挤/繁忙类回退灰条 */
private fun showsBusyNotice(error: ChatError): Boolean =
    error.notice != null || isCrowdedError(error.code, error.message)

/**
 * R51（#089 最终口径）：输入框正上方整栏宽圆角横条，正常占位；不做负 offset/半藏。
 * ⓘ + 14sp 正文全文换行、不限行数、不省略；条高随内容增长。点条身开状态页，右侧 24dp「关闭」胶囊只关本条。
 */
@Composable
private fun BusyNotice(
    code: String,
    message: String,
    notice: ErrorNotice? = null,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val strings = interfaceStrings()
    val uri = LocalUriHandler.current
    val dark = cn.funthrive.gravbit.ui.theme.LocalGravbitDark.current
    val tone = notice?.color ?: "gray"
    val dismissible = notice?.closePill == true
    val (bg, fg) = cn.funthrive.gravbit.ui.theme.gravbitBusyPalette(tone)
    val text = when {
        message.isBlank() -> strings.text(R.string.chat_server_busy)
        code == "RATE_LIMITED" && !message.contains("频繁") -> "请求过于频繁，请稍后再试"
        else -> message
    }
    Surface(
        shape = SafeRoundedShape(18.dp),
        color = bg,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable { runCatching { uri.openUri("https://status.deepseek.com") } },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = fg.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                fontSize = 14.sp,
                lineHeight = 20.3.sp,
                color = fg,
                modifier = Modifier.weight(1f),
            )
            if (dismissible) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .height(24.dp)
                        .clip(CircleShape)
                        .background(if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.06f))
                        .clickable { onDismiss() }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        strings.text(R.string.chat_close),
                        fontSize = 12.sp,
                        lineHeight = 12.sp,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/* ── 欢迎页（无会话） ── */

@Composable
private fun AutoReadButton() {
    val strings = interfaceStrings()
    val enabled = cn.funthrive.gravbit.data.AutoRead.enabled
    // R16-5①：斜线动态消失/出现（滑出+淡出，非静态切换）
    val slash by animateFloatAsState(if (enabled) 0f else 1f, tween(220), label = "autoReadSlash")
    IconButton(onClick = {
        cn.funthrive.gravbit.data.AutoRead.enabled = !enabled
        GravitToast.show(if (!enabled) strings.text(R.string.chat_auto_read_on) else strings.text(R.string.chat_auto_read_off), 1500)
    }) {
        // R28（令 #031-B）：朗读进行中=绿色三竖条动画；结束后回静态喇叭（含斜线态）
        if (TtsState.speaking) {
            cn.funthrive.gravbit.ui.icons.IconLine.IcVoiceBars(Modifier.size(22.dp))
        } else {
            cn.funthrive.gravbit.ui.icons.IconLine.IcSpeakerMute(
                Modifier.size(22.dp),
                color = MaterialTheme.colorScheme.onSurface,
                slashProgress = slash,
            )
        }
    }
}

/* ── 会话抽屉 ── */

@Composable
private fun RefreshIndicator(progress: Float, refreshing: Boolean) {
    val strings = interfaceStrings()
    val ringColor = MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
        shadowElevation = 3.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.size(36.dp).semantics {
            if (refreshing) contentDescription = strings.text(R.string.chat_refreshing)
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (refreshing) {
                BusyMark(Modifier.size(18.dp))
            } else {
                Canvas(Modifier.fillMaxSize().padding(9.dp)) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 40f + 320f * progress,
                        useCenter = false,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun sessionUsedTokens(s: cn.funthrive.gravbit.chat.ChatSession): Long =
    s.messages.sumOf { if (it.role == cn.funthrive.gravbit.chat.Role.ASSISTANT) it.accumulatedTokenUsage else 0L }

private fun formatSessionTokens(n: Long): String = when {
    n <= 0L -> "—"
    n < 1_000L -> n.toString()
    n < 999_950L -> String.format(java.util.Locale.US, "%.1fK", n / 1000.0)
    else -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
}

/** 服务端同步的会话没有 usage 时，用文本长度给列表一个“~”估算，避免全部显示 —。 */
private fun sessionTokenLabel(s: cn.funthrive.gravbit.chat.ChatSession): String {
    val actual = sessionUsedTokens(s)
    if (actual > 0L) return formatSessionTokens(actual)
    var cjk = 0L
    var other = 0L
    for (m in s.messages) for (f in m.fragments) {
        val t = when (f) {
            is cn.funthrive.gravbit.chat.Fragment.Request -> f.content
            is cn.funthrive.gravbit.chat.Fragment.Response -> f.content
            is cn.funthrive.gravbit.chat.Fragment.Think -> f.content
            else -> ""
        }
        for (ch in t) {
            if (ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF) cjk++ else other++
        }
    }
    if (cjk == 0L && other == 0L) return "—"
    val estimate = (cjk + other / 4.0).toLong().coerceAtLeast(1L)
    return "~" + formatSessionTokens(estimate)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SessionsDrawer(
    docked: Boolean,
    listScroll: LazyListState,
    onOpen: (String) -> Unit, onNew: () -> Unit, onAccount: () -> Unit, onLongPress: (String) -> Unit,
    onEnterSelect: () -> Unit,
    selMode: Boolean, selected: List<String>, onToggle: (String) -> Unit,
    onSetSelected: (String, Boolean) -> Unit, onSelectAll: () -> Unit,
    onExitSelect: () -> Unit, onBulkPin: () -> Unit, onBulkDelete: () -> Unit, onBulkShare: () -> Unit,
    onShareImport: () -> Unit,
) {
    val strings = interfaceStrings()
    // Round 3 抽屉定案：搜索改整页入口（官方=非侧栏内嵌）；列表=置顶优先+更新时间（AppChat.sortSessions）
    // #240：targetSdk 35 强制 edge-to-edge——抽屉整页需自行避让状态栏/导航栏，搜索框与状态栏保持 12dp 舒适间距
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        if (docked) {
            Image(
                painter = painterResource(R.drawable.brand_lockup),
                contentDescription = "Gravbit",
                colorFilter = brandDarkTint(),
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp).width(122.dp).height(32.dp),
                contentScale = ContentScale.Fit,
            )
            if (!selMode) {
                OutlinedButton(onClick = onNew, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.text(R.string.chat_start_conversation))
                }
            }
        }
        ChatHistorySearch { Session.navigate(Screen.Search) }
        if (!selMode) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .clickable { onShareImport() }
                        .semantics { contentDescription = strings.text(R.string.chat_share_import) },
                    contentAlignment = Alignment.Center,
                ) {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcLink(
                        Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .clickable { onEnterSelect() }
                        .semantics { contentDescription = strings.text(R.string.chat_multiple) },
                    contentAlignment = Alignment.Center,
                ) {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(
                        Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // R17（令#009）：日期分组头常驻（今天/昨天/7 天内/更早，与网页版同款）
        val dayMs = 86_400_000L
        val nowT = System.currentTimeMillis()
        fun bucket(ts: Long): String {
            val d = ((nowT - ts + dayMs / 2) / dayMs).toLong()
            return when {
                d <= 0L -> strings.text(R.string.chat_history_today)
                d == 1L -> strings.text(R.string.chat_history_yesterday)
                d <= 7L -> strings.text(R.string.chat_history_week)
                else -> strings.text(R.string.chat_history_earlier)
            }
        }
        val order = listOf(strings.text(R.string.chat_history_today), strings.text(R.string.chat_history_yesterday), strings.text(R.string.chat_history_week), strings.text(R.string.chat_history_earlier))
        val sessions = AppChat.sessions
        val grouped = remember(sessions, nowT / 60_000L) {
            sessions.groupBy { bucket(Archive.parseIso(it.updatedAt)) }
                .toList().sortedBy { order.indexOf(it.first) }
        }
        val firstGroupHeader = grouped.firstOrNull()?.first
        val pullState = rememberPullToRefreshState()
        var refreshing by remember { mutableStateOf(false) }
        val refreshScope = rememberCoroutineScope()
        val refreshGapPx = with(LocalDensity.current) { 48.dp.toPx() }
        val listShiftPx by remember(pullState, refreshGapPx) {
            androidx.compose.runtime.derivedStateOf {
                pullState.distanceFraction.coerceIn(0f, 1.35f) * refreshGapPx
            }
        }
        fun beginRefresh() {
            if (refreshing) return
            refreshing = true
            val t0 = android.os.SystemClock.elapsedRealtime()
            refreshScope.launch {
                try {
                    if (!cn.funthrive.gravbit.data.ByokStore.isByok && Session.cookies.hasSession()) {
                        cn.funthrive.gravbit.net.Sync.syncOnce(AppChat.storeForSync(), force = true)
                    }
                    AppChat.reloadSessions()
                    val remain = 800L - (android.os.SystemClock.elapsedRealtime() - t0)
                    if (remain > 0) kotlinx.coroutines.delay(remain)
                } finally {
                    refreshing = false
                }
            }
        }
        val rowBounds = remember { mutableMapOf<String, androidx.compose.ui.geometry.Rect>() }
        val selectedLive = androidx.compose.runtime.rememberUpdatedState(selected)
        val setSelLive = androidx.compose.runtime.rememberUpdatedState(onSetSelected)
        var listBoxOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        var listViewportHeight by remember { mutableStateOf(0f) }
        Box(
            Modifier.weight(1f).clipToBounds().pullToRefresh(
                isRefreshing = refreshing,
                state = pullState,
                threshold = 32.dp,
                onRefresh = ::beginRefresh,
            ),
        ) {
        if (listShiftPx > 0.5f || refreshing) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(1f)
                    .graphicsLayer {
                        translationY = (listShiftPx - 36.dp.toPx()) / 2f
                        alpha = pullState.distanceFraction.coerceIn(0f, 1f)
                    },
            ) { RefreshIndicator(pullState.distanceFraction.coerceIn(0f, 1f), refreshing) }
        }
        LazyColumn(
            state = listScroll,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    listBoxOrigin = it.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
                    listViewportHeight = it.size.height.toFloat()
                }
                .pointerInput(selMode, grouped) {
                    if (!selMode) return@pointerInput
                    val slop = 10.dp.toPx()
                    val selectionGutter = 54.dp.toPx()
                    awaitPointerEventScope {
                        var start: androidx.compose.ui.geometry.Offset? = null
                        var moved = false
                        var target = true
                        var lastId: String? = null
                        fun idAt(pos: androidx.compose.ui.geometry.Offset): String? =
                            rowBounds.entries.firstOrNull { it.value.contains(pos) }?.key
                        fun setRange(a: String, b: String, want: Boolean) {
                            val ya = rowBounds[a]?.center?.y ?: return
                            val yb = rowBounds[b]?.center?.y ?: return
                            val lo = minOf(ya, yb)
                            val hi = maxOf(ya, yb)
                            for ((id, r) in rowBounds) {
                                if (r.center.y in lo..hi) setSelLive.value(id, want)
                            }
                        }
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = e.changes.firstOrNull() ?: continue
                            if (!ch.pressed) {
                                start = null; moved = false; lastId = null
                                continue
                            }
                            val pos = ch.position
                            val s = start
                            if (s == null) {
                                start = pos
                                moved = false
                                target = true
                                lastId = null
                                continue
                            }
                            // 行内容区的纵划继续交给会话列表，圆框左沟保留连续划选。
                            if (s.x !in 0f..selectionGutter) continue
                            if (!moved && (pos - s).getDistance() > slop) {
                                moved = true
                                // 起手行也要选上（首帧移动采样可能已越过它）
                                val startId = idAt(listBoxOrigin + s)
                                if (startId != null) {
                                    target = !selectedLive.value.contains(startId)
                                    setSelLive.value(startId, target)
                                    lastId = startId
                                }
                            }
                            if (!moved) continue
                            val id = idAt(listBoxOrigin + pos)
                            if (id != null) {
                                val prev = lastId
                                if (prev == null) {
                                    target = !selectedLive.value.contains(id)
                                    setSelLive.value(id, target)
                                } else if (id != prev) {
                                    // 快速滑动时采样点可能跳过中间行：按两行中心 y 补齐整段
                                    setRange(prev, id, target)
                                }
                                if (id != prev) {
                                    lastId = id
                                }
                            }
                            ch.consume()
                        }
                    }
                }
                .graphicsLayer { translationY = listShiftPx },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for ((header, list) in grouped) {
                item(key = "history-heading:$header", contentType = "heading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            header,
                            style = MaterialTheme.typography.labelLarge,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (header == firstGroupHeader && selMode) {
                            val allSelected = selected.size == sessions.size
                            Box(
                                Modifier.size(30.dp).clip(CircleShape)
                                    .clickable { onSelectAll() }
                                    .semantics { contentDescription = if (allSelected) strings.text(R.string.chat_deselect_all) else strings.text(R.string.chat_select_all) },
                                contentAlignment = Alignment.Center,
                            ) {
                                cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(
                                    Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box(
                                Modifier.size(30.dp).clip(CircleShape)
                                    .clickable { onExitSelect() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = strings.text(R.string.chat_exit_selection), modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            items(list, key = { "history-session:${it.id}" }, contentType = { "session" }) { s ->
                // R17（令#009/#011）：抽屉行=勾选(多选态)/标题（+置顶星）+右侧已用 token；无头像/日期/摘要
                val sel = selMode && selected.contains(s.id)
                val active = docked && !selMode && s.id == AppChat.activeId
                DisposableEffect(s.id) { onDispose { rowBounds.remove(s.id) } }
                val contentStart = androidx.compose.animation.core.animateDpAsState(
                    targetValue = if (selMode) 54.dp else 10.dp,
                    animationSpec = tween(180), label = "sessionContentStart",
                )
                val circleAlpha by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (selMode) 1f else 0f,
                    animationSpec = tween(180), label = "sessionCircleAlpha",
                )
                val circleScale by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (selMode) 1f else 0.65f,
                    animationSpec = tween(180), label = "sessionCircleScale",
                )
                val contentStartDp: androidx.compose.ui.unit.Dp = contentStart.value
                val circleFill = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
                val circleStroke = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                val circleCheck = MaterialTheme.colorScheme.onPrimary
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithContent {
                            drawContent()
                            if (!selMode || circleAlpha <= 0f) return@drawWithContent
                            val viewportTop = listBoxOrigin.y
                            val row = listScroll.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.key == "history-session:${s.id}" } ?: return@drawWithContent
                            val rowTop = viewportTop + row.offset + listShiftPx
                            val circleY = SessionSelectionGeometry.visibleCircleY(
                                rowTop,
                                rowTop + size.height,
                                viewportTop,
                                viewportTop + listViewportHeight,
                            ) ?: return@drawWithContent
                            val center = androidx.compose.ui.geometry.Offset(27.dp.toPx(), circleY - rowTop)
                            val radius = 11.dp.toPx() * circleScale
                            if (sel) {
                                drawCircle(circleFill, radius = radius, center = center, alpha = circleAlpha)
                                val checkColor = circleCheck
                                val stroke = 2.dp.toPx()
                                drawLine(checkColor, Offset(center.x - radius * 0.45f, center.y), Offset(center.x - radius * 0.08f, center.y + radius * 0.34f), stroke, alpha = circleAlpha)
                                drawLine(checkColor, Offset(center.x - radius * 0.08f, center.y + radius * 0.34f), Offset(center.x + radius * 0.48f, center.y - radius * 0.36f), stroke, alpha = circleAlpha)
                            } else {
                                drawCircle(circleFill, radius = radius, center = center, alpha = circleAlpha)
                                drawCircle(
                                    circleStroke, radius = radius, center = center,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()),
                                    alpha = circleAlpha,
                                )
                            }
                        }
                        .onGloballyPositioned {
                            rowBounds[s.id] = it.boundsInRoot()
                        }
                        .padding(vertical = 1.dp)
                        .clip(SafeRoundedShape(14.dp))
                        .background(
                            androidx.compose.animation.animateColorAsState(
                                targetValue = if (sel || active) cn.funthrive.gravbit.ui.theme.gravbitPillIdleBg() else Color.Transparent,
                                animationSpec = tween(160),
                                label = "selRowBg",
                            ).value,
                        )
                        .combinedClickable(
                            onClick = { if (selMode) onToggle(s.id) else onOpen(s.id) },
                            onLongClick = { if (!selMode) onLongPress(s.id) },
                        )
                        .semantics { if (selMode || docked) this.selected = sel || active }
                        .padding(
                            androidx.compose.foundation.layout.PaddingValues(
                                start = contentStartDp,
                                end = 10.dp,
                                top = 9.dp,
                                bottom = 9.dp,
                            )
                        ),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (s.pinned) {
                            Icon(Icons.Filled.Star, contentDescription = strings.text(R.string.chat_pinned), modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(5.dp))
                        }
                        ChatHistoryTitle(s.title ?: strings.text(R.string.chat_new_conversation), Modifier.weight(1f))
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !selMode,
                            enter = fadeIn(tween(140)),
                            exit = fadeOut(tween(100)),
                        ) {
                            // #137 D3：抽屉每行只按 id/更新时间/消息数缓存 token 估算，避免逐字符扫全会话。
                            val tokenLabel = remember(s.id, s.updatedAt, s.messages.size) { sessionTokenLabel(s) }
                            Text(
                                tokenLabel,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
            }
            if (sessions.isEmpty()) item(contentType = "empty") {
                Text(
                    strings.text(R.string.chat_empty_history),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        if (!selMode) {
            // 浏览时向底栏渐隐，多选时让可点击条目一直清晰可见。
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainerLow),
                        ),
                    ),
            )
        }
        }
        // 固定高度底栏：多选动作条出现/消失时不再推动头像/账户/BYOK 行。
        Box(Modifier.fillMaxWidth().height(60.dp)) {
        // 底部头像行（UPDATE-UX 红点挂头像右上角）：透明版 mark，深浅自动切；点击进账户页
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.CenterStart)
                .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable {
                    if (Edition.updateAvailable) Edition.openUpdate()
                    else onAccount()
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                val av = cn.funthrive.gravbit.net.AvatarCache.avatar.takeUnless { cn.funthrive.gravbit.data.ByokStore.isByok }
                if (av != null) {
                    Image(
                        bitmap = av.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape),
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.brand_mark),
                        contentDescription = null,
                        colorFilter = brandDarkTint(),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(32.dp),
                    )
                }
                if (Edition.updateAvailable) {
                    // 红点：直径 8dp、头像右上角（UPDATE-UX §2）
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.error, CircleShape)
                    )
                }
            }
            // 属主定案：头像+昵称便于核对账户身份；BYOK 无账号显示模式名
            Text(
                if (cn.funthrive.gravbit.data.ByokStore.isByok) strings.text(R.string.chat_byok_mode) else Session.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        IconButton(
            onClick = { Session.navigate(Screen.Settings) },
            modifier = Modifier.size(40.dp).semantics { contentDescription = strings.text(R.string.ui_settings) },
        ) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        }
        // 多选动作条：从中心向两侧展开，覆盖头像行（官方形态）
        androidx.compose.animation.AnimatedVisibility(
            visible = selMode,
            modifier = Modifier.align(Alignment.CenterStart),
            enter = expandHorizontally(expandFrom = Alignment.CenterHorizontally, animationSpec = tween(190)) + fadeIn(tween(140)),
            exit = shrinkHorizontally(shrinkTowards = Alignment.CenterHorizontally, animationSpec = tween(160)) + fadeOut(tween(100)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) {}
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BarAction(
                    Modifier.weight(1f),
                    strings.text(R.string.chat_pin),
                    { cn.funthrive.gravbit.ui.icons.IconLine.IcPin(Modifier.size(20.dp), color = if (selected.isEmpty()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface) },
                    selected.isNotEmpty(),
                    MaterialTheme.colorScheme.onSurface,
                ) { onBulkPin() }
                Box(Modifier.width(0.6.dp).height(22.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)))
                BarAction(
                    Modifier.weight(1f),
                    strings.text(R.string.chat_share),
                    { cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(20.dp), color = if (selected.isEmpty()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface) },
                    selected.isNotEmpty(),
                    MaterialTheme.colorScheme.onSurface,
                ) { onBulkShare() }
                Box(Modifier.width(0.6.dp).height(22.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)))
                BarAction(
                    Modifier.weight(1f),
                    strings.text(R.string.ui_delete),
                    { cn.funthrive.gravbit.ui.icons.IconLine.IcTrash(Modifier.size(20.dp), color = if (selected.isEmpty()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error) },
                    selected.isNotEmpty(),
                    MaterialTheme.colorScheme.error,
                ) { onBulkDelete() }
            }
        }
        }
    }
}

/* ── 消息流 ── */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageList(
    session: cn.funthrive.gravbit.chat.ChatSession,
    modifier: Modifier,
    messageGroupIds: Map<Long, Long>,
    selectedGroups: Set<Long>?,
    onEnterShareMode: (Long) -> Unit,
    onToggleShareGroup: (Long) -> Unit,
) {
    val strings = interfaceStrings()
    // #137 F4：订阅会话整表替换信号（409 恢复），不依赖外层 sessions 交换间接触发。
    val sessionRevision = session.revision
    // 列表快照：消息可能由 IO 协程增删（发送/停止/重新生成/409 恢复），
    // LazyColumn 的 count 与 content 必须读同一份不可变快照，否则会在测量期
    // 出现 IndexOutOfBounds（count=4 而列表已被 clear 成 3）。
    val messages = session.messages.toList()
    val streaming = AppChat.streamingId == session.id
    val streamingMessageId = session.currentMessageId.takeIf {
        streaming && messages.lastOrNull()?.status == MsgStatus.WIP
    }
    val liveMessage = messages.lastOrNull { it.id == streamingMessageId }
    val archivedResults = remember(session, sessionRevision, messages, liveMessage) {
        messages.asSequence().filter { it !== liveMessage }.flatMap { it.fragments.asSequence() }
            .filterIsInstance<Fragment.ToolSearch>().flatMap { it.results.asSequence() }
            .map { it.url }.distinct().toList()
    }
    val liveResults by remember(liveMessage) {
        androidx.compose.runtime.derivedStateOf {
            liveMessage?.rev?.intValue
            liveMessage?.fragments.orEmpty().filterIsInstance<Fragment.ToolSearch>()
                .flatMap { it.results }.map { it.url }.distinct()
        }
    }
    val citeNumbers = remember(archivedResults, liveResults) {
        (archivedResults + liveResults).distinct().mapIndexed { index, url -> url to index + 1 }.toMap()
    }
    val citeIndexOf: (String) -> Int = remember(citeNumbers) { { citeNumbers[it] ?: 0 } }
    val variants = MsgVariantState.indexById.toMap()
    val thoughtStyle = MaterialTheme.typography.bodySmall
    val responseStyle = MaterialTheme.typography.bodyMedium
    val blockCache = remember(session.id) { ReplyBlockCache() }
    val layoutMemo = remember(session, thoughtStyle, responseStyle, citeNumbers) { ReplyLayoutMemo() }
    val menuTarget = MsgMenuRequest.target
    var following by rememberSaveable(session.id) { mutableStateOf(true) }
    var lastRequestedReply by rememberSaveable(session.id) { mutableStateOf<Long?>(null) }
    var pausedReply by rememberSaveable(session.id) { mutableStateOf<Long?>(null) }
    // Do not replace a live, tall row under the reader with multiple lazy rows or silently
    // remove its thought pane. Let the next explicit return to the tail settle that transition.
    val readingReply = pausedReply?.takeIf { !following && it == messages.lastOrNull()?.id }
    val layoutStream = streamingMessageId ?: readingReply
    val keepWholeReply = (menuTarget?.id?.takeIf { MsgMenuRequest.blocks?.let { it !is LazySelectionText } == true }
        ?: BlockSelectState.wholeDocumentMessageId).takeIf { it != streamingMessageId }
    val parentUsers = remember(session, sessionRevision, messages) {
        messages.filter { it.role == Role.USER }.associateBy { it.id }
    }
    // For long histories, lay out the latest turns first and keep the visible row when prepending.
    val lastDeferredId = remember(session.id) { messages.getOrNull(messages.size - 5)?.id }
    var historyReady by rememberSaveable(session.id) { mutableStateOf(lastDeferredId == null) }
    val recentStart = if (historyReady || lastDeferredId == null) 0
        else messages.indexOfFirst { it.id == lastDeferredId } + 1
    val olderMessages = messages.subList(0, recentStart)
    val recentMessages = messages.subList(recentStart, messages.size)
    val rows by remember(sessionRevision, recentMessages, parentUsers, layoutStream, keepWholeReply, variants, layoutMemo, blockCache) {
        // Watch historical revisions without making each update of the live reply rebuild the list.
        androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.referentialEqualityPolicy()) {
            conversationRows(recentMessages, parentUsers, layoutStream, keepWholeReply, variants, thoughtStyle, responseStyle, citeNumbers, blockCache, layoutMemo)
        }
    }
    val thinkingStates = rememberSaveable(session.id, saver = ThinkingPositions) {
        mutableMapOf<Long, MutableMap<Int, ThinkingState>>()
    }
    LaunchedEffect(messages) {
        if (thinkingStates.isNotEmpty()) {
            thinkingStates.keys.retainAll(messages.mapTo(mutableSetOf()) { it.id })
        }
    }
    // 打开会话时直接从末条起排，避免首帧从顶部再跳到底部
    val listState = rememberSaveable(session.id, saver = LazyListState.Saver) {
        LazyListState(
            firstVisibleItemIndex = rows.lastIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = 0,
        )
    }
    val latestMessages by rememberUpdatedState(messages)
    val latestParentUsers by rememberUpdatedState(parentUsers)
    LaunchedEffect(sessionRevision, olderMessages, layoutStream, keepWholeReply, variants, layoutMemo, blockCache) {
        if (olderMessages.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        val prepared = ReplyLayoutMemo.prepareHistory(
            olderMessages, latestParentUsers, layoutStream, keepWholeReply,
            variants, thoughtStyle, responseStyle, citeNumbers, blockCache,
        )
        snapshotFlow { !listState.isScrollInProgress && !BlockSelectState.dragging }.first { it }
        val index = listState.firstVisibleItemIndex
        val anchor = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        val scrollOffset = listState.firstVisibleItemScrollOffset
        val allMessages = latestMessages
        layoutMemo.merge(prepared)
        val fullRows = conversationRows(
            allMessages, latestParentUsers, layoutStream, keepWholeReply,
            variants, thoughtStyle, responseStyle, citeNumbers, blockCache, layoutMemo,
        )
        val anchorIndex = fullRows.indexOfFirst { it.key == anchor?.key }
        historyReady = true
        if (anchorIndex >= 0) listState.requestScrollToItem(anchorIndex, scrollOffset)
    }
    val touch = remember(listState) { TailTouch() }
    val readingWidth = rememberSaveable(session.id, saver = ReadingWidthViewport.Saver) { ReadingWidthViewport() }
    androidx.compose.runtime.SideEffect {
        readingWidth.capture = {
            readingReply?.takeIf { rows.getOrNull(listState.firstVisibleItemIndex)?.message?.id == it }
                ?.let(readingWidth::point)
        }
    }
    RestoreReadingWidth(readingWidth, listState, readingReply, touch)
    fun pauseReading() {
        following = false
        if (streamingMessageId != null) pausedReply = streamingMessageId
    }
    val goToLatest = {
        thinkingStates[streamingMessageId ?: readingReply]?.values?.forEach { it.following = true }
        pausedReply = null
        following = true
    }
    LaunchedEffect(streamingMessageId) {
        if (streamingMessageId != null && lastRequestedReply != streamingMessageId) {
            lastRequestedReply = streamingMessageId
            goToLatest()
        }
    }
    // A long press can start a selection without any scroll delta. Hold its original rendering
    // through the final block-stop just as we would for a manual upward gesture.
    val inspectingReply = streamingMessageId != null &&
        (menuTarget?.id == streamingMessageId || BlockSelectState.msgId == streamingMessageId)
    LaunchedEffect(inspectingReply, streamingMessageId) {
        if (inspectingReply) pauseReading()
    }
    val readingScroll = rememberReadingScroll(
        listState, moreHistory = recentStart > 0, onRead = ::pauseReading, onReturn = goToLatest,
    )
    FollowMeasuredTail(listState, thinking = false) {
        following && !touch.pressed && !BlockSelectState.dragging &&
            BlockSelectState.msgId == null && MsgMenuRequest.target == null && selectedGroups == null
    }
    val waitingInsideThought = readingReply?.let { id ->
        thinkingStates[id]?.values?.any { !it.following && it.scroll.canScrollForward }
    } == true
    val showCapsule = !following && (listState.canScrollForward || waitingInsideThought)
    Box(modifier) {
        // #248：选态下滚动开始→自动隐藏菜单（选区保持，140/110ms 同款动画由 visible 驱动）
        LaunchedEffect(listState) {
            snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                if (scrolling && BlockSelectState.msgId != null) BlockSelectState.menuHidden = true
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().readingWidthViewport(readingWidth)
                .observeTailTouch(touch).nestedScroll(readingScroll),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            itemsIndexed(
                rows, key = { _, row -> row.key },
                contentType = { _, row -> row.section?.let { it.blocks.isNotEmpty() } ?: row.message.role },
            ) { index, row ->
                val m = row.message
                val sharing = selectedGroups != null
                val groupId = messageGroupIds[m.id]
                val toggleShareGroup by rememberUpdatedState(onToggleShareGroup)
                val rowModifier = Modifier.fillMaxWidth().then(
                    if (row.first && (index > 0 || recentStart > 0)) Modifier.padding(top = 10.dp) else Modifier,
                )
                Box(rowModifier) {
                    Row(verticalAlignment = Alignment.Top) {
                        if (sharing) Spacer(Modifier.width(48.dp))
                        Box(Modifier.weight(1f)) {
                            MessageRow(
                                m,
                                streaming = m.id == streamingMessageId,
                                isLast = m.id == messages.lastOrNull()?.id,
                                citeIndexOf = citeIndexOf,
                                parentUser = parentUsers[m.parentId],
                                longReply = row.layout,
                                section = row.section,
                                thinkingState = { fragment ->
                                    thinkingStates.getOrPut(m.id) { mutableMapOf() }
                                        .getOrPut(fragment) { ThinkingState() }
                                },
                                sharing = sharing,
                                onShare = groupId?.let { id -> { onEnterShareMode(id) } },
                                onReadingLayoutChange = ::pauseReading,
                                keepThoughtOpen = m.id == readingReply,
                                onThinkingReturn = {
                                    if (m.id == readingReply && listState.tailGap() < 1f) goToLatest()
                                },
                            )
                            if (sharing) {
                                Box(Modifier.matchParentSize().pointerInput(groupId) {
                                    detectTapGestures { if (groupId != null) toggleShareGroup(groupId) }
                                })
                            }
                        }
                    }
                    if (sharing && groupId != null) {
                        val showCheckbox by remember(index, row.first, listState) {
                            androidx.compose.runtime.derivedStateOf {
                                row.first || listState.firstVisibleItemIndex == index
                            }
                        }
                        if (showCheckbox) Box(Modifier.matchParentSize()) {
                            ShareMessageCheckbox(
                                checked = groupId in selectedGroups.orEmpty(),
                                label = if (m.role == Role.USER) strings.text(R.string.chat_question_group) else strings.text(R.string.chat_answer_group),
                                onToggle = { onToggleShareGroup(groupId) },
                                modifier = Modifier.align(Alignment.TopStart).offset {
                                    val layout = listState.layoutInfo
                                    val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
                                    val y = if (item == null) 0 else (layout.viewportStartOffset - item.offset)
                                        .coerceIn(0, (item.size - 48.dp.roundToPx()).coerceAtLeast(0))
                                    IntOffset(0, y)
                                },
                            )
                        }
                    }
                }
            }
        }
        LongReplyMenu(rows, messageGroupIds, onEnterShareMode)
        AnimatedVisibility(
            visible = showCapsule && selectedGroups == null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 12.dp),
            enter = fadeIn(tween(120)) + slideInVertically(tween(180)) { it / 2 },
            exit = fadeOut(tween(100)) + slideOutVertically(tween(150)) { it / 2 },
        ) {
            androidx.compose.material3.Surface(
                shape = CircleShape,
                color = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
                shadowElevation = 5.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = goToLatest)
                    .semantics { contentDescription = strings.text(R.string.chat_latest) },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcChevronLeft(
                        Modifier.size(19.dp).graphicsLayer { rotationZ = -90f },
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LongReplyMenu(
    rows: List<ConversationRow>,
    messageGroupIds: Map<Long, Long>,
    onEnterShareMode: (Long) -> Unit,
) {
    val target = MsgMenuRequest.target ?: return
    if (rows.none { it.message === target && it.layout != null }) return
    MessageMenu(
        target, isUser = false,
        onShare = messageGroupIds[target.id]?.let { groupId -> { onEnterShareMode(groupId) } },
    )
}

@Composable
private fun ShareMessageCheckbox(checked: Boolean, label: String, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier.size(48.dp)
            .toggleable(value = checked, role = SemanticRole.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier.padding(start = 6.dp).size(22.dp)
                .border(1.5.dp, if (checked) colors.primary else colors.outline, CircleShape)
                .background(if (checked) colors.primary else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(Modifier.size(15.dp), color = colors.onPrimary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    m: ChatMessage,
    streaming: Boolean,
    isLast: Boolean,
    citeIndexOf: (String) -> Int = { 0 },
    parentUser: ChatMessage? = null,
    longReply: LongReplyLayout? = null,
    section: ReplySection? = null,
    thinkingState: (Int) -> ThinkingState,
    sharing: Boolean,
    onShare: (() -> Unit)?,
    onReadingLayoutChange: () -> Unit = {},
    keepThoughtOpen: Boolean = false,
    onThinkingReturn: () -> Unit = {},
) {
    val strings = interfaceStrings()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    if (m.role == Role.USER) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            val attachments = m.fragments.filterIsInstance<Fragment.Request>().firstOrNull()?.images.orEmpty()
                .attachmentGroups().toList()
            var partsToOpen by remember { mutableStateOf<List<AttImage>?>(null) }
            if (attachments.isNotEmpty()) {
                val attScroll = rememberScrollState()
                Row(
                    modifier = Modifier.fillMaxWidth().hScrollClaim(attScroll).horizontalScroll(attScroll).padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (parts in attachments.take(4)) {
                        val im = parts.first()
                        SentAttachmentTile(im) {
                            when {
                                im.splitSource?.canOpenParts == false ->
                                    GravitToast.show(strings.text(R.string.chat_attachment_analysis_only), 2600)
                                parts.size > 1 -> partsToOpen = parts
                                else -> scope.launch { downloadAndOpen(context, im) }
                            }
                        }
                    }
                    if (attachments.size > 4) {
                        Surface(
                            shape = CircleShape,
                            color = cn.funthrive.gravbit.ui.theme.gravbitRowBg(),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "+" + (attachments.size - 4),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            partsToOpen?.let { parts ->
                AlertDialog(
                    onDismissRequest = { partsToOpen = null },
                    title = { Text(strings.text(R.string.chat_pdf_parts)) },
                    text = {
                        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                            parts.forEachIndexed { index, part ->
                                TextButton(onClick = {
                                    partsToOpen = null
                                    scope.launch { downloadAndOpen(context, part) }
                                }) {
                                    cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(
                                        Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.text(R.string.chat_pdf_part, index + 1))
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { partsToOpen = null }) { Text(strings.text(R.string.chat_close)) } },
                )
            }
            // R9-5(f_002)：用户气泡浅蓝 tint；R9-4 变体分支切换
            val vIdx = MsgVariantState.current(m)
            val shownQ = m.variants.getOrNull(vIdx)?.q ?: Archive.questionText(m)
            // R12：按压/高亮=整条气泡一体（不再逐内容块闪动）
            var userPressing by remember { mutableStateOf(false) }
            // 纯图片消息不画空蓝气泡：缩略图就是消息本体
            if (shownQ.isNotBlank()) {
            var userExpanded by rememberSaveable(m.id) { mutableStateOf(false) }
            var userOverflow by remember(shownQ) { mutableStateOf(false) }
            val questionText = remember(shownQ) { ChatSanitize.sanitize(shownQ).replace("\r\n", "\n").replace('\r', '\n') }
            val questionBlocks = remember(questionText) { listOf(questionText) }
            val questionSelected = BlockSelectState.msgId == m.id
            LaunchedEffect(m.id, questionBlocks, questionSelected) { BlockSelectState.updateDocument(m.id, questionBlocks) }
            LaunchedEffect(questionSelected, userOverflow) {
                if (questionSelected && userOverflow) userExpanded = true
            }
            ChatQuestionBubble(pressed = userPressing && !questionSelected) {
                Box(
                    modifier = Modifier.animateContentSize(tween(200)).conversationTextGestures(
                        m.id,
                        questionBlocks,
                        enabled = !sharing,
                        onLongPress = { hit, root ->
                            MsgMenuRequest.open(
                                m, isUser = true, blocks = questionBlocks,
                                blockIndex = hit.blockIndex, charOffset = hit.charOffset,
                                pressX = root.x, pressY = root.y,
                            )
                        },
                        onBeforeSelect = { if (userOverflow) userExpanded = true },
                        onPressState = { userPressing = it },
                    ),
                ) {
                    SelectionMarkdown(
                        questionText,
                        MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(
                            start = 14.dp, end = 14.dp, top = 10.dp,
                            bottom = if (userOverflow) 34.dp else 10.dp,
                        ),
                        selectionBinding = if (sharing) null else TextSelectionBinding(m.id, 0),
                        maxLines = if (userExpanded) Int.MAX_VALUE else 8,
                        onOverflow = { if (it && !userExpanded) userOverflow = true },
                        plain = true,
                    )
                    if (userOverflow) {
                        val chevronAlpha by androidx.compose.animation.core.animateFloatAsState(
                            targetValue = if (userExpanded) 180f else 0f,
                            animationSpec = tween(180), label = "userChevron",
                        )
                        if (!userExpanded) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(28.dp)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0f),
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.98f),
                                            ),
                                        ),
                                    ),
                            )
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape)
                                .clickable {
                                    BlockSelectState.close()
                                    userExpanded = !userExpanded
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "⌄",
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.graphicsLayer { rotationZ = chevronAlpha },
                            )
                        }
                    }
                }
            }
            }
            if (!sharing) MessageMenu(m, isUser = true, onShare = onShare)
            if (m.variants.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    TextButton(
                        enabled = vIdx > 0,
                        onClick = { MsgVariantState.set(m, vIdx - 1) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                    ) { Text("‹", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(
                        (vIdx + 1).toString() + "/" + (m.variants.size + 1),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        enabled = vIdx < m.variants.size,
                        onClick = { MsgVariantState.set(m, vIdx + 1) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                    ) { Text("›", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        return
    }

    // R6-2：读 rev 订阅流式修订（不读则 keyed item 永不重组=整段落地观感的真凶）
    val revTick = m.rev.intValue
    val fragments = longReply?.fragments ?: m.fragments
    val generating = streaming && m.status == MsgStatus.WIP
    val appending = generating && !AppChat.recoveringAnswer
    val thinking = if (longReply != null) longReply.thinking else remember(m, revTick, generating) {
        thinkingOverview(fragments, generating)
    }
    val msgResults = longReply?.results ?: remember(m, revTick) {
        fragments.filterIsInstance<Fragment.ToolSearch>().flatMap { it.results }.distinctBy { it.url }
    }
    val inlineCites = if (longReply == null) remember(m, revTick) {
        fragments.filterIsInstance<Fragment.Response>().flatMap { it.citations }.distinctBy { it.url }
    } else emptyList()
    val citeResolver: (Int) -> String? = longReply?.citeResolver ?: remember(msgResults.size) {
        ConversationCitationResolver(msgResults.size)
    }
    val thoughtStyle = MaterialTheme.typography.bodySmall
    val responseStyle = MaterialTheme.typography.bodyMedium
    val renderedFragments = HashMap<Int, List<ResponseBlock>>()
    val selectionPlan = if (longReply != null) {
        if (section != null && fragments.getOrNull(section.fragmentIndex) is Fragment.Response) {
            renderedFragments[section.fragmentIndex] = remember(longReply, section) { longReply.prepare(section) }
        }
        AssistantSelectionPlan(
            longReply.selectionText,
            if (section == null) emptyMap() else mapOf(section.fragmentIndex to section.selectionStart),
        )
    } else {
        val varA = parentUser?.let { pu -> pu.variants.getOrNull(MsgVariantState.current(pu))?.a }
        for ((index, fragment) in fragments.withIndex()) {
            when (fragment) {
                is Fragment.Think -> if (fragment.content.isNotBlank()) {
                    renderedFragments[index] = key(index) {
                        prepareResponseBlocks(fragment.content, thoughtStyle, appendStream = fragment.appendStream.takeIf { appending })
                    }
                }
                is Fragment.Response -> if (fragment.content.isNotBlank()) {
                    renderedFragments[index] = key(index) {
                        val cites = fragment.citations.mapIndexed { i, citation ->
                            (fragment.citePositions.getOrNull(i) ?: Int.MAX_VALUE) to
                                (citeIndexOf(citation.url).takeIf { it > 0 }?.toString() ?: (i + 1).toString())
                        }
                        prepareResponseBlocks(
                            varA ?: fragment.content, responseStyle, cites, citeResolver,
                            appendStream = fragment.appendStream.takeIf { appending && varA == null },
                        )
                    }
                }
                else -> Unit
            }
        }
        remember(m.id, revTick, renderedFragments) {
            assistantSelectionPlan(
                m,
                renderedFragments.mapValues { (_, blocks) -> blocks.mapNotNull { it.selectionText } },
            )
        }
    }
    fun showCitation(n: Int) {
        val result = msgResults.getOrNull(n - 1)
        val citation = if (result == null) (longReply?.citations ?: inlineCites).getOrNull(n - 1) else null
        when {
            result != null -> SourcePanelState.show(n, result.title, result.siteName, result.url, result.snippet)
            citation != null -> SourcePanelState.show(n, citation.title, null, citation.url, citation.citedText)
        }
    }
    if (longReply == null || section != null) {
        LaunchedEffect(m.id, longReply ?: selectionPlan.blocks, BlockSelectState.msgId == m.id) {
            BlockSelectState.updateDocument(m.id, selectionPlan.blocks)
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().conversationTextGestures(
            m.id,
            selectionPlan.blocks,
            enabled = !sharing && (longReply == null || section != null),
            onCitationTap = ::showCitation,
            onLongPress = { hit, root ->
                MsgMenuRequest.open(
                    m, isUser = false, blocks = selectionPlan.blocks,
                    blockIndex = hit.blockIndex, charOffset = hit.charOffset,
                    pressX = root.x, pressY = root.y,
                )
            },
        ),
        horizontalAlignment = Alignment.Start,
    ) {
        val indices = if (longReply == null) fragments.indices
            else section?.let { it.fragmentIndex..it.fragmentIndex } ?: IntRange.EMPTY
        for (idx in indices) {
            val f = fragments.getOrNull(idx) ?: continue
            when (f) {
                is Fragment.Think -> {
                    // The stream determines the section label and formula preview.
                    val tailStreaming = appending && f.elapsedSecs == null
                    if (thinking != null && (f.content.isNotBlank() || tailStreaming)) {
                        val blocks = renderedFragments[idx].orEmpty()
                        val selectableBlocks = section?.selectableBlocks ?: blocks.count { it.selectionText != null }
                        val sectionState = thinkingState(idx)
                        key(idx) {
                            ThinkBlock(
                                state = sectionState,
                                disclosure = if (idx == thinking.firstIndex) sectionState else thinkingState(thinking.firstIndex),
                                heading = thinking.takeIf { idx == it.firstIndex },
                                defaultOpen = generating || m.stopRequested || keepThoughtOpen,
                                streaming = tailStreaming,
                                selectableBlocks = selectableBlocks,
                                onReadingLayoutChange = onReadingLayoutChange,
                                onThoughtDisclosure = { opening ->
                                    // Closing the live thought is not an upward reading gesture.
                                    // Opening an archived thought, or one above a live answer, is.
                                    if (!streaming || (opening && !tailStreaming)) onReadingLayoutChange()
                                },
                                onThinkingReturn = onThinkingReturn,
                                sectionSelectionOffsets = section?.selectionOffsets,
                                selectionBinding = if (!sharing && selectableBlocks > 0) {
                                    TextSelectionBinding(m.id, selectionPlan.startFor(idx))
                                } else null,
                            ) {
                                if (longReply != null && section != null) {
                                    remember(longReply, section) { longReply.prepareForViewport(section) }
                                } else blocks
                            }
                        }
                    }
                }
                is Fragment.ToolSearch -> {
                    if (f.results.isNotEmpty() || f.queries.isNotEmpty()) SearchBlock(f)
                }
                is Fragment.Response -> {
                    val blocks = renderedFragments[idx]
                    if (blocks != null) {
                        // 视觉对帧（f_002/e_016/e_017 实帧）：AI 回复=平铺无气泡
                        Box(modifier = Modifier.fillMaxWidth()) {
                            ResponseBody(
                                blocks,
                                responseStyle,
                                modifier = Modifier.padding(
                                    start = 14.dp, end = 14.dp,
                                    top = if (section == null || section.blockStart == 0) 10.dp else 0.dp,
                                    bottom = if (section == null || section.lastBlock) 10.dp else 0.dp,
                                ),
                                selectionBinding = if (sharing) null else TextSelectionBinding(m.id, selectionPlan.startFor(idx)),
                                streaming = appending,
                                citeResolver = citeResolver,
                                continuesPreviousBlock = section != null && section.blockStart > 0,
                                paragraphContinuations = section?.paragraphContinuations.orEmpty(),
                            )
                        }
                    }
                }
                is Fragment.TemplateResponse -> {
                    Text(
                        f.content,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                is Fragment.Request -> {}
                is Fragment.ContentRisk -> {
                    if (f.content.isNotBlank()) NoticeBar(f.content, f.style)
                }
                is Fragment.Tip -> {
                    if (f.content.isNotBlank()) NoticeBar(f.content, f.style)
                }
                is Fragment.ToolOpen -> {
                    if (!f.title.isNullOrBlank() || !f.url.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 2.dp),
                        ) {
                            cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            Text((f.title ?: f.url ?: "").take(48), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                is Fragment.ToolFind -> {}
                is Fragment.PartialFileRead -> {}
                // R11-2 属主反馈：官方不展示裸 URL 清单；READ_LINK 归档保留、显示层不渲染
                is Fragment.ReadLink -> {}
            }
        }
        if (longReply == null || section == null) {
            val msgCites = longReply?.citations ?: inlineCites
            // 项1 官方 s_046：一条回答末尾=单个「N 个网页」胶囊（N=本次搜索返回结果总数），非逐引用计数
            if (msgResults.isNotEmpty() || msgCites.isNotEmpty()) {
                CitationCapsule(msgCites, msgResults)
            }
            if (streaming && m.status == MsgStatus.WIP && AppChat.recoveringAnswer) {
                Text(
                    strings.text(R.string.chat_syncing_answer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            } else if (streaming && m.status == MsgStatus.WIP) {
                BusyMark(modifier = Modifier.padding(top = 6.dp).size(16.dp))
            }
            if (!streaming && m.status == MsgStatus.INCOMPLETE) {
                Text(
                    if (m.stopRequested) strings.text(R.string.chat_stopped) else strings.text(R.string.chat_incomplete),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            // #124：每条 assistant 消息尾部 AI 生成标识（流式/停止/重新生成后均保留）
            Text(
                strings.text(R.string.chat_ai_note),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(top = 6.dp),
            )
            // 操作行：复制 / 重新生成（最后一条且非流式）
            if (!sharing && longReply == null) MessageMenu(m, isUser = false, onShare = onShare)
            if (!sharing && !streaming && isLast) {
                // R9-3(f_002)：复制/赞/踩/朗读/分享 左排，重新生成居最右大间隔分离
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ActionIcon(strings.text(R.string.chat_copy), { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }) {
                        clipboard.setText(AnnotatedString(ChatSanitize.sanitize(Archive.replyText(m))))
                        GravitToast.show(strings.text(R.string.chat_copied))
                    }
                    // 属主令：赞/踩移除（图标+toast 全删）
                    if (!localHistoryOnly) ActionIcon(strings.text(R.string.chat_read_aloud), {
                        if (TtsState.speaking) {
                            cn.funthrive.gravbit.ui.icons.IconLine.IcVoiceBars(Modifier.size(18.dp))
                        } else {
                            cn.funthrive.gravbit.ui.icons.IconLine.IcSpeaker(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }) {
                        if (TtsState.speaking) {
                            TtsHelper.stop()
                        } else {
                            TtsHelper.speak(context, ChatSanitize.sanitize(Archive.replyText(m)))
                        }
                    }
                    if (onShare != null) {
                        ActionIcon(strings.text(R.string.chat_share), { cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(17.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }, onClick = onShare)
                    }
                    Spacer(Modifier.weight(1f))
                    val canRegen = m.status == MsgStatus.FINISHED || m.status == MsgStatus.INCOMPLETE || m.status == MsgStatus.FAILED
                    if (canRegen && !localHistoryOnly) {
                        ActionIcon(strings.text(R.string.chat_regenerate), { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }, size = 36.dp) {
                            // R9-3 替换语义：regenerate=移除原回答+原位重生成（R16-2：不新增用户气泡/不二次发送）
                            AppChat.regenerate(m.id, SettingsStore.model, SettingsStore.thinking, SettingsStore.search)
                        }
                    }
                }
            }
        }
    }
}

private class ThinkingState(index: Int = 0, offset: Int = 0) {
    var manualOpen by mutableStateOf<Boolean?>(null)
    var following by mutableStateOf(true)
    val scroll by lazy(LazyThreadSafetyMode.NONE) { LazyListState(index, offset) }
}

// Only position and disclosure metadata, never message contents. Bound the saved state even for
// sessions containing thousands of old thoughts. Restore the inner reader as well as the transcript.
private val ThinkingPositions = androidx.compose.runtime.saveable.listSaver<
    MutableMap<Long, MutableMap<Int, ThinkingState>>, Long,
>(
    save = { states ->
        states.entries.toList().takeLast(16).flatMap { (id, fragments) ->
            fragments.entries.toList().takeLast(8).flatMap { (fragment, state) ->
                listOf(
                    id, fragment.toLong(),
                    when (state.manualOpen) { true -> 1L; false -> 0L; null -> -1L },
                    if (state.following) 1L else 0L,
                    state.scroll.firstVisibleItemIndex.toLong(),
                    state.scroll.firstVisibleItemScrollOffset.toLong(),
                )
            }
        }
    },
    restore = { values ->
        val restored = mutableMapOf<Long, MutableMap<Int, ThinkingState>>()
        values.chunked(6).forEach { row ->
            val state = ThinkingState(row[4].toInt(), row[5].toInt())
            state.manualOpen = when (row[2]) { 1L -> true; 0L -> false; else -> null }
            state.following = row[3] == 1L
            restored.getOrPut(row[0]) { mutableMapOf() }[row[1].toInt()] = state
        }
        restored
    },
)

@Composable
private fun ThinkBlock(
    state: ThinkingState,
    disclosure: ThinkingState,
    heading: ThinkingOverview?,
    selectableBlocks: Int,
    onReadingLayoutChange: () -> Unit,
    onThoughtDisclosure: (Boolean) -> Unit,
    onThinkingReturn: () -> Unit,
    defaultOpen: Boolean,
    streaming: Boolean = false,
    sectionSelectionOffsets: IntArray? = null,
    selectionBinding: TextSelectionBinding? = null,
    blocks: @Composable () -> List<ResponseBlock>,
) {
    val strings = interfaceStrings()
    val byokUiEnglish = cn.funthrive.gravbit.data.ByokStore.isByok && interfaceIsEnglish()
    val messageId = selectionBinding?.messageId
    val open = ReadingCompletionPolicy.thoughtOpen(disclosure.manualOpen, defaultOpen, SettingsStore.thinkAutoCollapse)
    val wasOpen = remember { mutableStateOf(open) }
    LaunchedEffect(open) {
        if (wasOpen.value && !open && messageId != null && BlockSelectState.msgId == messageId &&
            BlockSelectState.startBlock < selectionBinding.blockIndex + selectableBlocks &&
            selectionBinding.blockIndex <= BlockSelectState.endBlock
        ) BlockSelectState.close()
        wasOpen.value = open
    }
    Column {
        // R6-4 官方形态：折叠=「已思考（用时 X 秒）」灰字+细 chevron 旋转；展开=缓动（禁硬切）
        if (heading != null) Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(SafeRoundedShape(10.dp))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                ) {
                    if (messageId != null && BlockSelectState.msgId == messageId) BlockSelectState.close()
                    onThoughtDisclosure(!open)
                    disclosure.manualOpen = !open
                }
                .then(if (cn.funthrive.gravbit.data.ByokStore.isByok) Modifier.semantics {
                    stateDescription = if (open) {
                        if (byokUiEnglish) "Expanded" else "已展开"
                    } else {
                        if (byokUiEnglish) "Collapsed" else "已折叠"
                    }
                } else Modifier)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(
                if (heading.active) strings.text(R.string.chat_thinking)
                else (heading.elapsedSeconds?.let { strings.text(R.string.chat_thought_seconds, it) } ?: strings.text(R.string.chat_thought)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // 官方 s_018：展开=chevron 朝上（⌃），收起=朝右（›）
            val rot by androidx.compose.animation.core.animateFloatAsState(if (open) -90f else 0f, tween(200), label = "thinkChevron")
            Text("›", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.padding(start = 2.dp).graphicsLayer { rotationZ = rot })
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = open,
            enter = expandVertically(tween(180)),
            exit = shrinkVertically(tween(160)),
        ) {
            // R13 官方 v1_20：超长思考=块内滚动+顶缘渐隐；标题行固定不滚
            val maxH = (LocalConfiguration.current.screenHeightDp / 3f).dp
            val density = LocalDensity.current
            val fadeDistance = with(density) { 18.dp.toPx() }
            val textBlocks = blocks()
            val thinkScroll = state.scroll
            val touch = remember(thinkScroll) { TailTouch() }
            val readingScroll = rememberReadingScroll(
                thinkScroll,
                onRead = {
                    state.following = false
                    onReadingLayoutChange()
                },
                onReturn = {
                    state.following = true
                    onThinkingReturn()
                },
            )
            // Drain the last measured thought even if its final chunk and block-stop arrived
            // together. A historical thought, on the other hand, opens at its saved position.
            var liveViewport by remember(thinkScroll) { mutableStateOf(streaming) }
            LaunchedEffect(streaming) { if (streaming) liveViewport = true }
            FollowMeasuredTail(thinkScroll, thinking = true) {
                open && liveViewport && state.following && !touch.pressed &&
                    !BlockSelectState.dragging && BlockSelectState.msgId == null && MsgMenuRequest.target == null
            }
            val selectionIndices = sectionSelectionOffsets ?: remember(textBlocks) {
                var next = 0
                IntArray(textBlocks.size) { index ->
                    next.also { if (textBlocks[index].selectionText != null) next++ }
                }
            }
            val thoughtStyle = MaterialTheme.typography.bodySmall
            Box(Modifier.fillMaxWidth().heightIn(max = maxH)) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().observeTailTouch(touch).nestedScroll(readingScroll)
                        .semantics { isTraversalGroup = true },
                    state = thinkScroll,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 26.dp, end = 10.dp, top = 2.dp, bottom = 6.dp),
                ) {
                    items(textBlocks.size, key = { it }) { index ->
                        ResponseBlockContent(
                            textBlocks[index], thoughtStyle,
                            separated = index > 0,
                            selectionBinding = selectionBinding?.takeIf { open }?.let {
                                it.copy(blockIndex = it.blockIndex + selectionIndices[index])
                            },
                            streaming = streaming,
                            revealNewText = streaming && index == textBlocks.lastIndex,
                        )
                    }
                }
                Box(Modifier.matchParentSize().padding(start = 14.dp)) {
                    Box(Modifier.width(2.dp).fillMaxHeight()
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)))
                }
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .height(18.dp)
                        .graphicsLayer {
                            val hidden = when {
                                !thinkScroll.canScrollBackward -> 0f
                                thinkScroll.firstVisibleItemIndex == 0 -> thinkScroll.firstVisibleItemScrollOffset.toFloat()
                                else -> fadeDistance
                            }
                            alpha = (hidden / fadeDistance).coerceIn(0f, 1f)
                        }
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.surface,
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                ),
                            ),
                        ),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchBlock(f: Fragment.ToolSearch) {
    val strings = interfaceStrings()
    // 项2 官方 s_023：思考区内工具行=放大镜+「搜索到 N 个网页」+favicon 三层堆叠，实时插入
    var showSheet by remember(f) { mutableStateOf(false) }
    val label = if (f.results.isNotEmpty()) strings.text(R.string.chat_search_count, f.results.size)
    else (f.queries.firstOrNull() ?: strings.text(R.string.chat_search)).take(18)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            Modifier
                .padding(start = 14.dp)
                .width(2.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(start = 6.dp)
                .clip(SafeRoundedShape(8.dp))
                .clickable { if (f.results.isNotEmpty()) showSheet = true }
                .padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            cn.funthrive.gravbit.ui.icons.IconLine.IcSearch(Modifier.size(15.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (f.results.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                FaviconStack(f.results, size = 14.dp)
            }
        }
    }
    if (showSheet) SearchResultsSheet(f.results, onDismiss = { showSheet = false })
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CitationCapsule(citations: List<Citation>, results: List<SearchResult>) {
    val strings = interfaceStrings()
    var expand by remember { mutableStateOf(false) }
    val rows = results.ifEmpty {
        citations.distinctBy { it.url }.map {
            SearchResult(it.url, it.title ?: it.url, it.citedText, null, null)
        }
    }
    if (rows.isEmpty()) return
    // 项1 官方 s_046：末尾「N 个网页」=三枚 favicon 叠放+数量，白底细描边胶囊；点击→「搜索结果」弹层
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 6.dp)
            .clip(SafeRoundedShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), SafeRoundedShape(18.dp))
            .clickable { expand = true }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        FaviconStack(rows, size = 17.dp)
        Spacer(Modifier.width(7.dp))
        Text(strings.text(R.string.chat_source_count, rows.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (expand) SearchResultsSheet(rows, onDismiss = { expand = false })
}

/** 官方 s_041「搜索结果」底部弹层：favicon+媒体名+日期+序号 / 标题 / 摘要（行可点开原文） */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SearchResultsSheet(rows: List<SearchResult>, onDismiss: () -> Unit) {
    val strings = interfaceStrings()
    LaunchedEffect(Unit) { BlockSelectState.close() }
    val context = LocalContext.current
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                Text(strings.text(R.string.chat_search_results), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = strings.text(R.string.chat_close), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            ) {
                itemsIndexed(rows) { idx, r ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                onDismiss()
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url)))
                                } catch (_: Exception) {
                                }
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FaviconDot(r.url, r.siteName, size = 20.dp, ring = false, siteIcon = r.siteIcon)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                r.siteName ?: FaviconCache.domainOf(r.url) ?: "",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(6.dp))
                            // 官方 s_041：日期显示=2026/11/19（非 ISO 原文）
                            val dateTxt = (r.publishedAt ?: "").take(10).replace('-', '/')
                            Text(
                                dateTxt,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                (idx + 1).toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            r.title.ifBlank { r.url },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                        )
                        if (r.snippet.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                r.snippet,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class PickedMeta(val name: String, val size: Int, val mime: String)

private fun guessMimeByName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "pdf" -> "application/pdf"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "txt" -> "text/plain"
    "md" -> "text/markdown"
    "csv" -> "text/csv"
    "json" -> "application/json"
    "zip" -> "application/zip"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    else -> "application/octet-stream"
}

private fun documentPurpose(ext: String): String =
    if (ext in setOf("pdf", "doc", "docx", "ppt", "pptx")) "rich_layout_recognition" else "user_data"

// 自带 Key 和旧网关使用本机拆分器与上游的能力上限。
private val localUploadLimits = cn.funthrive.gravbit.net.Meta.UploadLimits(
    direct = cn.funthrive.gravbit.chat.LocalPdfSplit.MAX_PART_BYTES,
    split = 200L * 1024 * 1024,
)

private fun activeUploadLimits(): cn.funthrive.gravbit.net.Meta.UploadLimits =
    if (cn.funthrive.gravbit.data.ByokStore.isByok) localUploadLimits
    else cn.funthrive.gravbit.net.Meta.uploadLimits ?: localUploadLimits

private fun uploadLimitMessage(limit: Long): String = "文件超过 ${limit / (1024 * 1024)}MB"

/** #180：与 web #179 的错误文案对齐；未知错误保留服务端 message。 */
private fun splitErrorText(code: String, message: String, status: Int = 0): String = when (code) {
    "FILE_TOO_LARGE" -> "文件超过 200MB，暂不支持"
    "UNSUPPORTED_TYPE" -> "该文件类型暂不支持"
    "RATE_LIMITED" -> "操作过于频繁，请稍后再试"
    "SPLIT_FAILED" -> "处理失败，请重试"
    "NOT_FOUND" -> "服务暂不可用，请稍后重试"
    else -> message.ifBlank { if (status == 404) "服务暂不可用，请稍后重试" else "处理失败，请重试" }
}

private fun splitPartMime(filename: String, fallback: String): String =
    when (filename.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "txt" -> "text/plain"
        else -> fallback
    }

/** #180：失败红字只用 ≤5 字描述，不显示错误码。 */
private fun shortFailureText(code: String, message: String, split: Boolean): String = when {
    code == "CANCELLED" -> "已取消"
    code == "FILE_TOO_LARGE" || message.contains("200MB") -> "文件过大"
    code == "UNSUPPORTED_TYPE" || message.contains("格式") -> "格式不支持"
    code == "RATE_LIMITED" -> "请求频繁"
    code == "SPLIT_FAILED" -> "处理失败"
    code == "NOT_FOUND" -> "服务未开放"
    message.contains("网络") -> "网络错误"
    else -> if (split) "处理失败" else "上传失败"
}

private fun queryPickedMeta(context: android.content.Context, uri: Uri, fallbackName: String): PickedMeta {
    var name = fallbackName
    var size = 0L
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
            null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (ni >= 0 && !c.isNull(ni)) c.getString(ni)?.takeIf { it.isNotBlank() }?.let { name = it }
                val si = c.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
    }
    val mime = (context.contentResolver.getType(uri) ?: "").ifBlank { guessMimeByName(name) }
    return PickedMeta(name, size.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(), mime)
}

private fun formatAttachmentSize(bytes: Int): String = when {
    bytes <= 0 -> "大小未知"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun List<AttImage>.attachmentGroups(): Collection<List<AttImage>> =
    groupBy { it.splitSource?.id ?: it.id }.values

private fun attachmentSizeLabel(attachment: AttImage): String =
    formatAttachmentSize(attachment.splitSource?.sizeBytes ?: attachment.sizeBytes)

private suspend fun openDraftDocument(context: Context, draftDirectory: java.io.File, att: AttImage) {
    val name = att.splitSource?.name ?: att.name
    val mime = if (att.splitSource == null && att.mime.isNotBlank() && att.mime != "application/octet-stream") {
        att.mime
    } else {
        guessMimeByName(name)
    }
    val uri = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val localFile = att.localPath?.let { java.io.File(it).canonicalFile }
            when {
                localFile == null -> att.localUri?.let(Uri::parse)?.takeIf {
                    it.scheme == ContentResolver.SCHEME_CONTENT
                }
                localFile.parentFile == java.io.File(draftDirectory, "pending").canonicalFile && localFile.isFile ->
                    FileProvider.getUriForFile(context, context.packageName + ".camerafile", localFile, name)
                else -> null
            }
        }.getOrNull()
    }
    if (uri == null) {
        GravitToast.show("无法读取此附件")
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        clipData = ClipData.newRawUri(name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        GravitToast.show("没有可打开此文件的应用")
    } catch (_: SecurityException) {
        GravitToast.show("无法读取此附件")
    }
}

/** 下载/读取附件字节并交给系统查看器；失败保留提示，不阻塞聊天。 */
private suspend fun downloadAndOpen(context: android.content.Context, im: AttImage) {
    if (im.noOriginal) {
        GravitToast.show("历史附件无原件，不可下载：" + im.name, 2600)
        return
    }
    val safeName = im.name.ifBlank { "attachment" }.replace(Regex("""[/\:*?"<>|]"""), "_")
    val dir = java.io.File(context.cacheDir, "downloads").apply { mkdirs() }
    val out = java.io.File(dir, safeName)
    var err = "无本地副本或文件 ID"
    val bytes: ByteArray? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        var b = runCatching {
            if (!im.localUri.isNullOrBlank()) {
                context.contentResolver.openInputStream(Uri.parse(im.localUri))?.use { it.readBytes() }
            } else null
        }.getOrNull()
        if (b == null && !im.fileId.isNullOrBlank() && !cn.funthrive.gravbit.data.ByokStore.isByok) {
            when (val r = cn.funthrive.gravbit.net.Api.fileContent(im.fileId!!)) {
                is cn.funthrive.gravbit.net.Api.Result.Ok -> b = r.data.bytes
                is cn.funthrive.gravbit.net.Api.Result.Err -> {
                    err = r.message.ifBlank { r.code.ifBlank { "HTTP " + r.status } }
                    android.util.Log.d("GravbitAtt", "content fail status=${r.status} code=${r.code} msg=${r.message} id=${im.fileId}")
                }
            }
        }
        b?.also { runCatching { out.writeBytes(it) } }
    }
    if (bytes == null) {
        GravitToast.show("附件下载失败：" + err + "（" + im.name + "）", 2600)
        return
    }
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
        val uri = runCatching {
            FileProvider.getUriForFile(context, context.packageName + ".camerafile", out)
        }.getOrNull() ?: run {
            GravitToast.show("已保存到 " + out.absolutePath + "，可用其他应用打开", 2600)
            return@withContext
        }
        val mime = im.mime.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: guessMimeByName(im.name)
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            GravitToast.show("已保存到 " + out.absolutePath + "，可用其他应用打开", 2600)
        }
    }
}

/** 按目标边长采样解码本地 Uri，避免直接解原图导致 OOM。 */
internal fun decodeSampledUri(context: android.content.Context, uri: Uri, maxPx: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth > 0 && bounds.outHeight > 0 &&
        (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx)
    ) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    }?.let { PhotoPixels.upright(it, PhotoPixels.orientation(context, uri)) }
}

/** 本地 Uri 缩略图：按目标边长采样解码。 */
@Composable
private fun rememberUriThumb(uriStr: String?, maxPx: Int = 256): ImageBitmap? {
    val context = LocalContext.current
    val thumb = remember(context, uriStr, maxPx) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(context, uriStr, maxPx) {
        thumb.value = if (uriStr.isNullOrBlank()) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { decodeSampledUri(context, Uri.parse(uriStr), maxPx)?.asImageBitmap() }.getOrNull()
        }
    }
    return thumb.value
}

@Composable
private fun DraftImagePreview(uri: String, name: String, onDismiss: () -> Unit) {
    val strings = interfaceStrings()
    val context = LocalContext.current
    var loaded by remember(context, uri) { mutableStateOf<Result<ImageBitmap?>?>(null) }
    LaunchedEffect(context, uri) {
        loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { decodeSampledUri(context, Uri.parse(uri), 2048)?.asImageBitmap() }
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = strings.text(R.string.chat_close_image), tint = Color.White)
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val bitmap = loaded?.getOrNull()
                when {
                    bitmap != null -> Image(bitmap, strings.text(R.string.chat_image_preview), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    loaded == null -> CircularProgressIndicator(color = Color.White)
                    else -> Text(strings.text(R.string.chat_image_unavailable), color = Color.White)
                }
            }
        }
    }
}

private fun decodeSampledBytes(bytes: ByteArray, maxPx: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth > 0 && bounds.outHeight > 0 &&
        (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx)
    ) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        ?.let { PhotoPixels.upright(it, PhotoPixels.orientation(bytes)) }
}

internal fun attachmentThumbFile(context: android.content.Context, fileId: String): java.io.File {
    val dir = java.io.File(context.filesDir, "att_thumbs").apply { mkdirs() }
    val safe = fileId.replace(Regex("[^A-Za-z0-9._-]"), "_")
    return java.io.File(dir, safe + ".jpg")
}

/**
 * 已发送图片的缩略图：优先本地 Uri，并顺手把 320px JPEG 缓存到 filesDir/att_thumbs/<fileId>.jpg。
 * 重载/重启后没有 Uri 时读缓存；缓存被清或跨设备时退回圆角占位（上游无图片字节端点）。
 */
@Composable
private fun rememberSentThumb(fileId: String?, uriStr: String?, maxPx: Int = 320): ImageBitmap? {
    val context = LocalContext.current
    val thumb = remember(context, fileId, uriStr, maxPx) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(context, fileId, uriStr, maxPx) {
        thumb.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // 发送后 pending 原件会被清理：localUri 失效时必须继续走 file_id 缓存/下载，
            // 不能让单次解码异常吞掉整个回退链（否则气泡图片空白）。
            var bmp: android.graphics.Bitmap? = null
            if (!uriStr.isNullOrBlank()) {
                bmp = runCatching { decodeSampledUri(context, Uri.parse(uriStr), maxPx) }.getOrNull()
            }
            if (bmp == null && !fileId.isNullOrBlank()) {
                val f = attachmentThumbFile(context, fileId)
                bmp = if (f.exists()) {
                    runCatching { decodeSampledUri(context, Uri.fromFile(f), maxPx) }.getOrNull()
                } else if (cn.funthrive.gravbit.data.ByokStore.isByok) {
                    null
                } else {
                    when (val r = cn.funthrive.gravbit.net.Api.fileContent(fileId)) {
                        is cn.funthrive.gravbit.net.Api.Result.Ok -> decodeSampledBytes(r.data.bytes, maxPx)
                        is cn.funthrive.gravbit.net.Api.Result.Err -> {
                            android.util.Log.d(
                                "GravbitAtt",
                                "sent thumb fail id=$fileId status=${r.status} code=${r.code}",
                            )
                            null
                        }
                    }
                }
                if (bmp != null) {
                    runCatching {
                        f.outputStream().use {
                            bmp!!.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it)
                        }
                    }
                }
            } else if (bmp != null && !fileId.isNullOrBlank()) {
                runCatching {
                    attachmentThumbFile(context, fileId).outputStream().use {
                        bmp!!.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it)
                    }
                }
            }
            bmp?.asImageBitmap()
        }
    }
    return thumb.value
}

/** 待发送附件：图片=圆角缩略图，文件=圆角文件卡，右上角红底 X 移除。 */

/** #237：附件类型瓦片种类（自绘字母/符号，不用官方商标原图）。 */
private enum class AttTileKind { WORD, EXCEL, PPT, PDF, MD, TXT, IMAGE, OTHER }

private fun attTileKindOf(name: String, mime: String): AttTileKind {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        ext == "doc" || ext == "docx" || mime.contains("msword") || mime.contains("wordprocessingml") -> AttTileKind.WORD
        ext == "xls" || ext == "xlsx" || mime.contains("msexcel") || mime.contains("spreadsheetml") -> AttTileKind.EXCEL
        ext == "ppt" || ext == "pptx" || mime.contains("mspowerpoint") || mime.contains("presentationml") -> AttTileKind.PPT
        ext == "pdf" || mime == "application/pdf" -> AttTileKind.PDF
        ext == "md" || ext == "markdown" -> AttTileKind.MD
        ext == "txt" || mime.startsWith("text/") -> AttTileKind.TXT
        else -> AttTileKind.OTHER
    }
}

/** #237：类型瓦片——彩色圆角底 + 自绘字母/符号（W/X/P/PDF/M↓/文本线/灰瓦）。 */
@Composable
private fun AttTypeTile(kind: AttTileKind, size: androidx.compose.ui.unit.Dp = 44.dp, uploading: Boolean = false) {
    val bg = when (kind) {
        AttTileKind.WORD -> Color(0xFF2B579A)
        AttTileKind.EXCEL -> Color(0xFF217346)
        AttTileKind.PPT -> Color(0xFFC43E1C)
        AttTileKind.PDF -> Color(0xFFD93025)
        AttTileKind.MD -> Color(0xFF4A5568)
        AttTileKind.TXT -> Color(0xFF64748B)
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
    }
    val fg = if (kind == AttTileKind.OTHER) MaterialTheme.colorScheme.onSurfaceVariant else Color.White
    Box(
        Modifier
            .size(size)
            .clip(SafeRoundedShape(10.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        when (kind) {
            AttTileKind.PDF -> Text(
                "PDF",
                color = fg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            AttTileKind.TXT -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(0.9f, 0.65f, 0.8f).forEach { w ->
                    Box(
                        Modifier
                            .width((size.value * w).dp)
                            .height(2.dp)
                            .clip(SafeRoundedShape(1.dp))
                            .background(fg.copy(alpha = 0.9f)),
                    )
                }
            }
            else -> Text(
                when (kind) {
                    AttTileKind.WORD -> "W"
                    AttTileKind.EXCEL -> "X"
                    AttTileKind.PPT -> "P"
                    AttTileKind.MD -> "M↓"
                    else -> ""
                },
                color = fg,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (uploading) {
            // #237-4：图标位叠加转圈动画
            Box(
                Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun PendingAttachmentTile(
    att: AttImage,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onRetry: () -> Unit = {},
    onCancel: () -> Unit = {},
) {
    val strings = interfaceStrings()
    @Suppress("UNUSED_VARIABLE") val revTick = att.rev.intValue
    val isImage = att.isImage || att.mime.startsWith("image/")
    val bmp = if (isImage) rememberUriThumb(att.localUri, maxPx = 256) else null
    val shape = SafeRoundedShape(14.dp)
    val failed = att.state == "failed"
    val uploading = att.state == "uploading"
    val docUploading = !isImage && uploading
    val progressPct = if (att.progressTotal > 0L) {
        ((att.progressBytes * 100L) / att.progressTotal).toInt().coerceIn(0, 100)
    } else 0
    val name = att.splitSource?.name ?: att.name
    val sizeText = attachmentSizeLabel(att)
    val failureText = if (failed) {
        if (cn.funthrive.gravbit.data.ByokStore.isByok) {
            cn.funthrive.gravbit.data.byokAttachmentFailureLabel(att.errorCode, interfaceIsEnglish())
        } else shortFailureText(att.errorCode, att.error, att.splitMode)
    } else ""
    Box(Modifier.width(if (isImage) 74.dp else 182.dp)) {
        Surface(
            shape = shape,
            color = cn.funthrive.gravbit.ui.theme.gravbitRowBg(),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (failed) Modifier.border(1.5.dp, MaterialTheme.colorScheme.error, shape) else Modifier)
                .clickable(onClickLabel = if (isImage) strings.text(R.string.chat_expand_image) else strings.text(R.string.chat_open_file), onClick = onOpen),
        ) {
            if (isImage) {
                Box(Modifier.requiredSize(74.dp)) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = att.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            cn.funthrive.gravbit.ui.icons.IconLine.IcPhoto(
                                Modifier.size(26.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                    if (failed) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.18f)),
                        )
                    }
                }
            } else {
                // #237：专用类型瓦片 + 单行大名称 + 常显大小 + 上传中确定性进度条
                Column(
                    Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                        .padding(9.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AttTypeTile(
                            kind = attTileKindOf(name, att.mime),
                            size = 40.dp,
                            uploading = docUploading,
                        )
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                name,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                buildString {
                                    append(sizeText)
                                    if (att.localOnly) append(" · 仅存储")
                                },
                                fontSize = 10.sp,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    if (docUploading) {
                        // #237-4：确定性进度条 + 右侧实时百分比·总大小
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (att.splitOptimizing) {
                                Text(
                                    strings.text(R.string.chat_large_attachment_optimizing),
                                    modifier = Modifier.weight(1f),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(SafeRoundedShape(2.dp)),
                                ) {
                                    LinearProgressIndicator(
                                        progress = { progressPct / 100f },
                                        modifier = Modifier.fillMaxSize(),
                                        trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f),
                                    )
                                }
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "$progressPct% · $sizeText",
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(7.dp))
                            // #277：上传/拆分中可取消（取消即清理临时文件、tile 回可重试态）
                            Text(
                                strings.text(R.string.ui_cancel),
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onCancel() }
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
        if (failed) {
            Text(
                "$failureText · 重试",
                color = MaterialTheme.colorScheme.error,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(cn.funthrive.gravbit.ui.theme.gravbitRowBg(), RoundedCornerShape(5.dp))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 5.dp, vertical = 3.dp),
            )
        } else if (isImage && uploading) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .clip(SafeRoundedShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(10.dp),
                        strokeWidth = 1.4.dp,
                        color = Color.White,
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(strings.text(R.string.chat_uploading), color = Color.White, fontSize = 9.sp)
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 3.dp, y = (-3).dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(0xFFE5484D))
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = strings.text(R.string.chat_remove_attachment),
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** 已发送消息里的图片：同样用圆角缩略图；重载后没有本地 Uri 时显示圆角占位。 */
@Composable
private fun SentAttachmentTile(im: AttImage, onOpen: () -> Unit) {
    val isImage = im.isImage || im.mime.startsWith("image/")
    // 历史 FILE 元数据没有原件：即使 is_image=true 也按文件卡显示名称/大小，点击只提示不可下载。
    val docCard = !isImage || im.noOriginal
    val bmp = if (docCard) null else rememberSentThumb(im.fileId, im.localUri, maxPx = 320)
    val shape = SafeRoundedShape(12.dp)
    Surface(
        shape = shape,
        color = cn.funthrive.gravbit.ui.theme.gravbitRowBg(),
        modifier = Modifier
            .size(if (docCard) 182.dp else 72.dp, 72.dp)
            .clickable(onClick = onOpen),
    ) {
        if (!docCard) {
            if (bmp != null) {
                Box(Modifier.requiredSize(72.dp)) {
                    Image(
                        bitmap = bmp,
                        contentDescription = im.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcPhoto(
                        Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    )
                }
            }
        } else {
            Row(
                Modifier.fillMaxSize().padding(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isImage) {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcPhoto(
                        Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(
                        Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        im.splitSource?.name ?: im.name,
                        fontSize = 10.sp,
                        maxLines = 2,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        attachmentSizeLabel(im) + when {
                            im.localOnly -> " · 仅存储，模型不解析"
                            im.noOriginal -> " · 历史附件·无原件"
                            else -> ""
                        },
                        fontSize = 8.sp,
                        maxLines = 2,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
        }
    }
}

/** composer 右侧圆钮：未选中=描边透明底，选中/发送=实心 primary。 */
/* ── 输入区：思考/搜索 chips + 文本框 + 发送/停止 ── */

private const val COMPOSER_ATTACHMENT_LIMIT = 50

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Composer(owner: String, sessionId: String?) {
    if (localHistoryOnly) {
        OutlinedButton(
            onClick = { Session.navigate(Screen.ByokSetup) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(if (interfaceIsEnglish()) "Add an API key to chat" else "添加 API Key 开始对话")
        }
        return
    }
    val strings = interfaceStrings()
    val english = interfaceIsEnglish()
    val draft = remember { cn.funthrive.gravbit.data.ComposerStore.open(owner, sessionId) }
    val debugPrefill = remember { ComposerPrefill.take() }
    var text by draft.text
    val streaming = AppChat.streamingId != null
    var showSrcSheet by remember { mutableStateOf(false) }
    var cameraOpen by remember { mutableStateOf(false) }
    LaunchedEffect(showSrcSheet, cameraOpen) {
        if (showSrcSheet || cameraOpen) BlockSelectState.close()
    }
    BackLayer("attachSheet", 40) {
        if (showSrcSheet) { showSrcSheet = false; true } else false
    }
    BackLayer("camera", 30) {
        if (cameraOpen) { cameraOpen = false; true } else false
    }
    // —— 附件（M5.1/#109）：选择→落私有 pending 原件→ImagePrep/Files API→就绪随消息发送；
    val pending = draft.attachments
    val uploadSem = cn.funthrive.gravbit.data.ComposerStore.uploadSlots
    val ctxA = LocalContext.current
    val attachmentViewerScope = rememberCoroutineScope()
    var previewImageId by rememberSaveable(owner, sessionId) { mutableStateOf<String?>(null) }
    pending.firstOrNull { it.id == previewImageId }?.let { image ->
        @Suppress("UNUSED_VARIABLE") val revision = image.rev.intValue
        image.localUri?.let { uri ->
            DraftImagePreview(uri, image.name, onDismiss = { previewImageId = null })
        }
    }

    fun persistComposer() {
        draft.scope.launch { cn.funthrive.gravbit.data.ComposerStore.save(draft) }
    }
    DisposableEffect(draft) {
        onDispose { persistComposer() }
    }

    /** 上传结果保留各分片的 Files API ID，卡片仍按所选文档展示。 */
    fun attachSplitParts(original: AttImage, result: Api.SplitResult) {
        val at = pending.indexOf(original)
        if (at < 0 || original.state != "uploading") return
        val source = SplitSource(original.id, original.name, original.sizeBytes, canOpenParts = false)
        pending.remove(original)
        val parts = result.parts.mapIndexed { i, p ->
            AttImage(
                id = java.util.UUID.randomUUID().toString().replace("-", ""),
                name = p.filename.ifBlank { original.name + " · 第" + (i + 1) + "片" },
                sizeBytes = p.sizeBytes.toInt(),
                mime = splitPartMime(p.filename, original.mime),
                isImage = false,
                localOnly = false,
                localPath = original.localPath.takeIf { i == 0 },
                fileId = p.fileId,
                fileIds = mutableListOf(p.fileId),
                slices = 1,
                state = "ready",
                splitSource = source,
            )
        }
        pending.addAll(at.coerceAtMost(pending.size), parts)
        original.progressBytes = 0L
        original.progressTotal = 0L
        persistComposer()
        android.util.Log.d(
            "GravbitAtt",
            "split parts attached count=" + result.count + " job=" + result.jobId,
        )
    }

    fun attachLocalSplitParts(
        original: AttImage,
        parts: List<java.io.File>,
        names: List<String>,
        ids: List<String>,
        canOpenParts: Boolean,
    ) {
        val at = pending.indexOf(original)
        if (at < 0 || original.state != "uploading") return
        val source = SplitSource(original.id, original.name, original.sizeBytes, canOpenParts)
        pending.remove(original)
        val tiles = parts.mapIndexed { i, f ->
            val fid = ids[i]
            AttImage(
                id = java.util.UUID.randomUUID().toString().replace("-", ""),
                name = names[i],
                sizeBytes = f.length().toInt(),
                mime = "application/pdf",
                isImage = false,
                localOnly = false,
                localPath = original.localPath.takeIf { i == 0 },
                fileId = fid,
                fileIds = mutableListOf(fid),
                slices = 1,
                state = "ready",
                splitSource = source,
            )
        }
        pending.addAll(at.coerceAtMost(pending.size), tiles)
        original.progressBytes = 0L
        original.progressTotal = 0L
        persistComposer()
        android.util.Log.d("GravbitAtt", "local split parts attached count=" + tiles.size)
    }

    suspend fun uploadOne(att: AttImage) {
        val uploadContext = kotlinx.coroutines.currentCoroutineContext()
        val job = uploadContext.job
        val inFlight = draft.inFlight
        while (true) {
            val previous = inFlight.putIfAbsent(att.id, job) ?: break
            if (!previous.isCancelled) return
            // A cancelled request may still be waiting for its HTTP response.
            previous.join()
        }
        var hasUploadSlot = false
        try {
            uploadSem.acquire()
            hasUploadSlot = true
            uploadContext.ensureActive()
            att.state = "uploading"
            att.error = ""
            att.errorCode = ""
            att.splitMode = false
            att.splitOptimizing = false
            att.progressBytes = 0L
            att.progressTotal = 0L
            att.rev.intValue += 1
            persistComposer()
            val path = att.localPath
            if (path.isNullOrBlank() || !java.io.File(path).exists()) {
                throw IllegalStateException(strings.text(R.string.chat_missing_attachment))
            }
            val source = java.io.File(path)
            val declaredBytes = source.length()
            val (directLimit, splitLimit) = activeUploadLimits()
            if (declaredBytes > splitLimit) {
                att.state = "failed"
                att.error = uploadLimitMessage(splitLimit)
                att.errorCode = "FILE_TOO_LARGE"
                att.sizeBytes = declaredBytes.toInt()
                if (owner != "byok") android.util.Log.d(
                    "GravbitFiles",
                    "precheck reject name=${att.name} bytes=$declaredBytes limit=$splitLimit status=local_precheck",
                )
                return
            }
            if (DebugFaults.failUpload) throw IllegalStateException("debug forced upload failure")
            if (declaredBytes > directLimit) {
                att.sizeBytes = declaredBytes.toInt()
                // #277：PDF 本地分片。平台模式=设备门控通过才走本地、失败自动回退下方 gate 拆分；
                // BYOK 模式=无云可用，PDF 强制本地拆（失败明确提示不回退），非 PDF 大文件明确提示。
                val byokMode = cn.funthrive.gravbit.data.ByokStore.isByok && !localHistoryOnly
                val localEligible = if (byokMode) {
                    cn.funthrive.gravbit.chat.LocalPdfSplit.eligibleByok(ctxA, source)
                } else {
                    cn.funthrive.gravbit.chat.LocalPdfSplit.eligible(ctxA, source)
                }
                if (byokMode && !cn.funthrive.gravbit.chat.LocalPdfSplit.eligibleByok(ctxA, source)) {
                    throw IllegalStateException(strings.text(R.string.chat_byok_split_limit))
                }
                if (localEligible) {
                    att.state = "uploading"
                    att.error = ""
                    att.errorCode = ""
                    att.splitMode = true
                    att.splitOptimizing = true
                    att.progressBytes = 0L
                    att.progressTotal = declaredBytes
                    att.rev.intValue += 1
                    persistComposer()
                    val t0 = System.currentTimeMillis()
                    val localSplit = cn.funthrive.gravbit.chat.LocalPdfSplit.split(ctxA, source)
                    localSplit?.use { split ->
                        uploadContext.ensureActive()
                        val localParts = split.files
                        val names = localParts.indices.map { i ->
                            if (localParts.size == 1) att.name
                            else att.name.substringBeforeLast('.') + " · 第" + (i + 1) + "片.pdf"
                        }
                        att.splitOptimizing = false
                        att.progressBytes = 0L
                        att.progressTotal = localParts.sumOf { it.length() }
                        att.rev.intValue += 1
                        val ids = ArrayList<String>()
                        var uploaded = 0L
                        for ((i, pf) in localParts.withIndex()) {
                            // #278：取消后不继续上传，原件保留以便重试。
                            uploadContext.ensureActive()
                            var lastTick = 0L
                            val r = Api.uploadDocumentFile(
                                pf,
                                names[i],
                                "application/pdf",
                                documentPurpose("pdf"),
                                onProgress = onProgress@{ sent ->
                                    if (!uploadContext.isActive) return@onProgress
                                    att.progressBytes = uploaded + sent
                                    val now = System.currentTimeMillis()
                                    if (now - lastTick >= 300L) {
                                        lastTick = now
                                        att.rev.intValue += 1
                                    }
                                },
                                onUploadComplete = {
                                    if (i == localParts.lastIndex && uploadContext.isActive) {
                                        att.splitOptimizing = true
                                        att.rev.intValue += 1
                                    }
                                },
                            )
                            uploadContext.ensureActive()
                            when (r) {
                                is Api.Result.Ok -> {
                                    ids.add(r.data)
                                    uploaded += pf.length()
                                }
                                is Api.Result.Err -> {
                                    att.errorCode = r.code
                                    throw IllegalStateException(r.message.ifBlank { strings.text(R.string.chat_attachment_upload_failed) })
                                }
                            }
                        }
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            attachLocalSplitParts(att, localParts, names, ids, canOpenParts = !byokMode)
                        }
                        android.util.Log.d(
                            "GravbitSplit",
                            "local path ok parts=" + ids.size + " ms=" + (System.currentTimeMillis() - t0),
                        )
                        return
                    }
                    att.splitOptimizing = false
                    if (byokMode) {
                        // BYOK 无云拆：本地失败只能明确提示（不静默回退到不可用的云拆）
                        throw IllegalStateException(strings.text(R.string.chat_split_failed))
                    }
                    // #277 派工 4：平台模式本地拆失败回退云拆，非阻塞提示不打断
                    GravitToast.show(strings.text(R.string.chat_split_use_hosted), 2200)
                    android.util.Log.d("GravbitSplit", "local split unavailable -> fallback gate name=" + att.name)
                }
                // #259：本地限流预检——滚动 1h 窗口内已发起 5 次 → 秒拒不发请求（不发白传）
                if (cn.funthrive.gravbit.net.SplitRateLimiter.gate.blocked()) {
                    att.state = "failed"
                    att.error = strings.text(R.string.chat_rate_short)
                    att.errorCode = "RATE_LIMITED"
                    att.rev.intValue += 1
                    persistComposer()
                    android.util.Log.d(
                        "GravbitSplit",
                        "precheck reject name=" + att.name + " window=" +
                            cn.funthrive.gravbit.net.SplitRateLimiter.gate.size() + " status=local_rate",
                    )
                    return
                }
                // #180：大文件走 /files/split，流式上传；进度只驱动 UI，不预扣费。
                cn.funthrive.gravbit.net.SplitRateLimiter.gate.record()
                att.state = "uploading"
                att.error = ""
                att.errorCode = ""
                att.splitMode = true
                att.progressBytes = 0L
                att.progressTotal = declaredBytes
                att.rev.intValue += 1
                persistComposer()
                var lastProgressTick = 0L
                uploadContext.ensureActive()
                val r0 = Api.splitFile(
                    source, att.name, att.mime,
                    onProgress = onProgress@{ sent ->
                        if (!uploadContext.isActive) return@onProgress
                        att.progressBytes = sent
                        val now = System.currentTimeMillis()
                        if (now - lastProgressTick >= 300L || sent >= declaredBytes) {
                            lastProgressTick = now
                            att.rev.intValue += 1
                        }
                    },
                    // #259：网络类失败自动重试一次——重试期间保持 uploading 态，进度条归零重走
                    onRetry = onRetry@{ n ->
                        if (!uploadContext.isActive) return@onRetry
                        att.splitOptimizing = false
                        att.progressBytes = 0L
                        att.rev.intValue += 1
                        android.util.Log.d("GravbitSplit", "network retry attempt=" + n + " name=" + att.name)
                    },
                    onUploadComplete = {
                        if (uploadContext.isActive) {
                            att.splitOptimizing = true
                            att.rev.intValue += 1
                        }
                    },
                )
                // #278：取消语义——阻塞上传返回后检查 job 取消：取消则不挂片，原始附件保持未拆态可重试
                uploadContext.ensureActive()
                val r = r0
                when (r) {
                    is Api.Result.Ok -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        attachSplitParts(att, r.data)
                    }
                    is Api.Result.Err -> {
                        att.errorCode = r.code
                        if (owner != "byok") android.util.Log.d(
                            "GravbitFiles",
                            "split fail name=${att.name} bytes=$declaredBytes status=${r.status} code=${r.code}",
                        )
                        throw IllegalStateException(splitErrorText(r.code, r.message, r.status))
                    }
                }
                return
            }
            if (att.isImage) {
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    source.readBytes()
                }
                if (bytes.size > directLimit) {
                    att.state = "failed"
                    val message = uploadLimitMessage(directLimit)
                    att.error = message
                    GravitToast.show(message, 3200)
                    if (owner != "byok") android.util.Log.d(
                        "GravbitFiles",
                        "precheck reject-after-read name=${att.name} bytes=${bytes.size} limit=$directLimit status=local_precheck",
                    )
                    return
                }
                val batch = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ImagePrep.prepareBatchBytes(bytes, pending.size)
                }
                att.slices = batch.size
                att.sizeBytes = batch.sumOf { it.bytes.size }
                att.mime = batch.first().mime
                val ids = ArrayList<String>()
                var err: String? = null
                uploadContext.ensureActive()
                val result = cn.funthrive.gravbit.chat.ImageUploader.uploadBatch(batch, att.name)
                uploadContext.ensureActive()
                when (val r = result) {
                    is Api.Result.Ok -> ids.addAll(r.data)
                    is Api.Result.Err -> {
                        err = r.message.ifBlank { r.code }
                        att.errorCode = r.code
                        if (owner != "byok") android.util.Log.d(
                            "GravbitFiles",
                            "upload image fail name=${att.name} bytes=${bytes.size} status=${r.status} code=${r.code}",
                        )
                    }
                }
                if (err != null) throw IllegalStateException(err)
                att.fileIds = ids
                att.fileId = ids.firstOrNull()
                att.state = "ready"
                if (batch.size > 20) GravitToast.show("长图已切为 " + batch.size + " 片，消耗较多额度", 2200)
            } else {
                att.sizeBytes = declaredBytes.toInt()
                att.splitMode = false
                att.progressBytes = 0L
                att.progressTotal = declaredBytes
                att.rev.intValue += 1
                persistComposer()
                var lastDocTick = 0L
                val onDocProgress: (Long) -> Unit = { sent ->
                    if (uploadContext.isActive) {
                        att.progressBytes = sent
                        val now = System.currentTimeMillis()
                        if (now - lastDocTick >= 300L || sent >= declaredBytes) {
                            lastDocTick = now
                            att.rev.intValue += 1
                        }
                    }
                }
                val ext = att.name.substringAfterLast('.', "").lowercase()
                val localOnly = ext.isBlank() || ext == "zip" ||
                    att.mime == "application/zip" || att.mime == "application/x-zip-compressed"
                att.localOnly = localOnly
                uploadContext.ensureActive()
                val r = if (localOnly) {
                    Api.uploadLocalOnlyFile(source, att.name, att.mime, onDocProgress)
                } else {
                    Api.uploadDocumentFile(source, att.name, att.mime, documentPurpose(ext), onDocProgress)
                }
                uploadContext.ensureActive()
                when (r) {
                    is Api.Result.Ok -> {
                        att.progressBytes = declaredBytes
                        att.fileId = r.data
                        att.fileIds = mutableListOf(r.data)
                        att.slices = 1
                        att.state = "ready"
                        if (localOnly) GravitToast.show("已添加 " + att.name + "（仅存储，模型不解析）", 2000)
                    }
                    is Api.Result.Err -> {
                        att.errorCode = r.code
                        if (owner != "byok") android.util.Log.d(
                            "GravbitFiles",
                            "upload document fail name=${att.name} bytes=$declaredBytes status=${r.status} code=${r.code}",
                        )
                        throw IllegalStateException(r.message.ifBlank { strings.text(R.string.chat_attachment_upload_failed) })
                    }
                }
            }
            // #113：失败时原文已放回输入框；自动重试成功后若用户未改动，清空恢复的原文，避免重复发送。
            if (att.fromLongText) {
                val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { java.io.File(path).readText() }.getOrNull()
                }
                val cur = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { text }
                if (raw != null && cur == raw) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { text = "" }
                    android.util.Log.d("GravbitAtt", "longtext retry success cleared restored text")
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            // #277：用户取消/页面销毁——状态由 cancelUpload 设置，临时文件由上游清理
            throw ce
        } catch (e: Exception) {
            uploadContext.ensureActive()
            att.state = "failed"
            att.error = if (owner == "byok") "Could not prepare the attachment. / 无法处理附件。" else e.message ?: strings.text(R.string.chat_attachment_upload_failed)
            att.progressBytes = 0L
            att.progressTotal = 0L
            if (owner != "byok") android.util.Log.d(
                "GravbitFiles",
                "upload failed name=${att.name} bytes=${att.sizeBytes} status=local err=${att.error}",
            )
            if (att.fromLongText) {
                val raw = runCatching { att.localPath?.let { java.io.File(it).readText() } }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { text = raw }
                    GravitToast.show(strings.text(R.string.chat_input_restored), 3000)
                }
            }
        } finally {
            att.splitOptimizing = false
            if (hasUploadSlot) uploadSem.release()
            inFlight.remove(att.id, job)
            att.rev.intValue += 1
            persistComposer()
        }
    }

    /** #180：失败卡点击重试（含拆分失败）；无原件则提示重新选择。 */
    // #277：上传/拆分任务句柄（可取消）；取消后 tile 回 failed 态可点卡重试
    val uploadJobs = draft.uploadJobs
    fun launchUpload(att: AttImage, upload: suspend () -> Unit) {
        if (uploadJobs[att.id]?.isActive == true) return
        val job = draft.scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { upload() }
        uploadJobs[att.id] = job
        job.invokeOnCompletion { uploadJobs.remove(att.id, job) }
        job.start()
    }
    fun cancelUpload(att: AttImage) {
        uploadJobs[att.id]?.cancel()
        att.state = "failed"
        att.error = strings.text(R.string.chat_cancelled)
        att.errorCode = "CANCELLED"
        att.splitOptimizing = false
        att.progressBytes = 0L
        att.progressTotal = 0L
        att.rev.intValue += 1
        persistComposer()
        if (owner != "byok") android.util.Log.d("GravbitFiles", "upload cancelled name=" + att.name)
    }

    fun retryPending(att: AttImage) {
        if (att.state != "failed") return
        val path = att.localPath
        if (path.isNullOrBlank() || !java.io.File(path).exists()) {
            GravitToast.show(strings.text(R.string.chat_missing_attachment), 2600)
            return
        }
        att.state = "uploading"
        att.error = ""
        att.errorCode = ""
        att.splitOptimizing = false
        att.progressBytes = 0L
        att.progressTotal = 0L
        att.rev.intValue += 1
        persistComposer()
        launchUpload(att) { uploadOne(att) }
    }

    // 恢复：ready 直接显示；uploading/failed 且有原件则自动重试；无原件明确失败。
    androidx.compose.runtime.LaunchedEffect(draft) {
        for (att in pending.toList()) {
            if (att.state == "ready") continue
            if (uploadJobs[att.id]?.isActive == true) continue
            if (owner == "byok") {
                val exists = att.localPath?.let { java.io.File(it).isFile } == true
                when (cn.funthrive.gravbit.data.restoredByokAttachment(att.state, false, exists)) {
                    cn.funthrive.gravbit.data.AttachmentOnMount.KEEP -> Unit
                    cn.funthrive.gravbit.data.AttachmentOnMount.MISSING_ORIGINAL -> {
                        att.state = "failed"
                        att.errorCode = "BYOK_LOCAL_COPY_MISSING"
                        att.error = if (english) "Original file missing. Remove it and choose the file again." else "原件已丢失，请移除后重新选择"
                        att.rev.intValue += 1
                    }
                    cn.funthrive.gravbit.data.AttachmentOnMount.AWAIT_MANUAL_RETRY -> {
                        att.state = "failed"
                        att.errorCode = "BYOK_MANUAL_RETRY"
                        att.error = if (english) "Previous upload interrupted. Tap Retry to upload." else "上次上传已中断，请点重试后上传。"
                        att.rev.intValue += 1
                    }
                }
                continue
            }
            if (att.localPath != null && java.io.File(att.localPath!!).exists()) {
                if (att.localUri.isNullOrBlank()) att.localUri = Uri.fromFile(java.io.File(att.localPath!!)).toString()
                launchUpload(att) { uploadOne(att) }
            } else {
                att.state = "failed"
                att.error = strings.text(R.string.chat_missing_attachment)
                att.rev.intValue += 1
            }
        }
        persistComposer()
    }
    androidx.compose.runtime.LaunchedEffect(text) {
        kotlinx.coroutines.delay(280)
        persistComposer()
    }

    fun removePending(parts: List<AttImage>) {
        parts.forEach { att ->
            uploadJobs[att.id]?.cancel()
            cn.funthrive.gravbit.data.ComposerStore.deleteLocal(att.localPath)
        }
        pending.removeAll(parts)
        persistComposer()
    }

    /** #113：>20k 输入/粘贴转 text/plain 附件，清空输入；失败时原文放回输入框。 */
    fun convertLongText(raw: String) {
        val t0 = System.currentTimeMillis()
        if (pending.size >= COMPOSER_ATTACHMENT_LIMIT) {
            GravitToast.show(strings.text(R.string.chat_attachment_limit, COMPOSER_ATTACHMENT_LIMIT))
            return
        }
        val id = java.util.UUID.randomUUID().toString().replace("-", "")
        val name = "长文本-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".txt"
        val file = java.io.File(cn.funthrive.gravbit.data.ComposerStore.pendingDir(draft), id + ".txt")
        val bytes = raw.toByteArray(Charsets.UTF_8)
        runCatching { file.writeBytes(bytes) }.onFailure {
            GravitToast.show(strings.text(R.string.chat_long_text_kept), 2600); return
        }
        val att = AttImage(
            id = id, name = name, sizeBytes = bytes.size, mime = "text/plain",
            isImage = false, localUri = Uri.fromFile(file).toString(),
            localPath = file.absolutePath, slices = 1, state = "uploading",
            fromLongText = true,
        )
        text = ""
        pending.add(att)
        persistComposer()
        GravitToast.show("超长文本已转为 txt 附件（" + raw.length + " 字）", 2600)
        android.util.Log.d("GravbitAtt", "convertLongText chars=" + raw.length + " bytes=" + bytes.size + " ms=" + (System.currentTimeMillis() - t0))
        launchUpload(att) { uploadOne(att) }
    }

    // debug-only：prefill >20k 走与粘贴相同的 convertLongText（release 不注入 prefill）。
    androidx.compose.runtime.LaunchedEffect(debugPrefill) {
        val p = debugPrefill
        if (p != null) {
            if (p.length > 20_000) convertLongText(p) else text = p
        }
    }

    // #180：>49MiB 大文件自动流式拆分，不弹确认；失败只显示短错误。
    // 通用附件：图片走 ImagePrep；文档上传 Files API purpose；zip/无后缀走 local-only。
    val handlePicked: (Uri?, Boolean) -> Unit = { uri, fromDocPicker ->
        BlockSelectState.close()
        if (uri != null && pending.size < COMPOSER_ATTACHMENT_LIMIT) {
            val id = java.util.UUID.randomUUID().toString().replace("-", "")
            val att = AttImage(
                id = id,
                name = uri.lastPathSegment?.substringAfterLast('/') ?: (if (fromDocPicker) "file" else "image"),
                sizeBytes = 0,
                mime = if (fromDocPicker) "application/octet-stream" else "image/jpeg",
                isImage = !fromDocPicker,
                localUri = uri.toString(),
            )
            pending.add(att)
            persistComposer()
            launchUpload(att) {
                var imported: java.io.File? = null
                try {
                    val meta = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        queryPickedMeta(ctxA, uri, att.name)
                    }
                    att.name = meta.name
                    att.sizeBytes = meta.size
                    att.mime = meta.mime
                    att.isImage = meta.mime.startsWith("image/")
                    val bytes = meta.size.toLong()
                    val splitLimit = activeUploadLimits().split
                    if (bytes > splitLimit) {
                        att.state = "failed"
                        att.error = uploadLimitMessage(splitLimit)
                        att.errorCode = "FILE_TOO_LARGE"
                        att.rev.intValue += 1
                        persistComposer()
                        if (owner != "byok") android.util.Log.d(
                            "GravbitFiles",
                            "precheck reject name=${att.name} bytes=$bytes limit=$splitLimit status=local_precheck",
                        )
                        return@launchUpload
                    }
                    val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        cn.funthrive.gravbit.data.ComposerStore.import(draft, ctxA, uri, id, att.name).also { imported = it }
                    }
                    att.localPath = file.absolutePath
                    att.localUri = Uri.fromFile(file).toString()
                    att.sizeBytes = file.length().toInt()
                    att.rev.intValue += 1
                    persistComposer()
                    uploadOne(att)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    if (att.localPath == null) imported?.delete()
                    throw e
                } catch (e: Exception) {
                    att.state = "failed"
                    att.error = if (owner == "byok") "Could not prepare the attachment. / 无法处理附件。" else e.message ?: strings.text(R.string.chat_attachment_read_failed)
                    att.rev.intValue += 1
                    persistComposer()
                }
            }
        }
    }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { handlePicked(it, false) }
    val docPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { handlePicked(it, true) }
    // R49（#055）：内嵌 CameraX；权限通过后就地展开面板，不再拉起系统相机
    val cameraFeatures = remember(ctxA) {
        val pm = ctxA.packageManager
        IntegratedCameraFeatures(
            back = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA),
            front = pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_FRONT),
        )
    }
    val cameraDirection = cameraFeatures.preferred
    val camPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && (owner != "byok" || cameraDirection != null)) {
            cameraOpen = true
        } else {
            GravitToast.show(if (owner == "byok")
                byokOptionalPermissionText(camera = true, english = english)
                else strings.text(R.string.chat_camera_required))
        }
    }
    fun launchCamera() {
        if (owner == "byok" && cameraDirection == null) {
            GravitToast.show(byokCameraUnavailable(english))
            return
        }
        BlockSelectState.close()
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            ctxA, android.Manifest.permission.CAMERA
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            cameraOpen = true
        } else {
            camPermLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }
    val keyboardC = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(cameraOpen) {
        if (cameraOpen) BlockSelectState.close()
        if (cameraOpen) keyboardC?.hide()
    }

    // —— 语音输入：麦克风入口 → 按住说话 → 本机 SpeechRecognizer 转文字 ——
    var voiceMode by rememberSaveable { mutableStateOf(false) }
    val incomingShare = IncomingShares.next
    LaunchedEffect(incomingShare, Session.screen) {
        if (incomingShare == null || Session.screen != Screen.Home || sessionId != null ||
            owner == "guest" || owner != AppChat.accountScope || AppChat.activeId != null ||
            !IncomingShares.take(incomingShare)
        ) return@LaunchedEffect

        showSrcSheet = false
        cameraOpen = false
        voiceMode = false
        val available = (COMPOSER_ATTACHMENT_LIMIT - pending.size).coerceAtLeast(0)
        incomingShare.files.take(available).forEach { handlePicked(it, true) }
        if (incomingShare.text.isNotBlank()) {
            text = if (text.isBlank()) incomingShare.text else "$text\n${incomingShare.text}"
            if (text.length > 20_000) convertLongText(text)
            persistComposer()
        }
        when {
            incomingShare.files.size > available -> GravitToast.show(strings.text(R.string.chat_too_many_attachments, COMPOSER_ATTACHMENT_LIMIT))
            incomingShare.unreadableFiles -> GravitToast.show(strings.text(R.string.chat_share_unreadable))
            incomingShare.text.isBlank() && incomingShare.files.isEmpty() -> GravitToast.show(strings.text(R.string.chat_share_nothing))
        }
    }
    var listening by remember { mutableStateOf(false) }
    var readyForSpeech by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var voicePartial by remember { mutableStateOf("") }
    var voiceHint by remember { mutableStateOf("") }
    val inputFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val micPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            GravitToast.show(if (owner == "byok" && english) "Microphone allowed. Hold to speak again." else "麦克风权限已授予，请再次按住说话")
        } else {
            if (owner == "byok") voiceMode = false
            GravitToast.show(if (owner == "byok")
                byokOptionalPermissionText(camera = false, english = english)
                else strings.text(R.string.chat_microphone_required))
        }
    }
    fun createSpeech() = runCatching {
            val sr = android.speech.SpeechRecognizer.createSpeechRecognizer(ctxA)
            sr.setRecognitionListener(object : android.speech.RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) {
                        readyForSpeech = true
                        if (!holding) {
                            voiceHint = strings.text(R.string.chat_speech_recognizing)
                            runCatching { sr.stopListening() }
                        } else {
                            voiceHint = strings.text(R.string.chat_speech_speak)
                        }
                    }
                    override fun onBeginningOfSpeech() {
                        readyForSpeech = true
                        if (!holding) {
                            runCatching { sr.stopListening() }
                        } else {
                            voiceHint = strings.text(R.string.chat_speech_listening)
                        }
                    }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { voiceHint = strings.text(R.string.chat_speech_recognizing) }
                    override fun onError(error: Int) {
                        listening = false
                        readyForSpeech = false
                        voiceHint = ""
                        val msg = when (error) {
                            android.speech.SpeechRecognizer.ERROR_NO_MATCH,
                            android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> strings.text(R.string.chat_speech_unclear)
                            android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> strings.text(R.string.chat_microphone_required)
                            android.speech.SpeechRecognizer.ERROR_NETWORK,
                            android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> strings.text(R.string.chat_speech_offline)
                            android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> strings.text(R.string.chat_speech_busy)
                            else -> strings.text(R.string.chat_speech_failed)
                        }
                        GravitToast.show(msg)
                    }
                    override fun onResults(results: android.os.Bundle?) {
                        listening = false
                        readyForSpeech = false
                        voiceHint = ""
                        val best = results?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (best.isBlank()) {
                            GravitToast.show(strings.text(R.string.chat_speech_unclear))
                            return
                        }
                        text = if (text.isBlank()) best else text.trimEnd() + " " + best
                        voiceMode = false
                    }
                    override fun onPartialResults(partialResults: android.os.Bundle?) {
                        val p = partialResults?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (p.isNotBlank()) voicePartial = p
                    }
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
            sr
        }.getOrNull()
    val standaloneVoice = cn.funthrive.gravbit.BuildConfig.STANDALONE
    val voiceResource = remember(ctxA, owner) {
        OptionalVoiceResource<android.speech.SpeechRecognizer>().apply {
            if (!standaloneVoice && owner != "byok") obtain(true) { createSpeech() }
        }
    }
    DisposableEffect(voiceResource) {
        onDispose { voiceResource.close { runCatching { it.destroy() } } }
    }
    fun startVoiceHold() {
        if (listening) return
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(ctxA) ||
            (!standaloneVoice && owner != "byok" && voiceResource.current() == null)) {
            if (owner == "byok") voiceMode = false
            GravitToast.show(if (owner == "byok" && english) "Voice input is unavailable. You can still type." else "当前设备没有可用的语音识别服务，仍可使用文字输入")
            return
        }
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(ctxA, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micPermLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            return
        }
        val speech = voiceResource.obtain(granted) { createSpeech() }
        if (speech == null) {
            if (owner == "byok") voiceMode = false
            GravitToast.show(if (owner == "byok" && english) "Could not start voice input. You can still type." else "语音输入启动失败，仍可使用文字输入")
            return
        }
        voicePartial = ""
        voiceHint = strings.text(R.string.chat_speech_starting)
        readyForSpeech = false
        listening = true
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            // Standalone dictation uses the device speech service's chosen language.
            // The app UI language does not force recognition to a specific language.
            if (!standaloneVoice && owner != "byok") putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { speech.startListening(intent) }.onFailure {
            listening = false
            voiceHint = ""
            if (owner == "byok") voiceMode = false
            GravitToast.show(if (owner == "byok" && english) "Voice input could not start. Try again or type." else "语音识别启动失败，可重试或使用文字输入")
        }
    }
    fun stopVoiceHold() {
        if (!listening) return
        runCatching { voiceResource.current()?.stopListening() }
    }
    LaunchedEffect(listening) {
        if (!listening) return@LaunchedEffect
        kotlinx.coroutines.delay(6_000)
        if (listening && !readyForSpeech) {
            runCatching { voiceResource.current()?.cancel() }
            listening = false
            voiceHint = ""
            GravitToast.show(strings.text(R.string.chat_speech_start_timeout))
        }
    }
    var wasVoiceMode by remember { mutableStateOf(voiceMode) }
    LaunchedEffect(voiceMode) {
        val returningToInput = wasVoiceMode && !voiceMode
        wasVoiceMode = voiceMode
        if (voiceMode) {
            keyboardC?.hide()
            voicePartial = ""
            voiceHint = ""
        } else if (returningToInput && text.isNotBlank()) {
            kotlinx.coroutines.delay(80)
            runCatching { inputFocus.requestFocus() }
            keyboardC?.show()
        }
    }

    var confirmSendFailed by remember { mutableStateOf(false) }
    LaunchedEffect(confirmSendFailed) {
        if (confirmSendFailed) BlockSelectState.close()
    }
    fun sendReady() {
        val t = text.trim()
        val attachments = pending.toList()
        val sent = cn.funthrive.gravbit.data.DraftSendStamp(text, attachments.map { cn.funthrive.gravbit.data.DraftAttachmentStamp(it.id, it.rev.intValue) })
        val ready = attachments.filter { it.state == "ready" }.map {
            if (it.splitSource == null) it else it.copy(localPath = null, localUri = null)
        }
        if (t.isNotBlank() || ready.isNotEmpty()) {
            AppChat.send(t, SettingsStore.model, SettingsStore.thinking, SettingsStore.search, ready, onAccepted = accepted@{
                val current = cn.funthrive.gravbit.data.DraftSendStamp(text, pending.map { cn.funthrive.gravbit.data.DraftAttachmentStamp(it.id, it.rev.intValue) })
                if (current != sent) return@accepted
                text = ""
                pending.clear()
                voiceMode = false
                voicePartial = ""
                cn.funthrive.gravbit.data.ComposerStore.finishSend(draft, attachments)
            })
        }
    }
    val doSend: () -> Unit = {
        if (AppChat.streamingId == null) {
            when {
                pending.any { it.state == "uploading" && it.splitOptimizing } -> GravitToast.show(strings.text(R.string.chat_large_attachment_wait))
                pending.any { it.state == "uploading" } -> GravitToast.show(strings.text(R.string.chat_upload_wait))
                pending.any { it.state == "failed" } -> confirmSendFailed = true
                else -> sendReady()
            }
        }
    }
    val canSend = text.isNotBlank() || pending.any { it.state == "ready" }
    val showSend = text.isNotBlank() || pending.isNotEmpty()

    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
        // R49（#055）：相机面板就地展开在输入框上方，收起严格反向
        AnimatedVisibility(
            visible = cameraOpen,
            enter = expandVertically(expandFrom = Alignment.Bottom, animationSpec = tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom, animationSpec = tween(180)) + fadeOut(tween(120)),
        ) {
            EmbeddedCameraPanel(
                modifier = Modifier.padding(bottom = 8.dp),
                initialFrontCamera = cameraDirection == IntegratedCamera.FRONT,
                switchLensEnabled = cameraFeatures.canSwitch,
                onClose = { cameraOpen = false },
                onCaptured = { uri ->
                    cameraOpen = false
                    handlePicked(uri, false)
                },
                onError = { msg -> GravitToast.show(msg) },
            )
        }
        // R51（#089 最终口径）：gate error.notice 驱动输入框上方正常占位提示条
        val crowded = AppChat.lastError?.takeIf { showsBusyNotice(it) }
        androidx.compose.animation.AnimatedVisibility(
            visible = crowded != null,
            enter = slideInVertically(initialOffsetY = { it / 4 }) + fadeIn(tween(180)),
            exit = fadeOut(tween(120)),
        ) {
            crowded?.let {
                BusyNotice(
                    code = it.code,
                    message = it.message,
                    notice = it.notice,
                    onDismiss = { AppChat.lastError = null },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }
        // Round 3 composer=悬浮圆角大卡（radius24，对照 39844ca9）：提示独立行在卡内+第二行胶囊钮+右圆钮
        ChatComposerCard {
            Column {
                if (pending.isNotEmpty()) {
                    val pendingScroll = rememberScrollState()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .hScrollClaim(pendingScroll)
                            .horizontalScroll(pendingScroll)
                            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        for (parts in pending.attachmentGroups()) {
                            val att = parts.first()
                            key(att.splitSource?.id ?: att.id) {
                                PendingAttachmentTile(
                                    att,
                                    onOpen = {
                                        BlockSelectState.close()
                                        if (att.isImage || att.mime.startsWith("image/")) {
                                            if (att.localUri.isNullOrBlank()) GravitToast.show(strings.text(R.string.chat_image_read_failed))
                                            else previewImageId = att.id
                                        } else {
                                            attachmentViewerScope.launch { openDraftDocument(ctxA, draft.directory, att) }
                                        }
                                    },
                                    onRemove = { removePending(parts) },
                                    onRetry = { retryPending(att) },
                                    onCancel = { cancelUpload(att) },
                                )
                            }
                        }
                    }
                }
                if (voiceMode) {
                    Column(Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .pointerInput(Unit) {
                                    detectTapGestures(onPress = {
                                        holding = true
                                        startVoiceHold()
                                        tryAwaitRelease()
                                        holding = false
                                        stopVoiceHold()
                                    })
                                }
                                .semantics { contentDescription = strings.text(R.string.chat_voice_hold) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (listening) {
                                        voicePartial.ifBlank { voiceHint.ifBlank { strings.text(R.string.chat_speech_listening) } }
                                    } else {
                                        strings.text(R.string.chat_voice_hold)
                                    },
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                if (!listening) {
                                    Text(
                                        strings.text(R.string.chat_voice_hold_hint),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                        androidx.compose.material3.HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            thickness = 0.6.dp,
                        )
                    }
                } else {
                    ChatComposerField(
                        text = text,
                        onTextChange = { new ->
                            if (new.length <= 20_000) text = new else convertLongText(new)
                        },
                        placeholder = strings.text(R.string.chat_composer_placeholder),
                        onSend = doSend,
                        modifier = Modifier.focusRequester(inputFocus),
                    )
                }
                ChatComposerToolbar(
                    thinking = SettingsStore.thinking,
                    search = SettingsStore.search,
                    onThinking = { SettingsStore.updateThinking(!SettingsStore.thinking) },
                    onSearch = { SettingsStore.updateSearch(!SettingsStore.search) },
                    actions = {
                        ComposerCircleAction(
                            desc = strings.text(R.string.chat_add_attachment),
                            enabled = pending.size < COMPOSER_ATTACHMENT_LIMIT && !streaming,
                            onClick = { showSrcSheet = true },
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        if (streaming) {
                            ComposerCircleAction(
                                desc = strings.text(R.string.chat_stop_generating),
                                filled = true,
                                onClick = { AppChat.stop() },
                            ) {
                                Box(
                                    Modifier.size(13.dp).background(
                                        MaterialTheme.colorScheme.onPrimary,
                                        RoundedCornerShape(2.dp),
                                    ),
                                )
                            }
                        } else if (voiceMode) {
                            ComposerCircleAction(
                                desc = strings.text(R.string.chat_show_keyboard),
                                onClick = {
                                    holding = false
                                    stopVoiceHold()
                                    voiceMode = false
                                    runCatching { inputFocus.requestFocus() }
                                    keyboardC?.show()
                                },
                            ) {
                                cn.funthrive.gravbit.ui.icons.IconLine.IcKeyboard(
                                    Modifier.size(21.dp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        } else if (showSend) {
                            ComposerCircleAction(
                                desc = strings.text(R.string.chat_send),
                                filled = canSend,
                                onClick = doSend,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = null,
                                    tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            ComposerCircleAction(
                                desc = strings.text(R.string.chat_voice_input),
                                onClick = { voiceMode = true },
                            ) {
                                cn.funthrive.gravbit.ui.icons.IconLine.IcMic(
                                    Modifier.size(21.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            ComposerCircleAction(
                                desc = if (english) "Voice call" else "语音通话",
                                filled = true,
                                onClick = {
                                    keyboardC?.hide()
                                    cameraOpen = false
                                    VoiceCalls.open()
                                },
                            ) {
                                VoiceCallWave(MaterialTheme.colorScheme.onPrimary, Modifier.size(23.dp), 1f)
                            }
                        }
                    },
                )
            }
        }
    }

    if (confirmSendFailed) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmSendFailed = false },
            title = { Text(strings.text(R.string.chat_some_image_upload_failed)) },
            text = { Text(strings.text(R.string.chat_send_image_ready, pending.count { it.state == "ready" })) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSendFailed = false
                    sendReady()
                }) { Text(strings.text(R.string.chat_continue_send)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSendFailed = false }) { Text(strings.text(R.string.ui_cancel)) }
            },
        )
    }

    // 附件来源弹层：圆角卡行式（相册/文件；拍照 camera intent 待属主三表态后补）
    if (showSrcSheet) {
        val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showSrcSheet = false },
            sheetState = sheetState,
            containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
        ) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                SrcCardRow(strings.text(R.string.chat_take_photo), { cn.funthrive.gravbit.ui.icons.IconLine.IcCamera(Modifier.size(22.dp)) }) {
                    showSrcSheet = false
                    launchCamera()
                }
                SrcCardRow(strings.text(R.string.chat_photo_library), { cn.funthrive.gravbit.ui.icons.IconLine.IcPhoto(Modifier.size(22.dp)) }) {
                    showSrcSheet = false
                    BlockSelectState.close()
                    picker.launch("image/*")
                }
                SrcCardRow(strings.text(R.string.chat_pick_file), { cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(Modifier.size(22.dp)) }) {
                    showSrcSheet = false
                    BlockSelectState.close()
                    docPicker.launch(arrayOf("*/*"))
                }
            }
        }
    }
}

/** 来源弹层单卡行：大圆角卡+行首线性图标 */
@Composable
private fun SrcCardRow(label: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(SafeRoundedShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        icon()
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 16.sp)
    }
}

/** 长按弹层动作行：图标+文字，删除红 */
@Composable
private fun SheetActionRow(label: String, danger: Boolean = false, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(SafeRoundedShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        icon()
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 16.sp, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun BarAction(
    modifier: Modifier,
    label: String,
    icon: @Composable () -> Unit,
    enabled: Boolean,
    activeColor: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier.clickable(enabled = enabled) { onClick() }.padding(vertical = 12.dp),
    ) {
        icon()
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            fontSize = 15.sp,
            color = if (enabled) {
                if (activeColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else activeColor
            } else MaterialTheme.colorScheme.outline,
        )
    }
}

/** R9-7 基准 v1.1 §9：提示条三变体（INFO 蓝灰/WARNING 琥珀/CAUTION 红） */
@Composable
private fun NoticeBar(content: String, style: String) {
    val (bg, fg) = when (style.uppercase()) {
        "WARNING" -> Color(0xFFFFF4E5) to Color(0xFF8A5300)
        "CAUTION" -> Color(0xFFFDECEA) to Color(0xFFB3261E)
        else -> Color(0xFFE8EAED) to Color(0xFF5F6368)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(vertical = 4.dp)
            .clip(SafeRoundedShape(10.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        cn.funthrive.gravbit.ui.icons.IconLine.IcInfo(Modifier.size(16.dp), color = fg)
        Spacer(Modifier.width(8.dp))
        Text(content.take(200), fontSize = 13.sp, color = fg)
    }
}

/** R9-1 返修：消息锚定浮动圆角菜单（官方 e_014 形态；举报=mailto 预填标题/时间，正文零引用防 PII） */
@Composable
private fun MessageMenu(m: ChatMessage, isUser: Boolean, onShare: (() -> Unit)?) {
    val strings = interfaceStrings()
    val context = LocalContext.current
    val clipboardForMenu = LocalClipboardManager.current
    val open = MsgMenuRequest.target?.id == m.id && !MsgMenuRequest.editing
    if (!open) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cfg = LocalConfiguration.current
    val px = MsgMenuRequest.pressX
    val py = MsgMenuRequest.pressY
    var anchor by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val menuWidthPx = with(density) { 236.dp.toPx() }
    val menuHeightPx = with(density) { 360.dp.toPx() }
    val screenW = with(density) { cfg.screenWidthDp.dp.toPx() }
    val screenH = with(density) { cfg.screenHeightDp.dp.toPx() }
    val rawX = if (px.isNaN()) 16f else px
    val rawY = if (py.isNaN()) 120f else py
    // 贴近长按点；右侧/底部不足时向左/上翻转，再换算成 Popup 相对父锚点的偏移
    val targetX = (if (rawX + menuWidthPx > screenW) rawX - menuWidthPx else rawX)
        .coerceIn(8f, (screenW - menuWidthPx - 8f).coerceAtLeast(8f))
    val targetY = rawY.coerceIn(8f, (screenH - menuHeightPx - 8f).coerceAtLeast(8f))
    val xOff = targetX - anchor.x
    val yOff = targetY - anchor.y
    Box(Modifier.onGloballyPositioned { anchor = it.positionInWindow() }) {
    androidx.compose.ui.window.Popup(
        alignment = Alignment.TopStart,
        offset = androidx.compose.ui.unit.IntOffset(xOff.toInt(), yOff.toInt()),
        onDismissRequest = { MsgMenuRequest.clear() },
        properties = androidx.compose.ui.window.PopupProperties(focusable = true),
    ) {
        androidx.compose.material3.Surface(
            shape = SafeRoundedShape(14.dp),
            color = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
            shadowElevation = 10.dp,
            tonalElevation = 0.dp,
            modifier = Modifier.width(236.dp),
        ) {
        Column {
        val body = ChatSanitize.sanitize(if (isUser) Archive.questionText(m) else Archive.replyText(m))
        MenuItemRow(strings.text(R.string.chat_copy), { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Copy, null, Modifier.size(18.dp)) }) {
            MsgMenuRequest.clear()
            clipboardForMenu.setText(AnnotatedString(body))
            GravitToast.show(strings.text(R.string.chat_copied))
        }
        MenuItemRow(strings.text(R.string.chat_select_text), { cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
            // R31（属主定案）：自绘选段；初始=长按命中段落（不是整条）
            val list = MsgMenuRequest.blocks
                ?: listOf(ChatSanitize.sanitize(if (isUser) Archive.questionText(m) else Archive.replyText(m)))
            val idx = MsgMenuRequest.blockIndex ?: 0
            val hitOffset = MsgMenuRequest.charOffset ?: 0
            val pX = MsgMenuRequest.pressX
            val pY = MsgMenuRequest.pressY
            MsgMenuRequest.clear()
            BlockSelectState.openParagraph(m.id, list, idx, hitOffset, pX, pY)
        }
        if (!isUser && !localHistoryOnly) {
            MenuItemRow(strings.text(R.string.chat_read_aloud), {
                if (TtsState.speaking) {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcVoiceBars(Modifier.size(18.dp))
                } else {
                    cn.funthrive.gravbit.ui.icons.IconLine.IcSpeaker(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }) {
                MsgMenuRequest.clear()
                if (TtsState.speaking) {
                    TtsHelper.stop()
                } else {
                    TtsHelper.speak(context, body)
                }
            }
            val lastAssistantId = AppChat.activeSession()?.messages?.lastOrNull { it.role == Role.ASSISTANT }?.id
            if (m.id == lastAssistantId && !localHistoryOnly) {
                MenuItemRow(strings.text(R.string.chat_regenerate), { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Refresh, null, Modifier.size(18.dp)) }) {
                    MsgMenuRequest.clear()
                    AppChat.regenerate(m.id, SettingsStore.model, SettingsStore.thinking, SettingsStore.search)
                }
            }
        }
        if (isUser && !localHistoryOnly) {
            var confirmHistoryEdit by remember { mutableStateOf(false) }
            MenuItemRow(strings.text(R.string.ui_edit), { cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
                val sess = AppChat.activeSession()
                val idx = sess?.messages?.indexOfFirst { it.id == m.id } ?: -1
                val hasLaterUser = idx >= 0 && sess!!.messages.drop(idx + 1).any { it.role == Role.USER }
                if (hasLaterUser) confirmHistoryEdit = true else MsgMenuRequest.editing = true
            }
            if (confirmHistoryEdit) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmHistoryEdit = false },
                    title = { Text(strings.text(R.string.chat_edit_earlier_question)) },
                    text = { Text(strings.text(R.string.chat_edit_earlier_warning)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmHistoryEdit = false
                            MsgMenuRequest.target = m
                            MsgMenuRequest.isUser = true
                            MsgMenuRequest.editing = true
                        }) { Text(strings.text(R.string.chat_edit_anyway)) }
                    },
                    dismissButton = { TextButton(onClick = { confirmHistoryEdit = false }) { Text(strings.text(R.string.ui_cancel)) } },
                )
            }
        }
        if (onShare != null) {
            MenuItemRow(strings.text(R.string.chat_share), { cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
                MsgMenuRequest.clear()
                onShare()
            }
        }
    }
    }
    }
    }
}

@Composable
private fun MenuItemRow(label: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    androidx.compose.material3.HorizontalDivider(
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
        thickness = 0.5.dp,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
    androidx.compose.material3.DropdownMenuItem(
        text = { Text(label, fontSize = 15.sp) },
        leadingIcon = icon,
        onClick = onClick,
    )
}

/** R9-3 动作行图标钮 */
@Composable
private fun ActionIcon(desc: String, icon: @Composable () -> Unit, size: androidx.compose.ui.unit.Dp = 36.dp, onClick: () -> Unit) {
    // 项4：按压态反馈（缩放 + 系统 ripple，官方 s_008 动作行按压观感）
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.85f else 1f, tween(90), label = "actionPress")
    IconButton(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .semantics { contentDescription = desc },
    ) { icon() }
}

private val SelectionHandleTouchSize = 40.dp
private val SelectionHandleStemOffset = 14.dp

/** 选区菜单与手柄的位置来自已绘制正文，并限制在会话视口内。 */
@Composable
private fun SelectionOverlayHost(viewport: Rect) {
    val strings = interfaceStrings()
    if (BlockSelectState.msgId == null) return
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val shareTheme = currentShareTheme()
    BackLayer("selection", 60) {
        if (BlockSelectState.msgId != null) { BlockSelectState.close(); true } else false
    }
    // 进入选段即收起输入法，避免布局上移导致菜单/手柄错位
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(Unit) { keyboard?.hide() }
    if (viewport.isEmpty) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val viewportWidth = with(density) { viewport.width.toDp() }
    val viewportHeight = with(density) { viewport.height.toDp() }
    val allSelected = BlockSelectState.isAllSelected
    val menuW = minOf(if (allSelected) 144.dp else 208.dp, (viewportWidth - 16.dp).coerceAtLeast(1.dp))
    val menuH = 68.dp
    val mw = with(density) { menuW.toPx() }
    val mh = with(density) { menuH.toPx() }
    val margin = with(density) { 8.dp.toPx() }
    val visible = BlockSelectState.visibleSelectionRects(viewport)
    val startAnchor = BlockSelectState.handleAnchor(isTop = true, viewport = viewport)
    val endAnchor = BlockSelectState.handleAnchor(isTop = false, viewport = viewport)
    val anchorX = BlockSelectState.pressX.takeUnless { it.isNaN() } ?: startAnchor?.x ?: viewport.center.x
    val anchorY = BlockSelectState.pressY.takeUnless { it.isNaN() } ?: startAnchor?.y ?: viewport.center.y
    val minX = viewport.left + margin
    val x = anchorX.coerceIn(minX, (viewport.right - mw - margin).coerceAtLeast(minX))

    fun shareSelected() {
        val text = BlockSelectState.selectedText()
        if (text.isBlank()) return
        ShareRequest.openExcerpt(text, shareTheme)
        BlockSelectState.close()
    }

    // 浮层限定在列表视口。标题、输入框和系统栏始终在可交互区域之外。
    Box(
        Modifier.offset { IntOffset(viewport.left.toInt(), viewport.top.toInt()) }
            .size(viewportWidth, viewportHeight)
            .clipToBounds(),
    ) {
        val visibleTop = maxOf(visible.minOfOrNull { it.top } ?: viewport.top, viewport.top)
        val visibleBottom = minOf(visible.maxOfOrNull { it.bottom } ?: viewport.bottom, viewport.bottom)
        val selTop = (startAnchor?.y ?: visibleTop).coerceIn(visibleTop, visibleBottom)
        val selBottom = (endAnchor?.y ?: visibleBottom).coerceIn(selTop, visibleBottom)
        val lineHeight = BlockSelectState.estimatedLineHeight() ?: with(density) { 24.dp.toPx() }
        val y = SelectionMenuGeometry.menuY(
            selTop = selTop,
            selBottom = selBottom,
            menuHeight = mh,
            gap = with(density) { (SelectionHandleStemOffset + SelectionHandleTouchSize / 2 + 6.dp).toPx() },
            pageTop = viewport.top,
            screenBottom = viewport.bottom,
            lineHeight = lineHeight,
        )
        val pivotX = ((anchorX - x) / mw).coerceIn(0f, 1f)
        val pivotY = ((anchorY - y) / mh).coerceIn(0f, 1f)
        // #248-B：菜单出现/消失必须带动画。AnimatedVisibility 首组合 visible=true 不播入场动画，
        // 经 menuOn（先 false 后延迟一帧置真）让首次出现也走 140ms 淡入+缩放。
        var menuOn by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(
            BlockSelectState.msgId,
            BlockSelectState.dragging,
            BlockSelectState.menuHidden,
        ) {
            menuOn = BlockSelectState.msgId != null &&
                !BlockSelectState.dragging && !BlockSelectState.menuHidden
        }
        androidx.compose.animation.AnimatedVisibility(
            // #248：拖手柄隐藏（既有 140/110ms）；列表滚动开始也隐藏（menuHidden），触摸选区恢复。
            // 只作用于本菜单浮层——手柄/高亮/其他界面元素不受滚动影响（#248-B 细则1）。
            visible = menuOn && visible.isNotEmpty() && selBottom > selTop && viewport.height >= mh,
            modifier = Modifier
                .offset { IntOffset((x - viewport.left).toInt(), (y - viewport.top).toInt()) }
                .graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(pivotX, pivotY)
                },
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.92f, animationSpec = tween(140)),
            exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.92f, animationSpec = tween(110)),
        ) {
            Surface(
                modifier = Modifier
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            BlockSelectState.protectControlTap(
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial),
                            )
                        }
                    }
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), SafeRoundedShape(16.dp)),
                shape = SafeRoundedShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.width(menuW).height(menuH).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SelectionAction(
                        strings.text(R.string.chat_copy), Modifier.weight(1f),
                        icon = { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Copy, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface) },
                    ) {
                        val txt = BlockSelectState.selectedText()
                        BlockSelectState.close()
                        try {
                            android.util.Log.d("GravbitSelect", "copy len=${txt.length}")
                            clipboard.setText(AnnotatedString(txt))
                            GravitToast.show(strings.text(R.string.chat_copied))
                        } catch (e: Exception) {
                            android.util.Log.e("GravbitSelect", "copy failed", e)
                            GravitToast.show(strings.text(R.string.chat_copy_failed))
                        }
                    }
                    if (!allSelected) {
                        SelectionAction(
                            strings.text(R.string.chat_select_all), Modifier.weight(1f),
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            BlockSelectState.selectAll()
                        }
                    }
                    SelectionAction(
                        strings.text(R.string.chat_share), Modifier.weight(1f),
                        icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface) },
                    ) {
                        shareSelected()
                    }
                }
            }
        }
        // If a long selection forces the menu inside its span, keep both handles reachable.
        SelectionHandle(startAnchor, endAnchor, viewport, isTop = true)
        SelectionHandle(endAnchor, startAnchor, viewport, isTop = false)
    }
}

@Composable
private fun SelectionAction(
    label: String,
    modifier: Modifier,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(64.dp)
            .clip(SafeRoundedShape(12.dp))
            .clickable { onClick() },
    ) {
        icon()
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun SelectionHandle(anchor: Offset?, otherAnchor: Offset?, viewport: Rect, isTop: Boolean) {
    val strings = interfaceStrings()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val boxPx = with(density) { SelectionHandleTouchSize.toPx() }
    val half = boxPx / 2f
    val rodGap = with(density) { SelectionHandleStemOffset.toPx() }
    val knobTapRadius = with(density) { 12.dp.toPx() }
    val circleOffset = Offset(0f, if (isTop) -rodGap else rodGap)
    val center = anchor?.plus(circleOffset) ?: (viewport.topLeft - Offset(boxPx, boxPx))
    val otherCenter = otherAnchor?.takeIf { it in viewport }
        ?.minus(circleOffset)?.takeIf { it in viewport }
    var dragWithinViewport by remember { mutableStateOf<Boolean?>(null) }
    val visible = anchor != null && anchor in viewport && center in viewport && dragWithinViewport != false
    // Let each knob retain its own touch region when the two ends are on the same line.
    val splitY = otherCenter?.let { (center.y + it.y) / 2f }
    val hitTop = if (!isTop && splitY != null) maxOf(center.y - half, splitY) else center.y - half
    val hitBottom = if (isTop && splitY != null) minOf(center.y + half, splitY) else center.y + half
    val hitBounds = Rect(center.x - half, hitTop, center.x + half, hitBottom)
    val positionedTopLeft = hitBounds.topLeft - viewport.topLeft
    val position = IntOffset(positionedTopLeft.x.toInt(), positionedTopLeft.y.toInt())
    val hitOrigin = viewport.topLeft + Offset(position.x.toFloat(), position.y.toFloat())
    val currentAnchor by rememberUpdatedState(anchor)
    val currentHitOrigin by rememberUpdatedState(hitOrigin)
    val currentViewport by rememberUpdatedState(viewport)
    val currentVisible by rememberUpdatedState(visible)
    val scope = rememberCoroutineScope()
    val color = MaterialTheme.colorScheme.primary
    // Reserve only the visible handle's touch area from Android's edge-back gesture.
    val edgeGestureExclusion = if (visible) {
        Modifier.systemGestureExclusion { hitBounds.intersect(viewport).translate(-hitOrigin) }
    } else Modifier
    val dragInput = if (visible || dragWithinViewport != null) {
        Modifier.pointerInput(isTop) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val start = currentAnchor ?: return@awaitEachGesture
                val root = currentHitOrigin + down.position
                if (!currentVisible || root !in currentViewport) return@awaitEachGesture
                var drag: Long? = null
                var delta = Offset.Zero
                try {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Main)
                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) {
                            if (drag == null && (root - (start + circleOffset)).getDistance() <= knobTapRadius) {
                                BlockSelectState.protectControlTap(down)
                                BlockSelectState.menuHidden = false
                            }
                            break
                        }
                        delta += c.positionChange()
                        if (drag == null) {
                            if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                            drag = BlockSelectState.beginDrag()
                        }
                        c.consume()
                        val pointer = root + delta
                        val target = start + delta
                        val inside = pointer in currentViewport && target in currentViewport
                        dragWithinViewport = inside
                        if (inside) {
                            BlockSelectState.dragHandleTo(target, isTop, currentViewport)
                        }
                    }
                } finally {
                    dragWithinViewport = null
                    val finishedDrag = drag
                    if (finishedDrag != null) {
                        scope.launch {
                            kotlinx.coroutines.delay(160)
                            BlockSelectState.finishDrag(finishedDrag)
                        }
                    }
                }
            }
        }
    } else Modifier
    Box(
        modifier = Modifier
            .offset { position }
            .size(with(density) { hitBounds.width.toDp() }, with(density) { hitBounds.height.coerceAtLeast(0f).toDp() })
            .semantics { if (visible) contentDescription = if (isTop) strings.text(R.string.chat_selection_extend_up) else strings.text(R.string.chat_selection_extend_down) }
            .then(edgeGestureExclusion)
            .then(dragInput),
    ) {
        if (visible) androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val cx = center.x - hitOrigin.x
            val cy = center.y - hitOrigin.y
            val rodW = 2.dp.toPx()
            val rodH = 10.dp.toPx()
            val r = 4.dp.toPx()
            if (isTop) {
                drawRoundRect(
                    color = color,
                    topLeft = androidx.compose.ui.geometry.Offset(cx - rodW / 2f, cy + r),
                    size = androidx.compose.ui.geometry.Size(rodW, rodH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(rodW / 2f, rodW / 2f),
                )
                drawCircle(color, r, androidx.compose.ui.geometry.Offset(cx, cy))
            } else {
                drawRoundRect(
                    color = color,
                    topLeft = androidx.compose.ui.geometry.Offset(cx - rodW / 2f, cy - r - rodH),
                    size = androidx.compose.ui.geometry.Size(rodW, rodH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(rodW / 2f, rodW / 2f),
                )
                drawCircle(color, r, androidx.compose.ui.geometry.Offset(cx, cy))
            }
        }
    }
}

/** R32（#041-⑤）：引用角标点击后的来源面板数据 */
data class SourceInfo(val number: Int, val title: String, val site: String?, val url: String, val snippet: String?)
object SourcePanelState {
    var data by androidx.compose.runtime.mutableStateOf<SourceInfo?>(null)
        private set
    fun show(number: Int, title: String?, site: String?, url: String, snippet: String?) {
        data = SourceInfo(number, title ?: url, site, url, snippet)
    }
    fun clear() { data = null }
}

object TtsState {
    var speaking by androidx.compose.runtime.mutableStateOf(false)
        private set

    /** R28：TTS 真正开始/恢复（由 TtsHelper 统一驱动，保证图标动画跟随生命周期） */
    fun onStart() {
        speaking = true
        android.util.Log.d("GravbitTts", "state=speaking")
    }

    /** R28：onDone/onError/stop → 立即恢复静态原色（日志留证） */
    fun onStop(reason: String) {
        if (speaking) android.util.Log.d("GravbitTts", "state=idle reason=$reason")
        speaking = false
    }
}

object MsgVariantState {
    val indexById = androidx.compose.runtime.mutableStateMapOf<Long, Int>()
    fun current(m: ChatMessage): Int = indexById[m.id] ?: m.variants.size
    fun set(m: ChatMessage, i: Int) {
        indexById[m.id] = i.coerceIn(0, m.variants.size)
    }
}

/** R9-1 长按动作菜单请求态（R29：兼记长按命中的段落与整条原文，供系统选择初始选区） */
object MsgMenuRequest {
    var target by androidx.compose.runtime.mutableStateOf<ChatMessage?>(null)
    var isUser by androidx.compose.runtime.mutableStateOf(false)
    var editing by androidx.compose.runtime.mutableStateOf(false)
    var blocks by androidx.compose.runtime.mutableStateOf<List<String>?>(null, androidx.compose.runtime.referentialEqualityPolicy())
    var blockIndex by androidx.compose.runtime.mutableStateOf<Int?>(null)
    var charOffset by androidx.compose.runtime.mutableStateOf<Int?>(null)
    var pressX by androidx.compose.runtime.mutableFloatStateOf(Float.NaN)
    var pressY by androidx.compose.runtime.mutableFloatStateOf(Float.NaN)

    fun open(
        m: ChatMessage,
        isUser: Boolean,
        blocks: List<String>? = null,
        blockIndex: Int? = null,
        charOffset: Int? = null,
        pressX: Float = Float.NaN,
        pressY: Float = Float.NaN,
    ) {
        BlockSelectState.close()
        target = m
        this.isUser = isUser
        this.blocks = blocks
        this.blockIndex = blockIndex
        this.charOffset = charOffset
        this.pressX = pressX
        this.pressY = pressY
    }

    fun clear() {
        target = null
        isUser = false
        editing = false
        blocks = null
        blockIndex = null
        charOffset = null
        pressX = Float.NaN
        pressY = Float.NaN
    }
}


internal data class MdListItem(
    val depth: Int,
    val marker: String,
    val ordered: Boolean,
    val body: String,
)

internal sealed class MdChunk {
    data class P(val text: String) : MdChunk()
    data class L(val items: List<MdListItem>) : MdChunk()
    data class T(val table: MdTableData) : MdChunk()
    data class C(val code: String, val lang: String?) : MdChunk()
    data class Q(val text: String) : MdChunk()
}

// #137 D1：段首孤立标点归一化。Regex 提为常量，避免每个块每次重组都新建。
private val BODY_LEAD_PUNCT = Regex("^[。，；：、．,.;:]+")
private val BODY_ISOLATED_CR = Regex("\r(?!\n)")
private val BODY_DIVIDER = Regex("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$")
private val MARKDOWN_UNORDERED_ITEM = Regex("""^(\s*)([-*+])\s+(.*)$""")
private val MARKDOWN_ORDERED_ITEM = Regex("""^(\s*)(\d+[.)])\s+(.*)$""")

private fun normBodyBlock(raw: String, preserveTrailingCode: Boolean = false): String {
    val text = raw.replace("\r\n", "\n").replace('\r', '\n').trimStart()
        .replace(BODY_LEAD_PUNCT, "").trimStart()
    return if (preserveTrailingCode) text else text.trimEnd()
}

/** Markdown 分割线（---/***/___）：渲染成细线，但不作为可选文本。 */
internal fun isDividerBlock(b: String): Boolean =
    BODY_DIVIDER.matches(b)

internal data class BodyBlock(val raw: String, val text: String, val start: Int)

internal data class MarkdownCodeFence(val marker: Char, val width: Int, val info: String?) {
    fun closes(line: String): Boolean {
        val rest = line.trimStart()
        val run = rest.takeWhile { it == marker }.length
        return run >= width && rest.drop(run).isBlank()
    }
}

internal fun codeFenceAtLine(line: String): MarkdownCodeFence? {
    val rest = line.trimStart()
    val marker = rest.firstOrNull() ?: return null
    if (marker != '`' && marker != '~') return null
    val width = rest.takeWhile { it == marker }.length
    if (width < 3) return null
    val info = rest.drop(width).trim()
    if (marker == '`' && marker in info) return null
    return MarkdownCodeFence(marker, width, info.ifEmpty { null })
}

private data class ProtectedMarkdownBlock(
    val start: Int,
    val end: Int,
    val fence: MarkdownCodeFence? = null,
    val closed: Boolean = true,
    val quoted: Boolean = false,
)

private fun markdownQuoteText(line: String): String? =
    line.trimStart().takeIf { it.startsWith('>') }?.drop(1)?.removePrefix(" ")

private fun displayMathEnd(
    lines: List<String>,
    start: Int,
    delimiter: String,
    quoted: Boolean,
    onPending: ((Int) -> Unit)?,
): Int? {
    for (index in start + 1 until lines.size) {
        val raw = lines[index]
        val line = if (quoted) markdownQuoteText(raw) ?: raw else raw
        val trimmed = line.trim()
        if (codeFenceAtLine(line) != null || trimmed.startsWith("\\[") ||
            (delimiter != "$$" && trimmed.startsWith("$$"))
        ) {
            // An opener on the last, unterminated line can still become ordinary text.
            if (index == lines.lastIndex) onPending?.invoke(start)
            return null
        }
        val close = unescapedMathDelimiter(trimmed, delimiter)
        if (trimmed == delimiter || close > 0 || (delimiter == "\\]" && close == 0)) return index + 1
    }
    onPending?.invoke(start)
    return null
}

private fun unescapedMathDelimiter(line: String, delimiter: String, start: Int = 0): Int {
    var index = start
    while (index < line.length) {
        if (line.startsWith(delimiter, index)) return index
        index += if (line[index] == '\\') 2 else 1
    }
    return -1
}

/** Find the regions whose contents must bypass paragraph, list and table recognition. */
private fun protectedMarkdownBlocks(
    lines: List<String>,
    includePendingMath: Boolean = false,
    onPendingMath: ((Int) -> Unit)? = null,
): List<ProtectedMarkdownBlock> = buildList {
    var index = 0
    while (index < lines.size) {
        val fence = codeFenceAtLine(lines[index])
        if (fence != null) {
            var close = index + 1
            while (close < lines.size && !fence.closes(lines[close])) close++
            val closed = close < lines.size
            val end = if (closed) close + 1 else lines.size
            add(ProtectedMarkdownBlock(index, end, fence, closed))
            index = end
            continue
        }
        val quote = markdownQuoteText(lines[index])
        val line = (quote ?: lines[index]).trim()
        val delimiter = when {
            line.startsWith("$$") && unescapedMathDelimiter(line, "$$", 2) < 0 -> "$$"
            line.startsWith("\\[") && unescapedMathDelimiter(line, "\\]", 2) < 0 -> "\\]"
            else -> null
        }
        var pending = false
        val end = delimiter?.let {
            displayMathEnd(lines, index, it, quote != null) { start ->
                pending = true
                onPendingMath?.invoke(start)
            }
        }
        if (end != null) {
            add(ProtectedMarkdownBlock(index, end, quoted = quote != null))
            index = end
        } else if (includePendingMath && pending && delimiter != null) {
            add(ProtectedMarkdownBlock(index, lines.size, closed = false, quoted = quote != null))
            index = lines.size
        } else {
            index++
        }
    }
}

/** 按空行切段，公式和围栏代码中的空行属于所在块。 */
internal fun splitBodyBlocks(text: String): List<BodyBlock> = scanBodyBlocks(text).blocks

internal data class BodyBlockScan(val blocks: List<BodyBlock>, val completeCount: Int, val completeOffset: Int)

internal fun scanBodyBlocks(text: String, streaming: Boolean = false): BodyBlockScan {
    val out = ArrayList<BodyBlock>()
    // Keep source offsets for citations, including both UTF-16 units in CRLF.
    val lines = BODY_ISOLATED_CR.replace(text, "\n").split('\n')
    var pendingMath = lines.size
    val protectedBlocks = protectedMarkdownBlocks(lines, includePendingMath = streaming) {
        pendingMath = minOf(pendingMath, it)
    }
    var protectedIndex = 0
    var blockStart = 0
    var pos = 0
    var completeCount = 0
    var completeOffset = 0
    for ((index, line) in lines.withIndex()) {
        val lineStart = pos
        pos += line.length + 1
        if (protectedBlocks.getOrNull(protectedIndex)?.end == index) protectedIndex++
        val region = protectedBlocks.getOrNull(protectedIndex)
        val insideProtectedBlock = region != null && index >= region.start
        if (!insideProtectedBlock && line.isBlank()) {
            if (lineStart > blockStart) {
                val raw = text.substring(blockStart, lineStart)
                if (raw.isNotBlank()) out.add(BodyBlock(raw, normBodyBlock(raw), blockStart))
            }
            blockStart = pos
            // A separator needs a line ending. A final CR may still become CRLF.
            if (index < pendingMath && (pos < text.length || (pos == text.length && text.last() == '\n'))) {
                completeCount = out.size
                completeOffset = pos
            }
        }
    }
    if (blockStart < text.length) {
        val raw = text.substring(blockStart)
        val preserveTrailingCode = protectedBlocks.lastOrNull()?.let { it.fence != null && !it.closed } == true
        if (raw.isNotBlank()) out.add(BodyBlock(raw, normBodyBlock(raw, preserveTrailingCode), blockStart))
    }
    return BodyBlockScan(out, completeCount, completeOffset)
}

/** 一个块内可能是「段落/列表/表格/代码/引用」混合；结构化块单独渲染。 */
internal fun parseMdChunks(block: String, streaming: Boolean = false): List<MdChunk>? {
    val chunks = ArrayList<MdChunk>()
    val para = StringBuilder()
    var currentList: MutableList<MdListItem>? = null
    var hasRich = false
    fun flushPara() {
        val t = para.toString().trim('\n')
        if (t.isNotBlank()) chunks.add(MdChunk.P(t))
        para.clear()
    }
    fun flushList() {
        currentList?.let { if (it.isNotEmpty()) chunks.add(MdChunk.L(it.toList())) }
        currentList = null
    }
    val lines = block.split('\n')
    val protectedBlocks = protectedMarkdownBlocks(lines, includePendingMath = streaming)
    var protectedIndex = 0
    var i = 0
    while (i < lines.size) {
        val region = protectedBlocks.getOrNull(protectedIndex)
        if (region?.start == i && !region.quoted) {
            flushList()
            val fence = region.fence
            if (fence != null) {
                hasRich = true
                flushPara()
                val codeEnd = if (region.closed) region.end - 1 else region.end
                val code = lines.subList(i + 1, codeEnd).joinToString("\n")
                chunks.add(MdChunk.C(code, fence.info))
            } else {
                if (para.isNotEmpty()) para.append('\n')
                para.append(lines.subList(i, region.end).joinToString("\n"))
            }
            i = region.end
            protectedIndex++
            continue
        }
        val raw = lines[i]
        if (raw.isBlank()) { i++; continue }
        if (markdownQuoteText(raw) != null) {
            hasRich = true
            flushPara()
            flushList()
            val quoteLines = ArrayList<String>()
            while (i < lines.size) {
                val quotedLine = markdownQuoteText(lines[i]) ?: break
                val formula = protectedBlocks.getOrNull(protectedIndex)
                if (formula?.start == i && formula.quoted) {
                    // Model output may omit quote markers on the body and closing lines of a formula.
                    for (index in i until formula.end) {
                        quoteLines.add(markdownQuoteText(lines[index]) ?: lines[index])
                    }
                    i = formula.end
                    protectedIndex++
                } else {
                    quoteLines.add(quotedLine)
                    i++
                }
            }
            chunks.add(MdChunk.Q(quoteLines.joinToString("\n")))
            continue
        }
        // pipe table：表头 + 分隔行 + 数据行；畸形则由 parsePipeTable 返回 null 走纯文本。
        if (raw.contains('|')) {
            val tableLines = if (region == null) lines else lines.subList(0, region.start)
            val parsed = parsePipeTable(tableLines, i)
            if (parsed != null) {
                hasRich = true
                flushPara()
                flushList()
                chunks.add(MdChunk.T(parsed.first))
                i = parsed.second
                continue
            }
        }
        val ul = MARKDOWN_UNORDERED_ITEM.find(raw)
        val ol = if (ul == null) MARKDOWN_ORDERED_ITEM.find(raw) else null
        if (ul != null || ol != null) {
            hasRich = true
            flushPara()
            if (currentList == null) currentList = ArrayList()
            if (ul != null) {
                val depth = ul.groupValues[1].length / 2
                currentList!!.add(MdListItem(depth, "•", false, ul.groupValues[3]))
            } else if (ol != null) {
                val depth = ol.groupValues[1].length / 2
                currentList!!.add(MdListItem(depth, ol.groupValues[2], true, ol.groupValues[3]))
            }
        } else {
            flushList()
            if (para.isNotEmpty()) para.append('\n')
            para.append(raw)
        }
        i++
    }
    flushList()
    flushPara()
    return if (hasRich) chunks else null
}
