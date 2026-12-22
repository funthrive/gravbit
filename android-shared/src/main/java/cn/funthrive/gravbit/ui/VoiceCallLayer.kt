package cn.funthrive.gravbit.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cn.funthrive.gravbit.ui.icons.IconLine
import cn.funthrive.gravbit.voice.CallProblem
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun VoiceCallWave(color: Color, modifier: Modifier, strength: Float = .6f) {
    Canvas(modifier) {
        val step = size.width / 6f
        val stroke = step * .6f
        val center = size.height / 2
        for (i in 1..5) {
            val x = i * step
            val weight = when (i) { 1 -> .32f; 2 -> .77f; 3 -> 1f; 4 -> .59f; else -> .29f }
            val dy = (center - stroke) * weight * (.32f + strength * .67f)
            drawLine(color, Offset(x, center - dy), Offset(x, center + dy), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun VoiceCallLayer() {
    val call = VoiceCalls.current ?: return
    val english = interfaceIsEnglish()
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val close = { VoiceCalls.close(call) }
    var waitingForPermission by remember(call) { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        waitingForPermission = false
        if (VoiceCalls.current === call) {
            if (granted) call.start()
            else call.fail(CallProblem("需要麦克风权限", "Microphone permission required"))
        }
    }
    val start = {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            call.start()
        } else if (!waitingForPermission) {
            waitingForPermission = true
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    DisposableEffect(call, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP || (event == Lifecycle.Event.ON_PAUSE && !waitingForPermission)) close()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); close() }
    }
    LaunchedEffect(call, call.belongsHere()) { if (!call.belongsHere()) close() }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        val view = LocalView.current
        DisposableEffect(view, call.started != 0L) {
            val previous = view.keepScreenOn
            if (call.started != 0L) view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 540.dp).fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (english) "Voice call" else "语音通话", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.weight(1f))
                        if (call.started > 0L) CallDuration(call.started)
                        else IconButton(onClick = close) { Icon(Icons.Default.Close, if (english) "Close" else "关闭") }
                    }
                    val primary = MaterialTheme.colorScheme.primary
                    val stage = call.stage
                    val issue = call.problem
                    val level by animateFloatAsState(
                        when (stage) {
                            CallStage.VOICE, CallStage.LISTEN -> call.level
                            CallStage.ANSWER, CallStage.RECOGNIZE -> .26f
                            CallStage.READ -> .9f
                            else -> .48f
                        }, label = "voice-level"
                    )
                    Spacer(Modifier.weight(.8f))
                    Box(Modifier.weight(2.4f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = CircleShape,
                            color = primary.copy(alpha = .08f),
                            modifier = Modifier.sizeIn(maxWidth = 224.dp, maxHeight = 224.dp).aspectRatio(1f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                VoiceCallWave(primary, Modifier.fillMaxSize(.6f), level)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    val label = when (stage) {
                        CallStage.READY -> if (english) "Talk hands-free" else "连续对话"
                        CallStage.LISTEN -> if (english) "Listening" else "正在听"
                        CallStage.VOICE -> if (english) "Hearing you" else "请说"
                        CallStage.RECOGNIZE -> if (english) "Transcribing" else "正在转写"
                        CallStage.ANSWER -> if (english) "Thinking" else "正在回答"
                        CallStage.READ -> if (english) "Speaking" else "正在朗读"
                        CallStage.MUTED -> if (english) "Muted" else "已静音"
                        CallStage.ERROR -> if (english) issue?.en.orEmpty() else issue?.zh.orEmpty()
                    }
                    Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    val detail = when (stage) {
                        CallStage.READY -> if (english) "DeepSeek transcribes each turn. Messages send automatically. Voice services may incur charges."
                            else "每段语音由 DeepSeek 转写并自动发送，识别和朗读按用量计费。"
                        CallStage.ERROR, CallStage.MUTED -> ""
                        else -> call.caption
                    }
                    Text(detail, style = MaterialTheme.typography.bodyLarge, maxLines = 3,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 14.dp).weight(1.2f).fillMaxWidth())
                    if (stage == CallStage.READY || stage == CallStage.ERROR) {
                        Button(onClick = start, enabled = !waitingForPermission, modifier = Modifier.heightIn(min = 50.dp).fillMaxWidth(.85f)) {
                            Text(if (stage == CallStage.READY) (if (english) "Start call" else "开始通话")
                                else (if (english) "Listen again" else "重新聆听"))
                        }
                        if (stage == CallStage.ERROR) TextButton(onClick = close) { Text(if (english) "End call" else "挂断") }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                FilledTonalIconButton(onClick = call::toggleMute, modifier = Modifier.size(58.dp).semantics {
                                    contentDescription = if (call.muted) (if (english) "Unmute" else "取消静音") else (if (english) "Mute" else "静音")
                                }) {
                                    IconLine.IcMic(color = LocalContentColor.current)
                                    if (call.muted) Canvas(Modifier.size(26.dp)) {
                                        drawLine(primary, Offset(0f,0f), Offset(size.width,size.height), 2.dp.toPx(), StrokeCap.Round)
                                    }
                                }
                                Text(if (call.muted) (if (english) "Unmute" else "取消静音") else (if (english) "Mute" else "静音"),
                                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.clickable(onClick = call::toggleMute).padding(top = 8.dp))
                            }
                            val capture = stage == CallStage.VOICE
                            OutlinedButton(onClick = if (capture) call::submit else call::interrupt,
                                enabled = capture || stage in setOf(CallStage.ANSWER, CallStage.READ, CallStage.RECOGNIZE),
                                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 12.dp)) {
                                Text(if (capture) (if (english) "Send" else "说完了") else (if (english) "Interrupt" else "打断"))
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                FilledIconButton(onClick = close, modifier = Modifier.size(58.dp),
                                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error)) {
                                    Icon(Icons.Default.Call, if (english) "End call" else "挂断", Modifier.rotate(135f))
                                }
                                Text(if (english) "End" else "挂断", style = MaterialTheme.typography.labelMedium, modifier = Modifier.clickable(onClick = close).padding(top = 8.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }
        }
    }
}

@Composable
private fun CallDuration(start: Long) {
    var seconds by remember(start) { mutableLongStateOf(0L) }
    LaunchedEffect(start) {
        while (true) {
            seconds = ((SystemClock.elapsedRealtime() - start) / 1000).coerceAtLeast(0L)
            delay(1000)
        }
    }
    Text(String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
