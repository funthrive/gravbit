package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import cn.funthrive.gravbit.chat.PhotoPixels
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.ui.theme.LocalGravbitDark
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.ConversationShares
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharePreviewScreen(requestId: Long, onBack: () -> Unit) {
    val strings = interfaceStrings()
    val request = ShareRequest.full?.takeIf { it.id == requestId }
    if (request == null) { onBack(); return }
    ShareTheme(request.theme) {
        Column(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding(),
        ) {
            val title = when (val content = request.content) {
                is ShareContent.Sessions -> strings.text(R.string.advanced_share_thread)
                is ShareContent.Reply -> content.reply.title ?: strings.text(R.string.advanced_share_reply)
                is ShareContent.Excerpt -> strings.text(R.string.advanced_share_excerpt)
            }
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { TextButton(onClick = onBack) { Text(strings.text(R.string.flow_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
            val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
            ShareCards(
                request.content,
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState).padding(14.dp),
            )
            ShareActions(request.content, request.theme)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShareExcerptHost() {
    val strings = interfaceStrings()
    val request = ShareRequest.excerpt ?: return
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    ShareTheme(request.theme) {
        ModalBottomSheet(onDismissRequest = { ShareRequest.clearExcerpt() }, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
            Text(strings.text(R.string.advanced_share_excerpt_action), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp))
            ShareCards(request.content, Modifier.heightIn(max = 480.dp).verticalScroll(scrollState).padding(horizontal = 14.dp))
            ShareActions(request.content, request.theme)
        }
    }
}

@Composable
private fun ShareTheme(theme: ShareThemeSnapshot, content: @Composable () -> Unit) {
    val colors: ColorScheme = if (theme.dark) darkColorScheme(
        background = Color(theme.page), surface = Color(theme.card), onSurface = Color(theme.text),
        onSurfaceVariant = Color(theme.secondary), primary = Color(theme.primary), onPrimary = Color(theme.onPrimary),
        surfaceContainerLow = Color(theme.row), outline = Color(theme.outline), outlineVariant = Color(theme.outline),
    ) else lightColorScheme(
        background = Color(theme.page), surface = Color(theme.card), onSurface = Color(theme.text),
        onSurfaceVariant = Color(theme.secondary), primary = Color(theme.primary), onPrimary = Color(theme.onPrimary),
        surfaceContainerLow = Color(theme.row), outline = Color(theme.outline), outlineVariant = Color(theme.outline),
    )
    CompositionLocalProvider(LocalGravbitDark provides theme.dark) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

@Composable
private fun ShareCards(content: ShareContent, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (content) {
            is ShareContent.Reply -> ReplyCard(content.reply)
            is ShareContent.Excerpt -> ExcerptCard(content)
            is ShareContent.Sessions -> content.cards.forEach { card ->
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    Column(Modifier.padding(20.dp)) {
                        Text(card.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(16.dp))
                        card.qas.forEach { qa ->
                            ReplyContent(qa)
                            Spacer(Modifier.height(18.dp))
                        }
                        ShareDisclaimer()
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyCard(reply: ShareReply) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Column(Modifier.padding(20.dp)) {
            ReplyContent(reply)
            ShareDisclaimer()
        }
    }
}

@Composable
private fun ReplyContent(reply: ShareReply) {
    val strings = interfaceStrings()
    if (reply.question.isNotBlank()) QuestionBubble(reply.question)
    reply.images.forEach { ShareImage(it) }
    reply.thinkingSummary?.let {
        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
    }
    ShareMarkdown(reply.answer, reply.sourceCount)
    if (reply.sourceCount > 0) {
        Text(strings.text(R.string.advanced_share_sources, reply.sourceCount), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ExcerptCard(content: ShareContent.Excerpt) {
    val strings = interfaceStrings()
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Column(Modifier.padding(20.dp)) {
            Text(strings.text(R.string.advanced_share_excerpt_on, content.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            ShareMarkdown(content.text)
            ShareDisclaimer()
        }
    }
}

@Composable
private fun QuestionBubble(question: String) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = if (LocalGravbitDark.current) 0.16f else 0.10f)) {
        Text(question, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun ShareDisclaimer() {
    val strings = interfaceStrings()
    Spacer(Modifier.height(18.dp))
    Text(strings.text(R.string.chat_ai_note), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f))
}

@Composable
private fun ShareMarkdown(text: String, citationCount: Int = 0) {
    val style = MaterialTheme.typography.bodyMedium
    val citeResolver: (Int) -> String? = remember(citationCount) {
        { n -> n.takeIf { it in 1..citationCount }?.toString() }
    }
    val blocks = prepareResponseBlocks(text, style, citeResolver = citeResolver)
    ResponseBody(blocks, style, citeResolver = citeResolver, expandTables = true)
}

@Composable
private fun ShareImage(ref: ShareImageRef) {
    val strings = interfaceStrings()
    val context = LocalContext.current
    var bitmap by remember(ref) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failure by remember(ref) { mutableStateOf<String?>(null) }
    var thumbnail by remember(ref) { mutableStateOf(false) }
    LaunchedEffect(ref, context) {
        val fetched = withContext(Dispatchers.IO) {
            val file = ref.localFile(context) ?: return@withContext null
            val path = file.path
            val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(path, options)
            var sample = 1
            val orientation = PhotoPixels.orientation(path)
            val displayWidth = orientation.width(options.outWidth, options.outHeight)
            while (displayWidth / (sample * 2) >= 1080 ||
                options.outWidth.toLong() * options.outHeight / sample / sample > 8_000_000
            ) sample *= 2
            val decoded = runCatching {
                android.graphics.BitmapFactory.decodeFile(path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                    ?.let { PhotoPixels.upright(it, orientation) }
            }.getOrNull()
            file to decoded
        }
        bitmap = fetched?.second
        thumbnail = fetched?.first?.let(ref::isThumbnail) == true
        failure = when {
            fetched == null -> strings.text(R.string.advanced_share_image_unavailable)
            fetched.second == null -> strings.text(R.string.advanced_share_image_failed)
            else -> null
        }
    }
    DisposableEffect(ref) { onDispose { bitmap?.recycle() } }
    when {
        failure != null -> Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Text("$failure · ${ref.name}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(16.dp))
        }
        bitmap != null -> {
            val label = when {
                thumbnail -> strings.text(R.string.advanced_share_thumbnail)
                ref.gif -> strings.text(R.string.advanced_share_gif)
                else -> null
            }
            if (label != null) Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Image(bitmap!!.asImageBitmap(), contentDescription = ref.name, modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), contentScale = ContentScale.FillWidth)
        }
        else -> Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Text(strings.text(R.string.advanced_share_loading_image), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(16.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ShareActions(content: ShareContent, theme: ShareThemeSnapshot) {
    val strings = interfaceStrings()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(content) { mutableStateOf(false) }
    var files by remember(content) { mutableStateOf<List<File>>(emptyList()) }
    var baseName by remember(content) { mutableStateOf("Gravbit") }
    var documentIndex by remember(content) { mutableStateOf(0) }
    var completedDocument by remember(content) { mutableStateOf<android.net.Uri?>(null) }
    val ownerId = Session.me?.id?.takeIf { !ByokStore.isByok && Session.cookies.hasSession() }
    val reply = (content as? ShareContent.Reply)?.reply
    val shareText = remember(reply) {
        reply?.let {
            val question = it.question.trim()
            val answer = answerWithoutShareCitations(it.answer, it.sourceCount).trim()
            (question to answer).takeIf { question.isNotBlank() && answer.isNotBlank() }
        }
    }
    var link by remember(content, ownerId) { mutableStateOf<ConversationShares.Link?>(null) }
    LaunchedEffect(content, ownerId, link) {
        val active = link ?: return@LaunchedEffect
        delay((active.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(0L))
        if (link == active) link = null
    }
    val saveDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        completedDocument = uri
    }
    LaunchedEffect(completedDocument, files, baseName) {
        val uri = completedDocument ?: return@LaunchedEffect
        val current = files.getOrNull(documentIndex)
        if (current != null) {
            try {
                withContext(Dispatchers.IO) { ShareImageExporter.copyToDocument(context, uri, current) }
                completedDocument = null
                if (documentIndex + 1 < files.size) {
                    documentIndex += 1
                    saveDocument.launch("$baseName-${documentIndex + 1}.png")
                } else GravitToast.show(strings.text(R.string.advanced_share_images_saved, files.size))
            } catch (e: Exception) {
                completedDocument = null
                GravitToast.show(strings.text(R.string.advanced_share_save_failed, e.javaClass.simpleName))
            }
        }
    }
    fun ensureFiles(shareOnline: Boolean = false, onReady: suspend (List<File>) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val activeLink = if (shareOnline && ownerId != null && shareText != null) {
                    val cookie = currentShareCookie(ownerId)
                    if (cookie == null) {
                        GravitToast.show(strings.text(R.string.advanced_share_auth_expired))
                        return@launch
                    }
                    link?.takeIf { it.expiresAtMs > System.currentTimeMillis() } ?: when (
                        val result = withContext(Dispatchers.IO) {
                            ConversationShares.create(cookie, shareText.first, shareText.second)
                        }
                    ) {
                        is Api.Result.Ok -> result.data.also { link = it }
                        is Api.Result.Err -> {
                            GravitToast.show(
                                if (result.status == 0 || result.status >= 500) {
                                    strings.text(R.string.advanced_share_manage_unconfirmed)
                                } else shareRequestError(strings, result),
                            )
                            return@launch
                        }
                    }
                } else null
                val result = withContext(Dispatchers.IO) {
                    ShareImageExporter.export(context, content, theme, conversationShareUrl = activeLink?.url)
                }
                if (activeLink != null && (ownerId == null || currentShareCookie(ownerId) == null)) {
                    GravitToast.show(strings.text(R.string.advanced_share_auth_expired))
                    return@launch
                }
                if (activeLink != null && activeLink.expiresAtMs <= System.currentTimeMillis()) {
                    GravitToast.show(strings.text(R.string.advanced_share_link_expired))
                    return@launch
                }
                files = result
                baseName = "Gravbit-${System.currentTimeMillis()}"
                onReady(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("GravbitShare", "export failed", e)
                GravitToast.show(strings.text(R.string.advanced_share_generate_failed, e.javaClass.simpleName))
            } finally { busy = false }
        }
    }
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (ownerId != null && shareText != null) {
                Text(
                    link?.let { strings.text(R.string.advanced_share_link_ends, shareDate(it.expiresAtMs)) }
                        ?: strings.text(R.string.advanced_share_creates_link),
                    modifier = Modifier.padding(bottom = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    modifier = Modifier.weight(1f), enabled = !busy,
                    onClick = { ensureFiles(shareOnline = true) { ShareImageExporter.share(context, it) } },
                ) { Text(if (busy) strings.text(R.string.advanced_share_creating) else strings.text(R.string.chat_share)) }
                OutlinedButton(
                    modifier = Modifier.weight(1f), enabled = !busy,
                    onClick = {
                        ensureFiles { generated ->
                            if (Build.VERSION.SDK_INT >= 29) {
                                try {
                                    withContext(Dispatchers.IO) {
                                        generated.forEachIndexed { i, file ->
                                            ShareImageExporter.saveToMediaStore(context, file, "$baseName-${i + 1}.png")
                                        }
                                    }
                                    GravitToast.show(strings.text(R.string.advanced_share_images_saved, generated.size))
                                } catch (e: Exception) {
                                    GravitToast.show(strings.text(R.string.advanced_share_save_failed, e.javaClass.simpleName))
                                }
                            } else {
                                documentIndex = 0
                                saveDocument.launch("$baseName-1.png")
                            }
                        }
                    },
                ) { Text(strings.text(R.string.advanced_share_save_images)) }
            }
            if (ownerId != null && reply != null) {
                key(ownerId, reply) {
                    ConversationShareControls(
                        ownerId = ownerId,
                        currentLink = link,
                        enabled = !busy,
                        onLinkRevoked = { id -> if (link?.id == id) link = null },
                    )
                }
            }
        }
    }
}
