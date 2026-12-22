package cn.funthrive.gravbit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import cn.funthrive.gravbit.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.ui.icons.IconLine
import cn.funthrive.gravbit.ui.theme.gravbitCardBg

/**
 * 整页搜索（视觉锚点批 Round 3，对照官方 74c47212 浅色/2f57b5b9 深色/6ddb7244 空态）：
 * 顶部细 chevron 返回 + 大圆角胶囊搜索条（自动聚焦），结果=标题+提问正文匹配（家庭量级全内存过滤）；
 * 命中行附首个匹配提问摘要；空态干净居中。深浅两态由主题令牌自动切。
 */
@Composable
fun SearchScreen() {
        var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val q = query.trim()
    val hits: List<Pair<cn.funthrive.gravbit.chat.ChatSession, String>> = if (q.isEmpty()) emptyList() else
        AppChat.sessions.mapNotNull { s ->
            // 未命名会话 UI 一律显示「新对话」→ 搜索同口径回退
            val inTitle = (s.title ?: "新对话").contains(q, ignoreCase = true)
            val snippet = ChatSanitize.sanitize(
                s.messages.firstOrNull { Archive.questionText(it).contains(q, ignoreCase = true) }
                    ?.let { Archive.questionText(it) } ?: ""
            )
            if (inTitle || snippet.isNotBlank()) {
                s to snippet.replace('\n', ' ').take(60)
            } else null
        }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
                // 返回=圆形浅灰底+细 chevron（与 Settings 同款）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .background(gravbitCardBg(), CircleShape)
                        .clickable { Session.resetTo(Screen.Home) },
                ) {
                    IconLine.IcChevronLeft(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = gravbitCardBg(),
                    tonalElevation = 0.dp,
                    shadowElevation = 1.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 8.dp)) {
                        IconLine.IcSearch(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("搜索对话记录", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.weight(1f).focusRequester(focus),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                        if (q.isNotEmpty()) {
                            IconButtonMini { query = "" }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (q.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (AppChat.sessions.isEmpty()) "还没有对话" else "输入关键词，搜索全部对话",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (hits.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("没有匹配「$q」的对话", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                // 官方形态=平铺行（无卡片包裹）：圆图标+标题+摘要+日期
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(hits, key = { it.first.id }) { (s, snippet) ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    AppChat.open(s.id)
                                    Session.resetTo(Screen.Home)
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                        ) {
                            // 令#011：圆形会话图标（灰对话气泡+左下小头像徽标）
                            Box {
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    IconLine.IcChatBubble(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Image(
                                    painter = painterResource(R.drawable.brand_mark),
                                    contentDescription = null,
                                    colorFilter = brandDarkTint(),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .offset(x = (-2).dp, y = 2.dp)
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surface, CircleShape)
                                        .padding(1.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title ?: "新对话", fontSize = 16.sp, maxLines = 1)
                                if (snippet.isNotBlank()) {
                                    Text(
                                        snippet,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        modifier = Modifier.padding(top = 3.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                sessionTime(s.updatedAt),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconButtonMini(onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), CircleShape)
            .clickable { onClick() },
    ) {
        Icon(Icons.Filled.Close, contentDescription = "清空搜索", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


/** 令#011：搜索行右侧时间（HH:mm） */
private fun sessionTime(iso: String): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(Archive.parseIso(iso)))
