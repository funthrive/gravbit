package cn.funthrive.gravbit.chat

import java.util.concurrent.CopyOnWriteArrayList

/**
 * 聊天域模型：本地存储格式与官方归档 v3 对齐（SessionFile/ChatMessage/Fragments 子集），
 * 跨端与 Web 双向兼容；citations 等归档外字段放 sidecar（SessionStore.meta）。
 */

/** 归档状态码（ChatMessage.status） */
enum class MsgStatus { WIP, FINISHED, CONTENT_FILTER, FAILED, INCOMPLETE, CONTEXT_LENGTH_EXCEEDED, TIMEOUT }

enum class Role { USER, ASSISTANT }

data class SearchResult(
    val url: String,
    val title: String,
    val snippet: String,
    val publishedAt: String?,
    val siteName: String?,
    val siteIcon: String? = null,
)

data class ReadLinkResult(
    val url: String?,
    val title: String?,
    val signature: String,
    /** R44：原始 server_tool_use / web_fetch_tool_result JSON（请求回传保真） */
    val toolUseJson: String = "",
    val resultJson: String = "",
)

/** 正文引用（归档不保留，仅本地 meta/内存渲染用） */
data class Citation(
    val url: String,
    val title: String?,
    val citedText: String,
)

/** One selected document may produce multiple Files API uploads. */
data class SplitSource(
    val id: String,
    val name: String,
    val sizeBytes: Int,
    val canOpenParts: Boolean,
)

/** 附件图片本地态：fileId=上传完成后的 Files API 引用；thumb 供 UI 预览 */
data class AttImage(
    val id: String,
    var name: String,
    var sizeBytes: Int,
    var mime: String,
    /** true=图片（走 image block）；false=文档/普通附件（document block 或 local-only） */
    var isImage: Boolean = true,
    /** true=仅存储，不进模型请求（zip/无后缀等） */
    var localOnly: Boolean = false,
    /** true=历史 FILE 元数据占位，服务端无原件/字节，点击只提示不可下载 */
    var noOriginal: Boolean = false,
    /** 本地选择/拍照的原始 Uri（仅内存态，用于圆角缩略图；不写归档、不参与同步） */
    var localUri: String? = null,
    /** #109：持久化到 filesDir/pending 的原件路径，供退后台/进程重建后续传或重试 */
    var localPath: String? = null,
    /** #113：由超长输入自动转成的 txt 附件（失败时把原文放回输入框） */
    var fromLongText: Boolean = false,
    var fileId: String? = null,
    /** R20：长图切片的全部 file_id（普通图=单元素；发送时逐片 image 块） */
    var fileIds: MutableList<String> = mutableListOf(),
    /** R20：切片数（1=未切分） */
    var slices: Int = 0,
    var state: String = "uploading", // uploading|ready|failed
    var error: String = "",
    /** #180：拆分上传进度（仅内存态，不写归档/不同步） */
    var progressBytes: Long = 0L,
    var progressTotal: Long = 0L,
    /** #180：true=拆分上传，false=直传；用于进度阶段文案 */
    var splitMode: Boolean = false,
    /** #180：失败短码（仅内存态；错误文案由 UI 映射为 ≤5 字） */
    var errorCode: String = "",
    /** Display information shared by the parts. sizeBytes is the size of this part. */
    val splitSource: SplitSource? = null,
    /** The large-file request finished sending and is waiting for its result. */
    var splitOptimizing: Boolean = false,
) {
    /** UI 订阅计数：上传协程在 IO 改状态后自增，驱动附件卡重组 */
    val rev: androidx.compose.runtime.MutableIntState =
        androidx.compose.runtime.mutableIntStateOf(0)
}
sealed class Fragment {
    /** 用户提问（images=本轮附件，归档 REQUEST 仍纯文本——附件元数据存 meta sidecar，偏差记档） */
    data class Request(val content: String, val images: MutableList<AttImage> = mutableListOf()) : Fragment()

    /** 助手正文（citations 归档外，落 meta sidecar；citePositions=引用抵达时的正文字符偏移，运行时字段不归档） */
    data class Response(
        val content: String,
        val citations: List<Citation> = emptyList(),
        val citePositions: List<Int> = emptyList(),
        internal val appendStream: Any? = null,
    ) : Fragment()

    /** 思考过程（灰字展示） */
    data class Think(
        val content: String,
        val elapsedSecs: Int? = null,
        internal val appendStream: Any? = null,
    ) : Fragment()

    /** 服务端模板提示（过载/过滤等），不进上下文 */
    data class TemplateResponse(val content: String) : Fragment()

    /** 风险提示条（官方 CONTENT_RISK；style=INFO/WARNING/CAUTION；不进上下文） */
    data class ContentRisk(val content: String, val style: String = "INFO") : Fragment()

    /** 提示条（官方 TIP；style 同上） */
    data class Tip(val content: String, val style: String = "INFO") : Fragment()

    /** 打开网页步骤（官方 TOOL_OPEN；带摘要字段，导出不得丢） */
    data class ToolOpen(
        val status: String,
        val url: String?,
        val title: String?,
        val snippet: String?,
        val siteName: String?,
        val publishedAt: String?,
        val stageId: String?,
    ) : Fragment()

    /** 页内查找步骤（官方 TOOL_FIND） */
    data class ToolFind(val status: String, val pattern: String) : Fragment()

    /** 截断文件读取标记 */
    data class PartialFileRead(val ratio: Int) : Fragment()

    /** 联网搜索：查询词 + 可点来源 */
    data class ToolSearch(
        val queries: List<String>,
        val results: List<SearchResult>,
        val status: String = "FINISHED",
        val stageId: String? = null,
    ) : Fragment()

    /** 阅读链接（signature 多轮回传恢复网页上下文） */
    data class ReadLink(val results: List<ReadLinkResult>) : Fragment()
}

/** 归档 ChatMessage：id 自增、parent_id 树、fragments 顺序；status 流式期间推进（WIP→FINISHED/…） */
data class ChatMessage(
    val id: Long,
    val parentId: Long?,
    val role: Role,
    var status: MsgStatus,
    val thinkingEnabled: Boolean,
    val searchEnabled: Boolean,
    var accumulatedTokenUsage: Long,
    val insertedAt: String,
    @Volatile var fragments: MutableList<Fragment>,
) {
    /** R6-2 流式修订计数：LazyColumn keyed item 的参数引用恒等时不重组，
     *  流式 delta 原位发布后须 bump 本计数并让 MessageRow 读取，内容才逐帧刷新。
     *  体属性=不进 data class equals/hashCopy，零结构副作用。 */
    val rev: androidx.compose.runtime.MutableIntState = androidx.compose.runtime.mutableIntStateOf(0)

    /** Replace the stream's complete frame before notifying readers of the new revision. */
    internal fun publishFragments(frame: List<Fragment>) {
        fragments = CopyOnWriteArrayList(frame)
        rev.intValue += 1
    }

    /** R9-4 编辑历史（user 消息上挂；升序旧→新；当前版本=消息本体） */
    var variants: MutableList<QaVariant> = mutableListOf()

    /** R44（#061）：demo 同款 latest_reminder 快照（assistant 轮次保存，请求时按变化插入） */
    var latestReminder: String? = null

    /** 只写本机库。进程重建后用同一请求 ID 查询结果。 */
    @Volatile var pendingRequestId: String? = null
    @Volatile var stopRequested: Boolean = false
}

/** R9-4 编辑分支：一次历史编辑的问答对（旧版本留档供切换） */
data class QaVariant(val q: String, val a: String)

/** 归档 SessionFile */
class ChatSession(
    val id: String,
    var title: String?,
    var pinned: Boolean,
    var currentMessageId: Long,
    val insertedAt: String,
    var updatedAt: String,
    messages: List<ChatMessage>,
) {
    @Volatile var messages: MutableList<ChatMessage> = CopyOnWriteArrayList(messages)
        private set

    fun replaceMessages(replacement: List<ChatMessage>) {
        messages = CopyOnWriteArrayList(replacement)
        currentMessageId = replacement.lastOrNull()?.id ?: 0L
        bumpRevision()
    }

    /** R45（#064）：服务端会话版本（同步 v2；legacy=0） */
    var serverVersion: Long = 0L
    /** #137 F4：消息列表被整表替换（409 恢复）时显式触发重组，不依赖外层 sessions 交换。 */
    private val revisionState = androidx.compose.runtime.mutableIntStateOf(0)
    val revision: Int get() = revisionState.intValue
    fun bumpRevision() {
        revisionState.intValue += 1
    }
    /** 会话内下一个消息 id（归档要求 parent_id < id 的自增） */
    fun nextMessageId(): Long = (messages.maxOfOrNull { it.id } ?: 0L) + 1L
}
