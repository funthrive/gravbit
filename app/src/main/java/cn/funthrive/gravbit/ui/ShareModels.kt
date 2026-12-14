package cn.funthrive.gravbit.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import cn.funthrive.gravbit.ui.theme.GravbitTokens
import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.chat.ChatMessage
import cn.funthrive.gravbit.chat.ChatSession
import cn.funthrive.gravbit.chat.Fragment
import cn.funthrive.gravbit.chat.QaVariant
import cn.funthrive.gravbit.chat.Role
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class ShareThemeSnapshot(
    val dark: Boolean,
    val page: Int,
    val card: Int,
    val text: Int,
    val secondary: Int,
    val primary: Int,
    val onPrimary: Int,
    val row: Int,
    val outline: Int,
) {
    companion object {
        fun capture(scheme: androidx.compose.material3.ColorScheme, dark: Boolean) = ShareThemeSnapshot(
            dark = dark,
            page = scheme.background.toArgb(),
            card = scheme.surface.toArgb(),
            text = scheme.onSurface.toArgb(),
            secondary = scheme.onSurfaceVariant.toArgb(),
            primary = scheme.primary.toArgb(),
            onPrimary = scheme.onPrimary.toArgb(),
            row = (if (dark) GravbitTokens.RowDark else GravbitTokens.RowLight).toArgb(),
            outline = scheme.outlineVariant.toArgb(),
        )
    }
}

internal data class ShareImageRef(
    val path: String?,
    val name: String,
    val gif: Boolean = false,
    val fileId: String? = null,
) {
    fun localFile(context: Context): File? =
        path?.let(::File)?.takeIf { it.isFile }
            ?: fileId?.takeIf { it.isNotBlank() }?.let { attachmentThumbFile(context, it).takeIf { file -> file.isFile } }

    fun isThumbnail(file: File): Boolean = path?.let(::File) != file
}
internal data class ShareReply(
    val title: String?,
    val question: String,
    val answer: String,
    val thinkingSummary: String?,
    val sourceCount: Int,
    val images: List<ShareImageRef>,
)
internal data class ShareSessionCard(val title: String, val qas: List<ShareReply>)
internal sealed interface ShareContent {
    data class Reply(val reply: ShareReply) : ShareContent
    data class Excerpt(val text: String, val date: String) : ShareContent
    data class Sessions(val cards: List<ShareSessionCard>) : ShareContent
}
internal data class ShareRequestData(val id: Long, val content: ShareContent, val theme: ShareThemeSnapshot)

@Composable
internal fun currentShareTheme() = ShareThemeSnapshot.capture(
    MaterialTheme.colorScheme,
    cn.funthrive.gravbit.ui.theme.LocalGravbitDark.current,
)

internal object ShareRequest {
    private var nextId = 1L
    var full by mutableStateOf<ShareRequestData?>(null)
        private set
    var excerpt by mutableStateOf<ShareRequestData?>(null)
        private set

    fun openFull(content: ShareContent, theme: ShareThemeSnapshot) {
        val request = ShareRequestData(nextId++, content, theme)
        full = request
        Session.navigate(Screen.SharePreview(request.id))
    }

    fun openExcerpt(text: String, theme: ShareThemeSnapshot) {
        BlockSelectState.close()
        excerpt = ShareRequestData(
            nextId++,
            ShareContent.Excerpt(ChatSanitize.sanitize(text), SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())),
            theme,
        )
    }

    fun closeFull(id: Long) {
        if (full?.id == id) full = null
    }

    fun clearExcerpt() { excerpt = null }
    fun clear() { full = null; excerpt = null }
}

private fun shareReply(
    message: ChatMessage?,
    parent: ChatMessage?,
    title: String?,
    variant: QaVariant? = null,
): ShareReply {
    // 历史问答版本只保存文字，附件和引用属于当前版本。
    val fragments = if (variant == null) message?.fragments.orEmpty() else emptyList()
    val sources = fragments.filterIsInstance<Fragment.ToolSearch>().flatMap { it.results }.map { it.url } +
        fragments.filterIsInstance<Fragment.Response>().flatMap { it.citations }.map { it.url }
    val seconds = fragments.filterIsInstance<Fragment.Think>().mapNotNull { it.elapsedSecs }.sum()
    val thinkCount = fragments.filterIsInstance<Fragment.Think>().count { it.content.isNotBlank() }
    val question = if (parent == null) "" else variant?.q ?: Archive.questionText(parent)
    val answer = if (message == null) "" else variant?.a ?: Archive.replyText(message)
    val requestFragments = if (variant == null) parent?.fragments.orEmpty() else emptyList()
    val images = (requestFragments + fragments).filterIsInstance<Fragment.Request>()
        .flatMap { it.images }
        .filter { it.isImage }
        .groupBy { it.id }
        .values.map { copies ->
            val image = copies.firstOrNull { it.localPath?.let { path -> File(path).isFile } == true }
                ?: copies.first()
            val path = image.localPath?.takeIf { File(it).isFile }
            ShareImageRef(
                path = path,
                name = image.name,
                gif = image.mime.equals("image/gif", ignoreCase = true) || image.name.endsWith(".gif", ignoreCase = true),
                fileId = copies.firstNotNullOfOrNull { it.fileId?.takeIf(String::isNotBlank) },
            )
        }
    return ShareReply(
        title = title?.takeIf { it.isNotBlank() } ?: "新对话",
        question = ChatSanitize.sanitize(question),
        answer = ChatSanitize.sanitize(answer),
        thinkingSummary = if (thinkCount > 0) "已思考" + (if (seconds > 0) " · 用时 $seconds 秒" else "") else null,
        sourceCount = sources.distinct().size,
        images = images,
    )
}

internal fun shareReply(message: ChatMessage, session: ChatSession?): ShareReply {
    val parent = session?.messages?.firstOrNull { it.id == message.parentId && it.role == Role.USER }
    return shareReply(message, parent, session?.title)
}

internal fun shareMessageGroups(messages: List<ChatMessage>, streamingMessageId: Long?): Map<Long, List<ChatMessage>> {
    val userIds = messages.asSequence().filter { it.role == Role.USER }.map { it.id }.toHashSet()
    return messages.groupBy { message ->
        val parent = message.parentId
        if (message.role == Role.ASSISTANT && parent != null && parent in userIds) parent else message.id
    }.filterValues { group -> group.none { it.id == streamingMessageId } }
}

internal fun shareSelectedMessageGroups(
    title: String?,
    groups: Map<Long, List<ChatMessage>>,
    selectedIds: Set<Long>,
): ShareContent? {
    val replies = groups.filterKeys { it in selectedIds }.values.flatMap { group ->
        val question = group.firstOrNull { it.role == Role.USER }
        val variant = question?.let { it.variants.getOrNull(MsgVariantState.current(it)) }
        val answers = group.filter { it.role == Role.ASSISTANT }
        if (answers.isEmpty()) {
            listOf(shareReply(null, question, title, variant))
        } else {
            answers.mapIndexed { index, answer ->
                shareReply(answer, question.takeIf { index == 0 }, title, variant)
            }
        }
    }
    return when (replies.size) {
        0 -> null
        1 -> ShareContent.Reply(replies.single())
        else -> ShareContent.Sessions(listOf(ShareSessionCard("问答分享", replies)))
    }
}

internal fun shareSessions(sessions: List<ChatSession>): List<ShareSessionCard> = sessions.map { session ->
    val qas = session.messages.filter { it.role == Role.ASSISTANT && Archive.replyText(it).isNotBlank() }
        .map { answer -> shareReply(answer, session) }
    ShareSessionCard(ChatSanitize.sanitize(session.title?.takeIf { it.isNotBlank() } ?: "新对话"), qas)
}
