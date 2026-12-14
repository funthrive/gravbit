package cn.funthrive.gravbit.ui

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
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role as SemanticRole
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/** 聊天主界面：卡片式会话抽屉（DeepSeek 同款跟手推拉）+ 消息流 + 输入区 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ChatScreen(shareMessageSelection: MutableState<ShareMessageSelection?>) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
    // Round 4：官方留 ~15-20% 底层露边→86% 收窄到 80%
    val drawerWidthPx = screenWidthPx * 0.80f
    // 抽屉进度 0=主页 1=列表全开；主页常驻不消失，卡片浮层推开，右侧始终留一条边
    val progress = remember { Animatable(0f) }
    // 卡片水平行程=抽屉宽+右侧 12px 露边；手指位移按这个行程换算才是 1:1
    val dragRange = drawerWidthPx + 12f
    // restricted pointer scope 不能直接 snapTo；单消费者按最新目标顺序应用，避免每事件 launch 竞态
    val dragFlow = remember { kotlinx.coroutines.flow.MutableStateFlow<Float?>(null) }
    LaunchedEffect(Unit) {
        dragFlow.collectLatest { target ->
            if (target != null) {
                progress.snapTo(target)
            }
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

    // R9 追补-1 属主裁决"就是一个动画"：开/关同一 spring 曲线单驱动，初速连续=fling 手感
    fun settleTo(target: Float, velocityNorm: Float = 0f) {
        scope.launch {
            progress.animateTo(
                target,
                spring(stiffness = 400f, dampingRatio = 0.92f),
                initialVelocity = velocityNorm,
            )
        }
    }

    // 拖拽共享逻辑（修复 M4b 回归）：不能用 Modifier.draggable 挂卡片全宽——
    // 实测它会抢抽屉内部所有 clickable 的 tap（新对话/齿轮/头像行全失效）。
    // 改 exclusive pointerInput：先 awaitPointerEvent 看第一手，等孩子先 claim；
    // 之后只认**水平** touch-slop（纯竖直/纯点击永不 consume，交还列表滚动与按钮）。
    // 位移跟手 snapTo，松手按速度+位置 settle（官方手感不变）。
    fun Modifier.cardDrag(source: String = "card"): Modifier = pointerInput(Unit) {
        awaitEachGesture {
            // 从列表行/按钮上起手也要能转成抽屉拖拽：down 允许被子 View 消费
            val down = awaitFirstDown(requireUnconsumed = false)
            // pointer 坐标是卡片本地坐标；卡片自身在平移/缩放，必须换回屏幕坐标，否则会反馈抖动
            fun screenX(localX: Float): Float = when (source) {
                "CARD" -> localX + (progress.value - 1f) * dragRange
                "HOME" -> screenWidthPx / 2f + (localX - screenWidthPx / 2f) * (1f - 0.04f * progress.value)
                else -> localX
            }
            var active = false
            var lastX = screenX(down.position.x)
            var startX = lastX
            var startProgress = progress.value
            var vPx = 0f
            var lastT = System.nanoTime()
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (active) {
                        dragFlow.value = null
                        val target = when {
                            vPx > 900f -> 1f
                            vPx < -900f -> 0f
                            else -> if (progress.value >= 0.5f) 1f else 0f
                        }
                        settleTo(target, vPx / dragRange)
                    }
                    break
                }
                val dxTotal = change.position.x - down.position.x
                if (!active) {
                    // #245 手势仲裁规则②③：按下时横向滚动内容（表格/代码块/附件行）不在最左=已认领本次手势，
                    // 抽屉全程退出——即使内容滚到左缘也不接力，就地停止；内容在最左时 claimed=false，
                    // 右滑照常拉出抽屉（规则①）
                    if (HScrollClaim.claimed) break
                    // R11-4 属主仲裁：初动方向判定——与水平轴夹角 ≤30°（|dy| ≤ |dx|·tan30°≈0.577）才由横向接管；
                    // 与垂直轴 ≤60° 或中间带一律垂直优先（交还列表滚动），消除左右滑与上下滚冲突
                    val dyTotal = change.position.y - down.position.y
                    val horizontalEnough = abs(dyTotal) <= abs(dxTotal) * 0.577f
                    if (abs(dxTotal) > viewConfiguration.touchSlop && horizontalEnough) {
                        active = true
                        startX = screenX(change.position.x)
                        startProgress = progress.value
                        lastX = startX
                    } else {
                        continue
                    }
                }
                val x = screenX(change.position.x)
                val dx = x - lastX
                lastX = x
                val now = System.nanoTime()
                val dt = ((now - lastT) / 1e9f).coerceAtLeast(0.001f)
                lastT = now
                vPx = dx / dt
                change.consume()
                // 绝对映射：手指总位移 / 卡片总行程；不再每个事件 launch 协程读旧 progress
                val target = (startProgress + (x - startX) / dragRange).coerceIn(0f, 1f)
                dragFlow.value = target
            }
        }
    }

    BackLayer("drawer", 10) {
        if (backEnabled) { settleTo(0f); true } else false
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
        GravitToast.show("已置顶")
        selMode = false; selectedIds.clear()
        // R22：批量编辑完成→变更会话 push-chunk（platform）
        if (!cn.funthrive.gravbit.data.ByokStore.isByok && ids.isNotEmpty()) {
            scope.launch { cn.funthrive.gravbit.net.Sync.pushSessions(AppChat.storeForSync(), ids) }
        }
    }
    fun bulkDelete() {
        val n = selectedIds.size
        selectedIds.toList().forEach { AppChat.delete(it) }
        GravitToast.show("已删除 " + n + " 组对话")
        selMode = false; selectedIds.clear()
    }

    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { chatCoordinates = it }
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
        // 主页常驻；推进中 iOS 式推后缩放+圆角（官方=底层右侧露边带圆角，对照 05fa4a06）
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    shape = SafeRoundedShape((22 * progress.value).coerceAtLeast(0f).dp)
                    clip = true
                    scaleX = 1f - 0.04f * progress.value
                    scaleY = 1f - 0.04f * progress.value
                },
        ) {
            // R6-6：内容层同款 exclusive 水平手势——先让孩子 claim（点击/竖滑永不 consume），
            // 水平超 slop 且为主方向才接管开合抽屉；跟手位移由 progress 单源驱动（列表+主页+scrim 同帧联动）
            Box(
                Modifier
                    .fillMaxSize()
                    .cardDrag("HOME"),
            ) {
                HomeContent(
                    onMenu = { settleTo(1f) },
                    drawerVisible = drawerVisible,
                    shareMessageSelection = shareMessageSelection,
                    onMessageViewportPositioned = { messageViewport = it },
                )
            }
        }

        // 遮罩：仅在推进中出现；点击关闭；
        // R7-①：挂同款 exclusive 水平手势=左滑关闭全程跟手（属主批评"划完才播动画"根因=
        // 打开态下右侧露边被遮罩吃掉 touch，此前只有 tap 无 drag；现拖动位移连续+松手 settle）
        if (scrimVisible) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(Color.Black.copy(alpha = 0.36f * progress.value)) }
                    .cardDrag("SCRIM")
                    .pointerInput(Unit) { detectTapGestures { settleTo(0f) } }
            )
        }

        // 卡片抽屉：圆角+阴影+右边留白，跟手平移
        ChatDrawerPanel(
            width = with(density) { drawerWidthPx.toDp() },
            modifier = Modifier
                .graphicsLayer { translationX = (progress.value - 1f) * (drawerWidthPx + 12f) }
                .cardDrag("CARD"),
        ) {
            SessionsDrawer(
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
                    // #163：snap 关抽屉 + 无转场切 Account，避免中间露出 Home 一帧。
                    scope.launch {
                        progress.snapTo(0f)
                        Session.navigateInstant(Screen.Account)
                    }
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
                title = { Text("导入 DeepSeek 分享") },
                text = {
                    if (shareGuideVisible) {
                        Text("1. 在 DeepSeek 客户端长按要分享的对话\n2. 点击「分享」\n3. 全选并复制链接")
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
                                Text("正在读取分享…", style = MaterialTheme.typography.bodySmall)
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
                                        GravitToast.show(if (result.changed) "已导入并打开" else "已打开已有会话")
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
                    ) { Text(if (shareGuideVisible) "知道了" else "导入") }
                },
                dismissButton = if (shareGuideVisible) null else {
                    { TextButton(enabled = !shareImportBusy, onClick = dismiss) { Text("取消") } }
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
                        Text(target.title ?: "新对话", style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.padding(start = 16.dp, bottom = 10.dp))
                        SheetActionRow(
                            label = if (target.pinned) "取消置顶" else "置顶",
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcPin(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            AppChat.setPinned(target.id, !target.pinned)
                            longPressId = null
                        }
                        SheetActionRow(
                            label = "重命名",
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            renameId = target.id
                            renameDraft = target.title ?: ""
                            longPressId = null
                        }
                        SheetActionRow(
                            label = "多选",
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            selMode = true
                            selectedIds.clear()
                            selectedIds.add(target.id)
                            longPressId = null
                        }  // Round 5：多选态=选择对话标题+日期分组头+平铺动作条
                        SheetActionRow(
                            label = "删除",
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
                title = { Text("重命名会话") },
                text = {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it.take(80) },
                        singleLine = true,
                        placeholder = { Text("会话名称") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val id = renameId
                        renameId = null
                        if (id != null) AppChat.rename(id, renameDraft)
                    }) { Text("保存") }
                },
                dismissButton = {
                    TextButton(onClick = { renameId = null }) { Text("取消") }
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
                    ) { Text("打开原文") }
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
                                att.state = "failed"; att.error = err ?: "上传失败"
                                att.rev.intValue += 1
                            }
                        } catch (e: Exception) {
                            att.state = "failed"
                            att.error = e.message ?: "上传失败"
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
                                "修改输入",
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
                                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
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
                                                "failed" -> "✗ " + (att.error.ifBlank { "失败" }).take(12)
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
                            CapsuleToggle("深度思考", SettingsStore.thinking, {
                                Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Thinking, contentDescription = null, modifier = Modifier.size(16.dp))
                            }) {
                                SettingsStore.updateThinking(!SettingsStore.thinking)
                            }
                            CapsuleToggle("联网搜索", SettingsStore.search, {
                                Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Globe, contentDescription = null, modifier = Modifier.size(16.dp))
                            }) {
                                SettingsStore.updateSearch(!SettingsStore.search)
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { BlockSelectState.close(); editPicker.launch("image/*") }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.Add, contentDescription = "添加图片", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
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
                                        contentDescription = "发送",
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

        // R14：首次使用且本地无历史 → 「从 DeepSeek 导入历史」引导（一次性；永久入口=设置→数据控制）
    val firstRunCtx = LocalContext.current
    var showImportPrompt by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!cn.funthrive.gravbit.data.FirstRun.importTutorialDone(firstRunCtx) && AppChat.sessions.isEmpty()) {
            showImportPrompt = true
        }
    }
    LaunchedEffect(showImportPrompt) {
        if (showImportPrompt) BlockSelectState.close()
    }
    if (showImportPrompt) {
        ImportTutorialPrompt(
            onLater = {
                cn.funthrive.gravbit.data.FirstRun.markImportTutorialDone(firstRunCtx)
                showImportPrompt = false
            },
            onImport = {
                cn.funthrive.gravbit.data.FirstRun.markImportTutorialDone(firstRunCtx)
                showImportPrompt = false
                Session.navigate(Screen.ImportTutorial)
            },
        )
    }

    // Round 4 深色胶囊 Toast 已上移 AppRoot（全局唯一 host）

        // 定案：不做左缘滑开区——实验证实顶栏 draggable 盖汉堡会吃点击，且模拟器/真机左缘
        // 均被系统返回手势劫持（swipe 直接退 App）。开=汉堡（动画 180ms），关=卡片左滑/点遮罩/返回键。


    }
}

/**
 * #245 手势仲裁（属主定案三规则）：表格/代码块等横向滚动容器在**按下那一刻**记录 scroll 值定归属——
 * ① 已在最左（==0）→ 不认领，右滑放行给抽屉手势；② 不在最左（>0）→ 认领整次手势，
 * cardDrag 侧据此全程退出（即使内容滚动中到达左缘也不接力给抽屉=规则③，就地停止）。
 * 用 down 时刻取值而不是消费判定，绕开 overscroll 在边缘也会 consume 的语义歧义。
 */
object HScrollClaim {
    var claimed by androidx.compose.runtime.mutableStateOf(false)
}

/** 挂在横向滚动容器上：down 记归属、全部手指抬起后复位。不消费任何事件。 */
fun Modifier.hScrollClaim(state: ScrollState): Modifier = pointerInput(state) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        HScrollClaim.claimed = state.value > 0f
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            if (event.changes.none { it.pressed }) break
        }
        HScrollClaim.claimed = false
    }
}

internal data class ShareMessageSelection(val sessionId: String, val groupIds: Set<Long>)

/** 主页内容：顶栏（汉堡+品牌+模型）+ 消息流/欢迎页 + 输入区 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeContent(
    onMenu: () -> Unit,
    drawerVisible: Boolean,
    shareMessageSelection: MutableState<ShareMessageSelection?>,
    onMessageViewportPositioned: (Rect) -> Unit,
) {
    val session = AppChat.activeSession()
    val streamingMessageId = session?.takeIf { AppChat.streamingId == it.id }?.currentMessageId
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
        if (prevStream != null && cur == null && cn.funthrive.gravbit.data.AutoRead.enabled) {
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
                    title = { Text("选择要分享的问答", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = { shareSelection = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "取消选择")
                        }
                    },
                    actions = {
                        TextButton(
                            enabled = shareGroups.isNotEmpty(),
                            onClick = {
                                shareSelection = shareSelection?.copy(groupIds = if (allSelected) emptySet() else shareGroups.keys)
                            },
                        ) { Text(if (allSelected) "取消全选" else "全选") }
                    },
                )
            } else {
                // 汉堡显式入口：家人用户不依赖边缘手势（系统返回手势占左缘）
                ChatTopBar(
                    onMenu = onMenu,
                    onNew = { AppChat.enterNewChat() },
                    title = { StatusCapsules(onBalanceClick = { Session.navigate(Screen.Account) }, showPeak = true) },
                    actions = { AutoReadButton() },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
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
                        "自带 Key 模式生成中：请保持前台；切后台或断开本机连接可能中断。",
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
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已选 $selectedCount 组", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onPreview, enabled = selectedCount > 0) {
                cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("预览分享")
            }
        }
    }
}

/* ── 错误横幅（402 引导充值等） ── */

@Composable
private fun ErrorBanner(code: String, message: String, onDismiss: () -> Unit) {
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
                when (code) {
                    "INSUFFICIENT_BALANCE" -> "余额不足，请充值"
                    "RATE_LIMITED" -> message.ifBlank { "操作过于频繁，请稍后再试" }
                    else -> message.ifBlank { "出错了，请稍后重试" }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (code == "INSUFFICIENT_BALANCE") {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
                modifier = Modifier.weight(1f),
            )
            if (code == "INSUFFICIENT_BALANCE") {
                TextButton(onClick = {
                    onDismiss()
                    Session.navigate(Screen.Account)
                }) { Text("去充值") }
            } else {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", modifier = Modifier.size(16.dp))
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
    val uri = LocalUriHandler.current
    val dark = cn.funthrive.gravbit.ui.theme.LocalGravbitDark.current
    val tone = notice?.color ?: "gray"
    val dismissible = notice?.closePill == true
    val (bg, fg) = cn.funthrive.gravbit.ui.theme.gravbitBusyPalette(tone)
    val text = when {
        message.isBlank() -> "服务器繁忙，请稍后再试"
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
                        "关闭",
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
    val enabled = cn.funthrive.gravbit.data.AutoRead.enabled
    // R16-5①：斜线动态消失/出现（滑出+淡出，非静态切换）
    val slash by animateFloatAsState(if (enabled) 0f else 1f, tween(220), label = "autoReadSlash")
    IconButton(onClick = {
        cn.funthrive.gravbit.data.AutoRead.enabled = !enabled
        GravitToast.show(if (!enabled) "已开启自动朗读" else "已关闭自动朗读", 1500)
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
    val ringColor = MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
        shadowElevation = 3.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.size(36.dp).semantics {
            if (refreshing) contentDescription = "正在刷新"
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
    onOpen: (String) -> Unit, onNew: () -> Unit, onAccount: () -> Unit, onLongPress: (String) -> Unit,
    onEnterSelect: () -> Unit,
    selMode: Boolean, selected: List<String>, onToggle: (String) -> Unit,
    onSetSelected: (String, Boolean) -> Unit, onSelectAll: () -> Unit,
    onExitSelect: () -> Unit, onBulkPin: () -> Unit, onBulkDelete: () -> Unit, onBulkShare: () -> Unit,
    onShareImport: () -> Unit,
) {
    // Round 3 抽屉定案：搜索改整页入口（官方=非侧栏内嵌）；列表=置顶优先+更新时间（AppChat.sortSessions）
    // #240：targetSdk 35 强制 edge-to-edge——抽屉整页需自行避让状态栏/导航栏，搜索框与状态栏保持 12dp 舒适间距
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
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
                        .semantics { contentDescription = "导入 DeepSeek 分享" },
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
                        .semantics { contentDescription = "多选" },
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
                d <= 0L -> "今天"
                d == 1L -> "昨天"
                d <= 7L -> "7 天内"
                else -> "更早"
            }
        }
        val order = listOf("今天", "昨天", "7 天内", "更早")
        val grouped: List<Pair<String?, List<cn.funthrive.gravbit.chat.ChatSession>>> =
            AppChat.sessions.groupBy { bucket(Archive.parseIso(it.updatedAt)) }
                .toList().sortedBy { order.indexOf(it.first) }
        val firstGroupHeader = grouped.firstOrNull()?.first
        val listScroll = rememberScrollState()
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
        Column(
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
                .verticalScroll(listScroll)
                .graphicsLayer { translationY = listShiftPx },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            var lastHeader: String? = null
            for ((header, list) in grouped) {
                if (header != null && header != lastHeader) {
                    lastHeader = header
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
                            Box(
                                Modifier.size(30.dp).clip(CircleShape)
                                    .clickable { onSelectAll() },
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
                                Icon(Icons.Filled.Close, contentDescription = "退出多选", modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            @Suppress("NAME_SHADOWING")
            for (s in list) {
                // R17（令#009/#011）：抽屉行=勾选(多选态)/标题（+置顶星）+右侧已用 token；无头像/日期/摘要
                val sel = selMode && selected.contains(s.id)
                val metrics = remember(s.id) { SessionRowMetrics() }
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
                            val offset = (metrics.layoutScroll - listScroll.value) + (listShiftPx - metrics.layoutPull)
                            val rowTop = metrics.layoutTop + offset
                            val viewportTop = listBoxOrigin.y
                            val circleY = SessionSelectionGeometry.visibleCircleY(
                                rowTop,
                                metrics.layoutContentTop + offset,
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
                            metrics.layoutTop = it.positionInRoot().y
                            metrics.layoutScroll = listScroll.value.toFloat()
                            metrics.layoutPull = listShiftPx
                            rowBounds[s.id] = it.boundsInRoot()
                        }
                        .padding(vertical = 1.dp)
                        .clip(SafeRoundedShape(14.dp))
                        .background(
                            androidx.compose.animation.animateColorAsState(
                                targetValue = if (sel) cn.funthrive.gravbit.ui.theme.gravbitPillIdleBg() else Color.Transparent,
                                animationSpec = tween(160),
                                label = "selRowBg",
                            ).value,
                        )
                        .combinedClickable(
                            onClick = { if (selMode) onToggle(s.id) else onOpen(s.id) },
                            onLongClick = { if (!selMode) onLongPress(s.id) },
                        )
                        .semantics { if (selMode) this.selected = sel }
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
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { metrics.layoutContentTop = it.positionInRoot().y },
                    ) {
                        if (s.pinned) {
                            Icon(Icons.Filled.Star, contentDescription = "已置顶", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(5.dp))
                        }
                        ChatHistoryTitle(s.title ?: "新对话", Modifier.weight(1f))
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
            if (AppChat.sessions.isEmpty()) {
                Text(
                    "还没有对话",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        // R19（令#013）：列表底部渐变遮罩（滚入 footer 前渐隐，非硬切）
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
                    if (cn.funthrive.gravbit.net.Updater.showRedDot) cn.funthrive.gravbit.ui.UpdaterPrompt.show()
                    else onAccount()
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                val av = cn.funthrive.gravbit.net.AvatarCache.avatar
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
                if (cn.funthrive.gravbit.net.Updater.showRedDot) {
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
                if (cn.funthrive.gravbit.data.ByokStore.isByok) "自带 Key 模式" else Session.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        IconButton(
            onClick = { Session.navigate(Screen.Settings) },
            modifier = Modifier.size(40.dp).semantics { contentDescription = "设置" },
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
                    "置顶",
                    { cn.funthrive.gravbit.ui.icons.IconLine.IcPin(Modifier.size(20.dp), color = if (selected.isEmpty()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface) },
                    selected.isNotEmpty(),
                    MaterialTheme.colorScheme.onSurface,
                ) { onBulkPin() }
                Box(Modifier.width(0.6.dp).height(22.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)))
                BarAction(
                    Modifier.weight(1f),
                    "分享",
                    { cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(20.dp), color = if (selected.isEmpty()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface) },
                    selected.isNotEmpty(),
                    MaterialTheme.colorScheme.onSurface,
                ) { onBulkShare() }
                Box(Modifier.width(0.6.dp).height(22.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)))
                BarAction(
                    Modifier.weight(1f),
                    "删除",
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
    // #137 F4：订阅会话整表替换信号（409 恢复），不依赖外层 sessions 交换间接触发。
    @Suppress("UNUSED_VARIABLE") val sessionRevision = session.revision
    // 列表快照：消息可能由 IO 协程增删（发送/停止/重新生成/409 恢复），
    // LazyColumn 的 count 与 content 必须读同一份不可变快照，否则会在测量期
    // 出现 IndexOutOfBounds（count=4 而列表已被 clear 成 3）。
    val messages = session.messages.toList()
    // 打开会话时直接从末条起排，避免首帧从顶部再跳到底部
    val listState = remember(session.id) {
        androidx.compose.foundation.lazy.LazyListState(
            firstVisibleItemIndex = messages.lastIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = 0,
        )
    }
    val streaming = AppChat.streamingId == session.id
    val streamingMessageId = session.currentMessageId.takeIf { streaming }
    val versionKey = messages.sumOf { it.fragments.size * 31L + it.id } + messages.size
    val scope = rememberCoroutineScope()
    val listDensity = LocalDensity.current
    // 流式滚动状态：默认不追底；发送时把用户消息顶到上方并留白；越界显示下箭头/加载胶囊
    var tracking by remember(session.id) { mutableStateOf(false) }
    var overflowing by remember(session.id) { mutableStateOf(false) }
    var lastAnchoredUserId by remember(session.id) { mutableStateOf<Long?>(null) }
    val dragging by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if (dragging) tracking = false }
    suspend fun stickToBottom() {
        if (messages.isEmpty()) return
        val last = messages.lastIndex
        listState.scrollToItem(last)
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.lastOrNull { it.index == last } ?: return
        val overflow = item.offset + item.size - info.viewportEndOffset
        if (overflow > 0) listState.scrollBy(overflow.toFloat())
    }
    LaunchedEffect(session.id) { if (!streaming) stickToBottom() }
    // 越界检测：只看消息末条，忽略尾部留白
    LaunchedEffect(listState, messages.size, streaming) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = messages.lastIndex
            if (last < 0) false else {
                val item = info.visibleItemsInfo.lastOrNull { it.index == last }
                item == null || item.offset + item.size > info.viewportEndOffset + 8
            }
        }.collect { overflowing = it }
    }
    // 发送后：把新用户消息顶到列表上方，下面留白；不自动追底
    LaunchedEffect(streaming, messages.size) {
        if (streaming) {
            val idx = messages.indexOfLast { it.role == Role.USER }
            if (idx >= 0) {
                val uid = messages[idx].id
                if (uid != lastAnchoredUserId) {
                    lastAnchoredUserId = uid
                    tracking = false
                    withFrameNanos { }
                    listState.animateScrollToItem(idx, scrollOffset = 0)
                }
            }
        }
    }
    // 点击胶囊后的平滑跟踪：目标=末条底部上方留 gap，速度做加速度限幅，避免逐行生成时“猛冲-停顿”。
    LaunchedEffect(tracking, streaming) {
        if (!tracking) return@LaunchedEffect
        val maxV = with(listDensity) { 9.dp.toPx() }
        val accel = with(listDensity) { 1.4.dp.toPx() }
        val gap = with(listDensity) { 10.dp.toPx() }
        var velocity = 0f
        var lastFrame = 0L
        while (tracking) {
            val now = withFrameNanos { it }
            if (lastFrame == 0L) lastFrame = now
            val dt = ((now - lastFrame) / 16_666_667f).coerceIn(0.5f, 2.0f)
            lastFrame = now
            val last = messages.lastIndex
            if (last < 0) {
                tracking = false
                break
            }
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.lastOrNull { it.index == last }
            // error>0 表示末条底部仍在视口下方（包含留白 gap），需要继续向下滚。
            val error = if (item == null) maxV
            else (item.offset + item.size - info.viewportEndOffset).toFloat() + gap
            val desired = (error * 0.16f).coerceIn(-maxV, maxV)
            velocity += (desired - velocity).coerceIn(-accel * dt, accel * dt)
            if (kotlin.math.abs(velocity) > 0.05f) {
                listState.scrollBy(velocity * dt)
            }
            if (!streaming && kotlin.math.abs(error) < 0.5f && kotlin.math.abs(velocity) < 0.2f) {
                tracking = false
            }
        }
    }
    val tailSpace = (LocalConfiguration.current.screenHeightDp * 0.52f).dp
    val showCapsule = overflowing && !tracking
    // 项1：会话内来源表（正文小数字 chips 与「搜索结果」弹层序号同源=官方 s_041）
    val sessionResults = remember(versionKey) {
        messages.asSequence().flatMap { it.fragments.asSequence() }
            .filterIsInstance<Fragment.ToolSearch>()
            .flatMap { it.results.asSequence() }.distinctBy { it.url }.toList()
    }
    val citeIndexOf: (String) -> Int = { url ->
        sessionResults.indexOfFirst { it.url == url } + 1
    }
    Box(modifier) {
        // #248：选态下滚动开始→自动隐藏菜单（选区保持，140/110ms 同款动画由 visible 驱动）
        LaunchedEffect(listState) {
            snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                if (scrolling && BlockSelectState.msgId != null) BlockSelectState.menuHidden = true
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            if (e.changes.any { it.pressed }) tracking = false
                        }
                    }
                },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(messages, key = { it.id }) { m ->
                val sharing = selectedGroups != null
                val groupId = messageGroupIds[m.id]
                val toggleShareGroup by rememberUpdatedState(onToggleShareGroup)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    if (sharing) {
                        if (groupId == null) {
                            Spacer(Modifier.width(48.dp))
                        } else {
                            ShareMessageCheckbox(
                                checked = groupId in selectedGroups.orEmpty(),
                                label = if (m.role == Role.USER) "提问所属问答组" else "回答所属问答组",
                                onToggle = { onToggleShareGroup(groupId) },
                                modifier = Modifier.offset {
                                    val layout = listState.layoutInfo
                                    val item = layout.visibleItemsInfo.firstOrNull { it.key == m.id }
                                    val y = if (item == null) 0 else (layout.viewportStartOffset - item.offset)
                                        .coerceIn(0, (item.size - 48.dp.roundToPx()).coerceAtLeast(0))
                                    IntOffset(0, y)
                                },
                            )
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        MessageRow(
                            m,
                            streaming = m.id == streamingMessageId,
                            isLast = m.id == messages.lastOrNull()?.id,
                            citeIndexOf = citeIndexOf,
                            sessionResults = sessionResults,
                            sharing = sharing,
                            onShare = groupId?.let { id -> { onEnterShareMode(id) } },
                        )
                        if (sharing) {
                            Box(Modifier.matchParentSize().pointerInput(groupId) {
                                detectTapGestures { if (groupId != null) toggleShareGroup(groupId) }
                            })
                        }
                    }
                }
            }
            if (streaming) {
                item(key = "tail-space") { Spacer(Modifier.height(tailSpace)) }
            }
        }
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
                    .size(32.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = {
                            if (streaming) {
                                tracking = true
                            } else {
                                scope.launch { stickToBottom() }
                            }
                        },
                        // 消费长按，避免松手时当成点按跳到最后一条。
                        onLongClick = {},
                    ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (streaming) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 1.8.dp,
                        )
                    } else {
                        Text("↓", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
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
    sessionResults: List<SearchResult> = emptyList(),
    sharing: Boolean,
    onShare: (() -> Unit)?,
) {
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
                                    GravitToast.show("该附件已用于会话分析，暂不支持下载", 2600)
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
                    title = { Text("查看 PDF 分片") },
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
                                    Text("第 ${index + 1} 部分")
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { partsToOpen = null }) { Text("关闭") } },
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
    @Suppress("UNUSED_VARIABLE") val revTick = m.rev.intValue
    // R11：消息级来源（角标编号=搜索结果序号，与「N 个网页」弹层同源；仅供本消息解析使用）
    val msgResults = m.fragments.filterIsInstance<Fragment.ToolSearch>().flatMap { it.results }.distinctBy { it.url }
    val msgCites = m.fragments.filterIsInstance<Fragment.Response>().flatMap { it.citations }.distinctBy { it.url }
    // #137 D1：resolver 只依赖结果数量；缓存后 MarkdownText 的 remember 才能命中。
    val citeResolver: (Int) -> String? = remember(msgResults.size) {
        { n -> if (n in 1..msgResults.size) n.toString() else null }
    }
    val parentUser = AppChat.activeSession()?.messages?.firstOrNull { it.id == m.parentId }
    val varA = parentUser?.let { pu -> pu.variants.getOrNull(MsgVariantState.current(pu))?.a }
    val thoughtStyle = MaterialTheme.typography.bodySmall
    val responseStyle = MaterialTheme.typography.bodyMedium
    val renderedFragments = HashMap<Int, List<ResponseBlock>>()
    for ((index, fragment) in m.fragments.withIndex()) {
        when (fragment) {
            is Fragment.Think -> if (fragment.content.isNotBlank()) {
                renderedFragments[index] = key(index) { prepareResponseBlocks(fragment.content, thoughtStyle) }
            }
            is Fragment.Response -> if (fragment.content.isNotBlank()) {
                renderedFragments[index] = key(index) {
                    val cites = fragment.citations.mapIndexed { i, citation ->
                        (fragment.citePositions.getOrNull(i) ?: Int.MAX_VALUE) to
                            (citeIndexOf(citation.url).takeIf { it > 0 }?.toString() ?: (i + 1).toString())
                    }
                    prepareResponseBlocks(varA ?: fragment.content, responseStyle, cites, citeResolver)
                }
            }
            else -> Unit
        }
    }
    val selectionPlan = remember(m.id, revTick, renderedFragments) {
        assistantSelectionPlan(
            m,
            renderedFragments.mapValues { (_, blocks) -> blocks.mapNotNull { it.selectionText } },
        )
    }
    fun showCitation(n: Int) {
        val result = msgResults.getOrNull(n - 1)
        val citation = msgCites.getOrNull(n - 1)
        when {
            result != null -> SourcePanelState.show(n, result.title, result.siteName, result.url, result.snippet)
            citation != null -> SourcePanelState.show(n, citation.title, null, citation.url, citation.citedText)
        }
    }
    LaunchedEffect(m.id, selectionPlan.blocks, BlockSelectState.msgId == m.id) {
        BlockSelectState.updateDocument(m.id, selectionPlan.blocks)
    }
    Column(
        modifier = Modifier.fillMaxWidth().conversationTextGestures(
            m.id,
            selectionPlan.blocks,
            enabled = !sharing,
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
        for ((idx, f) in m.fragments.withIndex()) {
            when (f) {
                is Fragment.Think -> {
                    // R13：标题行即时出现（空内容也显示）；仅尾块处于流式展开态，之前的思考块完成即收起
                    val tailStreaming = streaming && m.status == MsgStatus.WIP &&
                        idx == m.fragments.lastIndex && f.elapsedSecs == null
                    if (f.content.isNotBlank() || tailStreaming) {
                        val blocks = renderedFragments[idx].orEmpty()
                        key(idx) {
                            ThinkBlock(
                                f, streaming = tailStreaming,
                                blocks = blocks,
                                selectionBinding = if (!sharing && blocks.any { it.selectionText != null }) {
                                    TextSelectionBinding(m.id, selectionPlan.startFor(idx))
                                } else null,
                            )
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
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                selectionBinding = if (sharing) null else TextSelectionBinding(m.id, selectionPlan.startFor(idx)),
                                streaming = m.status == MsgStatus.WIP,
                                citeResolver = citeResolver,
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
        // 项1 官方 s_046：一条回答末尾=单个「N 个网页」胶囊（N=本次搜索返回结果总数），非逐引用计数
        if (msgResults.isNotEmpty() || msgCites.isNotEmpty()) {
            CitationCapsule(msgCites, msgResults)
        }
        if (streaming && m.status == MsgStatus.WIP && AppChat.recoveringAnswer) {
            Text(
                "正在同步回答",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        } else if (streaming && m.status == MsgStatus.WIP) {
            BusyMark(modifier = Modifier.padding(top = 6.dp).size(16.dp))
        }
        if (!streaming && m.status == MsgStatus.INCOMPLETE) {
            Text(
                if (m.stopRequested) "已停止" else "回答未完成",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // #124：每条 assistant 消息尾部 AI 生成标识（流式/停止/重新生成后均保留）
        Text(
            "内容由 AI 生成，仅供参考",
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.padding(top = 6.dp),
        )
        // 操作行：复制 / 重新生成（最后一条且非流式）
        if (!sharing) MessageMenu(m, isUser = false, onShare = onShare)
        if (!sharing && !streaming && isLast) {
            // R9-3(f_002)：复制/赞/踩/朗读/分享 左排，重新生成居最右大间隔分离
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon("复制", { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }) {
                    clipboard.setText(AnnotatedString(ChatSanitize.sanitize(Archive.replyText(m))))
                    GravitToast.show("已复制")
                }
                // 属主令：赞/踩移除（图标+toast 全删）
                ActionIcon("朗读", {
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
                    ActionIcon("分享", { cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(17.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }, onClick = onShare)
                }
                Spacer(Modifier.weight(1f))
                val canRegen = m.status == MsgStatus.FINISHED || m.status == MsgStatus.INCOMPLETE || m.status == MsgStatus.FAILED
                if (canRegen) {
                    ActionIcon("重新生成", { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }, size = 36.dp) {
                        // R9-3 替换语义：regenerate=移除原回答+原位重生成（R16-2：不新增用户气泡/不二次发送）
                        AppChat.regenerate(m.id, SettingsStore.model, SettingsStore.thinking, SettingsStore.search)
                        GravitToast.show("已重新生成")
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkBlock(
    f: Fragment.Think,
    blocks: List<ResponseBlock>,
    streaming: Boolean = false,
    selectionBinding: TextSelectionBinding? = null,
) {
    val messageId = selectionBinding?.messageId
    val selectableBlocks = blocks.count { it.selectionText != null }
    var open by rememberSaveable { mutableStateOf(streaming || !SettingsStore.thinkAutoCollapse) }
    var touched by rememberSaveable { mutableStateOf(false) }
    // R49（#043）：流式期展开；结束后按「思考内容自动折叠」设置收起/保持展开；手动操作后不再覆盖
    LaunchedEffect(streaming, cn.funthrive.gravbit.data.SettingsStore.thinkAutoCollapse) {
        if (!touched) {
            val keepOpen = streaming || !cn.funthrive.gravbit.data.SettingsStore.thinkAutoCollapse
            if (open && !keepOpen && messageId != null && BlockSelectState.msgId == messageId &&
                BlockSelectState.startBlock < selectionBinding.blockIndex + selectableBlocks &&
                selectionBinding.blockIndex <= BlockSelectState.endBlock
            ) BlockSelectState.close()
            open = keepOpen
        }
    }
    Column {
        // R6-4 官方形态：折叠=「已思考（用时 X 秒）」灰字+细 chevron 旋转；展开=缓动（禁硬切）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(SafeRoundedShape(10.dp))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                ) {
                    if (messageId != null && BlockSelectState.msgId == messageId) BlockSelectState.close()
                    touched = true
                    open = !open
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(
                if (streaming && f.elapsedSecs == null) "正在思考"
                else "已思考" + (f.elapsedSecs?.let { "用时 ${it} 秒" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // 官方 s_018：展开=chevron 朝上（⌃），收起=朝右（›）
            val rot by androidx.compose.animation.core.animateFloatAsState(if (open) -90f else 0f, tween(200), label = "thinkChevron")
            Text("›", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.padding(start = 2.dp).graphicsLayer { rotationZ = rot })
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = open,
            enter = androidx.compose.animation.expandVertically(tween(220)) + androidx.compose.animation.fadeIn(tween(200)),
            exit = androidx.compose.animation.shrinkVertically(tween(180)) + androidx.compose.animation.fadeOut(tween(140)),
        ) {
            // R13 官方 v1_20：超长思考=块内滚动+顶缘渐隐；标题行固定不滚
            val maxH = (LocalConfiguration.current.screenHeightDp / 3f).dp
            val thinkScroll = rememberScrollState()
            val tailTolerance = with(LocalDensity.current) { 8.dp.roundToPx() }
            LaunchedEffect(streaming, open, tailTolerance) {
                if (!streaming || !open) return@LaunchedEffect
                // Chunk arrival is faster than a scroll animation. Follow measured layout bounds
                // only while the viewport is at the tail, leaving manual reading in place.
                var previousEnd = thinkScroll.maxValue
                snapshotFlow { thinkScroll.maxValue }.collect { end ->
                    if (end == Int.MAX_VALUE) return@collect
                    val followsTail = previousEnd == Int.MAX_VALUE || previousEnd - thinkScroll.value <= tailTolerance
                    if (end > thinkScroll.value && followsTail && !thinkScroll.isScrollInProgress) {
                        thinkScroll.scrollTo(end)
                    }
                    previousEnd = end
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(max = maxH)) {
                Box(Modifier.fillMaxWidth().verticalScroll(thinkScroll)) {
                    ResponseBody(
                        blocks,
                        MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(start = 26.dp, end = 10.dp, top = 2.dp, bottom = 6.dp),
                        selectionBinding = selectionBinding.takeIf { open },
                        streaming = streaming,
                    )
                    // 等正文完成布局再绘制竖线，公式和表格的子布局不支持固有尺寸测量。
                    Box(Modifier.matchParentSize().padding(start = 14.dp)) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)),
                        )
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .height(18.dp)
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
    // 项2 官方 s_023：思考区内工具行=放大镜+「搜索到 N 个网页」+favicon 三层堆叠，实时插入
    var showSheet by remember(f) { mutableStateOf(false) }
    val label = if (f.results.isNotEmpty()) "搜索到 " + f.results.size + " 个网页"
    else (f.queries.firstOrNull() ?: "搜索").take(18)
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
                FaviconStack(f.results.map { it.url }, size = 14.dp)
            }
        }
    }
    if (showSheet) SearchResultsSheet(f.results, emptyList(), onDismiss = { showSheet = false })
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CitationCapsule(citations: List<Citation>, results: List<SearchResult>) {
    var expand by remember { mutableStateOf(false) }
    val distinct = citations.distinctBy { it.url }
    if (distinct.isEmpty() && results.isEmpty()) return
    val count = if (results.isNotEmpty()) results.size else distinct.size
    val urls = if (results.isNotEmpty()) results.map { it.url } else distinct.map { it.url }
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
        FaviconStack(urls, size = 17.dp)
        Spacer(Modifier.width(7.dp))
        Text("来源 " + count, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (expand) SearchResultsSheet(results, distinct, onDismiss = { expand = false })
}

/** 官方 s_041「搜索结果」底部弹层：favicon+媒体名+日期+序号 / 标题 / 摘要（行可点开原文） */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SearchResultsSheet(results: List<SearchResult>, citations: List<Citation>, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { BlockSelectState.close() }
    val context = LocalContext.current
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val rows: List<SearchResult> = if (results.isNotEmpty()) results else citations.map {
        SearchResult(it.url, it.title ?: it.url, it.citedText, null, null)
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                Text("搜索结果", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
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
                            FaviconDot(r.url, r.siteName, size = 20.dp, ring = false)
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
        if (b == null && !im.fileId.isNullOrBlank()) {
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
    }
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

private fun decodeSampledBytes(bytes: ByteArray, maxPx: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth > 0 && bounds.outHeight > 0 &&
        (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx)
    ) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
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
                    runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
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
    onRemove: () -> Unit,
    onRetry: () -> Unit = {},
    onCancel: () -> Unit = {},
) {
    @Suppress("UNUSED_VARIABLE") val revTick = att.rev.intValue
    val isImage = att.isImage || att.mime.startsWith("image/")
    val bmp = rememberUriThumb(att.localUri, maxPx = 256)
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
        shortFailureText(att.errorCode, att.error, att.splitMode)
    } else ""
    Box(Modifier.width(if (isImage) 74.dp else 182.dp)) {
        Surface(
            shape = shape,
            color = cn.funthrive.gravbit.ui.theme.gravbitRowBg(),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (failed) Modifier.border(1.5.dp, MaterialTheme.colorScheme.error, shape) else Modifier)
                .then(if (failed) Modifier.clickable { onRetry() } else Modifier),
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
                                    "大文件优化中",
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
                                "取消",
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
            // #180：右下角红字直接显示 ≤5 字失败描述，不做胶囊堆叠；点击卡片重试。
            Text(
                failureText,
                color = MaterialTheme.colorScheme.error,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 4.dp),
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
                    Text("上传中", color = Color.White, fontSize = 9.sp)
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
                contentDescription = "移除附件",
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Composer(owner: String, sessionId: String?) {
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

    fun persistComposer() {
        cn.funthrive.gravbit.data.ComposerStore.save(draft)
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
                fileId = p.fileId,
                fileIds = mutableListOf(p.fileId),
                slices = 1,
                state = "ready",
                splitSource = source,
            )
        }
        pending.addAll(at.coerceAtMost(pending.size), parts)
        cn.funthrive.gravbit.data.ComposerStore.deleteLocal(original.localPath)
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
                fileId = fid,
                fileIds = mutableListOf(fid),
                slices = 1,
                state = "ready",
                splitSource = source,
            )
        }
        pending.addAll(at.coerceAtMost(pending.size), tiles)
        cn.funthrive.gravbit.data.ComposerStore.deleteLocal(original.localPath)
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
                throw IllegalStateException("原件已丢失，请移除后重新选择")
            }
            val source = java.io.File(path)
            val declaredBytes = source.length()
            val (directLimit, splitLimit) = activeUploadLimits()
            if (declaredBytes > splitLimit) {
                att.state = "failed"
                att.error = uploadLimitMessage(splitLimit)
                att.errorCode = "FILE_TOO_LARGE"
                att.sizeBytes = declaredBytes.toInt()
                android.util.Log.d(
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
                val byokMode = cn.funthrive.gravbit.data.ByokStore.isByok && cn.funthrive.gravbit.data.ByokStore.hasKey
                val localEligible = if (byokMode) {
                    cn.funthrive.gravbit.chat.LocalPdfSplit.eligibleByok(ctxA, source)
                } else {
                    cn.funthrive.gravbit.chat.LocalPdfSplit.eligible(ctxA, source)
                }
                if (byokMode && !cn.funthrive.gravbit.chat.LocalPdfSplit.eligibleByok(ctxA, source)) {
                    throw IllegalStateException("自带 Key 模式下大文件仅支持 PDF 本地拆分，请压缩到 49MB 以下")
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
                                    throw IllegalStateException(r.message.ifBlank { "上传失败" })
                                }
                            }
                        }
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            attachLocalSplitParts(att, localParts, names, ids, canOpenParts = !byokMode)
                        }
                        android.util.Log.d(
                            "GravbitSplit",
                            "local path ok parts=" + ids.size + " ms=" + (System.currentTimeMillis() - t0) + " name=" + att.name,
                        )
                        return
                    }
                    att.splitOptimizing = false
                    if (byokMode) {
                        // BYOK 无云拆：本地失败只能明确提示（不静默回退到不可用的云拆）
                        throw IllegalStateException("本地拆分失败，请压缩到 49MB 以下后重试")
                    }
                    // #277 派工 4：平台模式本地拆失败回退云拆，非阻塞提示不打断
                    GravitToast.show("本地拆分不可用，改用云端拆分", 2200)
                    android.util.Log.d("GravbitSplit", "local split unavailable -> fallback gate name=" + att.name)
                }
                // #259：本地限流预检——滚动 1h 窗口内已发起 5 次 → 秒拒不发请求（不发白传）
                if (cn.funthrive.gravbit.net.SplitRateLimiter.gate.blocked()) {
                    att.state = "failed"
                    att.error = "请求频繁"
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
                        android.util.Log.d(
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
                    android.util.Log.d(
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
                        android.util.Log.d(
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
                        android.util.Log.d(
                            "GravbitFiles",
                            "upload document fail name=${att.name} bytes=$declaredBytes status=${r.status} code=${r.code}",
                        )
                        throw IllegalStateException(r.message.ifBlank { "上传失败" })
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
            att.error = e.message ?: "上传失败"
            att.progressBytes = 0L
            att.progressTotal = 0L
            android.util.Log.d(
                "GravbitFiles",
                "upload failed name=${att.name} bytes=${att.sizeBytes} status=local err=${att.error}",
            )
            if (att.fromLongText) {
                val raw = runCatching { att.localPath?.let { java.io.File(it).readText() } }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { text = raw }
                    GravitToast.show("长文本附件上传失败，原文已放回输入框", 3000)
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
        att.error = "已取消"
        att.errorCode = "CANCELLED"
        att.splitOptimizing = false
        att.progressBytes = 0L
        att.progressTotal = 0L
        att.rev.intValue += 1
        persistComposer()
        android.util.Log.d("GravbitFiles", "upload cancelled name=" + att.name)
    }

    fun retryPending(att: AttImage) {
        if (att.state != "failed") return
        val path = att.localPath
        if (path.isNullOrBlank() || !java.io.File(path).exists()) {
            GravitToast.show("原件已丢失，请移除后重新选择", 2600)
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
            if (att.localPath != null && java.io.File(att.localPath!!).exists()) {
                if (att.localUri.isNullOrBlank()) att.localUri = Uri.fromFile(java.io.File(att.localPath!!)).toString()
                launchUpload(att) { uploadOne(att) }
            } else {
                att.state = "failed"
                att.error = "原件已丢失，请移除后重新选择"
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
        if (pending.size >= 50) { GravitToast.show("附件已达 50 个上限"); return }
        val id = java.util.UUID.randomUUID().toString().replace("-", "")
        val name = "长文本-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".txt"
        val file = java.io.File(cn.funthrive.gravbit.data.ComposerStore.pendingDir(draft), id + ".txt")
        val bytes = raw.toByteArray(Charsets.UTF_8)
        runCatching { file.writeBytes(bytes) }.onFailure {
            GravitToast.show("长文本转附件失败，原文已保留", 2600); return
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
        if (uri != null && pending.size < 50) {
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
                        android.util.Log.d(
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
                    att.error = e.message ?: "读取附件失败"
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
    val camPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraOpen = true
        } else {
            GravitToast.show("需要相机权限才能拍照，请在系统设置中允许")
        }
    }
    fun launchCamera() {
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
    var listening by remember { mutableStateOf(false) }
    var readyForSpeech by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var voicePartial by remember { mutableStateOf("") }
    var voiceHint by remember { mutableStateOf("") }
    val inputFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val micPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) GravitToast.show("麦克风权限已授予，请再次按住说话")
        else GravitToast.show("需要麦克风权限才能语音输入")
    }
    val speech = remember(ctxA) {
        runCatching {
            val sr = android.speech.SpeechRecognizer.createSpeechRecognizer(ctxA)
            sr.setRecognitionListener(object : android.speech.RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) {
                        readyForSpeech = true
                        if (!holding) {
                            voiceHint = "正在识别…"
                            runCatching { sr.stopListening() }
                        } else {
                            voiceHint = "请说话…"
                        }
                    }
                    override fun onBeginningOfSpeech() {
                        readyForSpeech = true
                        if (!holding) {
                            runCatching { sr.stopListening() }
                        } else {
                            voiceHint = "正在聆听…"
                        }
                    }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { voiceHint = "正在识别…" }
                    override fun onError(error: Int) {
                        listening = false
                        readyForSpeech = false
                        voiceHint = ""
                        val msg = when (error) {
                            android.speech.SpeechRecognizer.ERROR_NO_MATCH,
                            android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没有听清，请重试"
                            android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "需要麦克风权限才能语音输入"
                            android.speech.SpeechRecognizer.ERROR_NETWORK,
                            android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络不可用"
                            android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别忙，请稍后重试"
                            else -> "语音识别失败，请重试"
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
                            GravitToast.show("没有听清，请重试")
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
    }
    DisposableEffect(speech) {
        onDispose { runCatching { speech?.destroy() } }
    }
    fun startVoiceHold() {
        if (listening) return
        if (speech == null || !android.speech.SpeechRecognizer.isRecognitionAvailable(ctxA)) {
            GravitToast.show("当前设备没有可用的语音识别服务")
            return
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctxA, android.Manifest.permission.RECORD_AUDIO)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            micPermLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            return
        }
        voicePartial = ""
        voiceHint = "正在启动…"
        readyForSpeech = false
        listening = true
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { speech?.startListening(intent) }.onFailure {
            listening = false
            voiceHint = ""
            GravitToast.show("语音识别启动失败，请重试")
        }
    }
    fun stopVoiceHold() {
        if (!listening) return
        runCatching { speech?.stopListening() }
    }
    LaunchedEffect(listening) {
        if (!listening) return@LaunchedEffect
        kotlinx.coroutines.delay(6_000)
        if (listening && !readyForSpeech) {
            runCatching { speech?.cancel() }
            listening = false
            voiceHint = ""
            GravitToast.show("语音识别启动超时，请重试")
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
        val ready = pending.filter { it.state == "ready" }
        if (t.isNotBlank() || ready.isNotEmpty()) {
            AppChat.send(t, SettingsStore.model, SettingsStore.thinking, SettingsStore.search, ready)
            text = ""
            pending.clear()
            cn.funthrive.gravbit.data.ComposerStore.clear(draft)
            voiceMode = false
            voicePartial = ""
        }
    }
    val doSend: () -> Unit = {
        if (!streaming) {
            when {
                pending.any { it.state == "uploading" && it.splitOptimizing } -> GravitToast.show("大文件优化中，请稍候")
                pending.any { it.state == "uploading" } -> GravitToast.show("附件正在上传，请稍候")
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
                                .semantics { contentDescription = "按住说话" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (listening) {
                                        voicePartial.ifBlank { voiceHint.ifBlank { "正在聆听…" } }
                                    } else {
                                        "按住说话"
                                    },
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                if (!listening) {
                                    Text(
                                        "按住说话，松开转文字",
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
                        placeholder = "发消息或按住说话",
                        onSend = { if (streaming) AppChat.stop() else doSend() },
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
                            desc = "添加附件",
                            enabled = pending.size < 50 && !streaming,
                            onClick = { showSrcSheet = true },
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        if (voiceMode) {
                            ComposerCircleAction(
                                desc = "切换到键盘",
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
                        } else if (streaming) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.size(40.dp),
                            ) {
                                IconButton(onClick = { AppChat.stop() }) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "停止",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else if (showSend) {
                            ComposerCircleAction(
                                desc = "发送",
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
                                desc = "语音输入",
                                onClick = { voiceMode = true },
                            ) {
                                cn.funthrive.gravbit.ui.icons.IconLine.IcMic(
                                    Modifier.size(21.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
            title = { Text("有图片上传失败") },
            text = { Text("失败的图片不会发送，只发送已就绪的 " + pending.count { it.state == "ready" } + " 张。继续吗？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSendFailed = false
                    sendReady()
                }) { Text("继续发送") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSendFailed = false }) { Text("取消") }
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
                SrcCardRow("拍照", { cn.funthrive.gravbit.ui.icons.IconLine.IcCamera(Modifier.size(22.dp)) }) {
                    showSrcSheet = false
                    launchCamera()
                }
                SrcCardRow("相册", { cn.funthrive.gravbit.ui.icons.IconLine.IcPhoto(Modifier.size(22.dp)) }) {
                    showSrcSheet = false
                    BlockSelectState.close()
                    picker.launch("image/*")
                }
                SrcCardRow("文件", { cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(Modifier.size(22.dp)) }) {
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
        MenuItemRow("复制", { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Copy, null, Modifier.size(18.dp)) }) {
            MsgMenuRequest.clear()
            clipboardForMenu.setText(AnnotatedString(body))
            GravitToast.show("已复制")
        }
        MenuItemRow("选择文本", { cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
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
        if (!isUser) {
            MenuItemRow("朗读", {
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
            if (m.id == lastAssistantId) {
                MenuItemRow("重新生成", { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Refresh, null, Modifier.size(18.dp)) }) {
                    MsgMenuRequest.clear()
                    AppChat.regenerate(m.id, SettingsStore.model, SettingsStore.thinking, SettingsStore.search)
                }
            }
        }
        if (isUser) {
            var confirmHistoryEdit by remember { mutableStateOf(false) }
            MenuItemRow("修改", { cn.funthrive.gravbit.ui.icons.IconLine.IcDoc(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
                val sess = AppChat.activeSession()
                val idx = sess?.messages?.indexOfFirst { it.id == m.id } ?: -1
                val hasLaterUser = idx >= 0 && sess!!.messages.drop(idx + 1).any { it.role == Role.USER }
                if (hasLaterUser) confirmHistoryEdit = true else MsgMenuRequest.editing = true
            }
            if (confirmHistoryEdit) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmHistoryEdit = false },
                    title = { Text("修改历史提问") },
                    text = { Text("修改这条较早的提问会删除其后的全部对话。确定继续吗？") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmHistoryEdit = false
                            MsgMenuRequest.target = m
                            MsgMenuRequest.isUser = true
                            MsgMenuRequest.editing = true
                        }) { Text("继续修改") }
                    },
                    dismissButton = { TextButton(onClick = { confirmHistoryEdit = false }) { Text("取消") } },
                )
            }
        }
        if (onShare != null) {
            MenuItemRow("分享", { cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }) {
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
                        "复制", Modifier.weight(1f),
                        icon = { Icon(cn.funthrive.gravbit.ui.icons.WebIcons.Copy, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface) },
                    ) {
                        val txt = BlockSelectState.selectedText()
                        BlockSelectState.close()
                        try {
                            android.util.Log.d("GravbitSelect", "copy len=${txt.length}")
                            clipboard.setText(AnnotatedString(txt))
                            GravitToast.show("已复制")
                        } catch (e: Exception) {
                            android.util.Log.e("GravbitSelect", "copy failed", e)
                            GravitToast.show("复制失败，请长按文字手动复制")
                        }
                    }
                    if (!allSelected) {
                        SelectionAction(
                            "全选", Modifier.weight(1f),
                            icon = { cn.funthrive.gravbit.ui.icons.IconLine.IcCheck(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface) },
                        ) {
                            BlockSelectState.selectAll()
                        }
                    }
                    SelectionAction(
                        "分享", Modifier.weight(1f),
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
            .semantics { if (visible) contentDescription = if (isTop) "向上扩展选区" else "向下扩展选区" }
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
    var blocks by androidx.compose.runtime.mutableStateOf<List<String>?>(null)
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

private fun normBodyBlock(raw: String, preserveTrailingCode: Boolean = false): String {
    val text = raw.replace("\r\n", "\n").replace('\r', '\n').trimStart()
        .replace(BODY_LEAD_PUNCT, "").trimStart()
    return if (preserveTrailingCode) text else text.trimEnd()
}

/** Markdown 分割线（---/***/___）：渲染成细线，但不作为可选文本。 */
internal fun isDividerBlock(b: String): Boolean =
    Regex("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$").matches(b)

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

private fun displayMathEnd(lines: List<String>, start: Int, opener: String, quoted: Boolean): Int? {
    val delimiter = when (opener.trim()) {
        "$$" -> "$$"
        "\\[" -> "\\]"
        else -> return null
    }
    for (index in start + 1 until lines.size) {
        val raw = lines[index]
        val line = if (quoted) markdownQuoteText(raw) ?: raw else raw
        val trimmed = line.trim()
        if (trimmed == delimiter || (delimiter == "\\]" && trimmed.startsWith(delimiter))) return index + 1
        if (trimmed == "\\[" || trimmed == "$$" || codeFenceAtLine(line) != null) return null
    }
    return null
}

/** Find the regions whose contents must bypass paragraph, list and table recognition. */
private fun protectedMarkdownBlocks(lines: List<String>): List<ProtectedMarkdownBlock> = buildList {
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
        val end = displayMathEnd(lines, index, quote ?: lines[index], quote != null)
        if (end != null) {
            add(ProtectedMarkdownBlock(index, end, quoted = quote != null))
            index = end
        } else {
            index++
        }
    }
}

/** 按空行切段，公式和围栏代码中的空行属于所在块。 */
internal fun splitBodyBlocks(text: String): List<BodyBlock> {
    val out = ArrayList<BodyBlock>()
    // Keep source offsets for citations, including both UTF-16 units in CRLF.
    val lines = BODY_ISOLATED_CR.replace(text, "\n").split('\n')
    val protectedBlocks = protectedMarkdownBlocks(lines)
    var protectedIndex = 0
    var blockStart = 0
    var pos = 0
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
        }
    }
    if (blockStart < text.length) {
        val raw = text.substring(blockStart)
        val preserveTrailingCode = protectedBlocks.lastOrNull()?.closed == false
        if (raw.isNotBlank()) out.add(BodyBlock(raw, normBodyBlock(raw, preserveTrailingCode), blockStart))
    }
    return out
}

/** 一个块内可能是「段落/列表/表格/代码/引用」混合；结构化块单独渲染。 */
internal fun parseMdChunks(block: String): List<MdChunk>? {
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
    val protectedBlocks = protectedMarkdownBlocks(lines)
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
        val ul = Regex("""^(\s*)([-*+])\s+(.*)$""").find(raw)
        val ol = Regex("""^(\s*)(\d+[.)])\s+(.*)$""").find(raw)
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
