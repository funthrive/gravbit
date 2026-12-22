package cn.funthrive.gravbit.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.R
import cn.funthrive.gravbit.ui.icons.WebIcons
import cn.funthrive.gravbit.ui.theme.gravbitCardBg

// Shared by the hosted and open Android clients. Platform actions are supplied by the caller.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatTopBar(
    onMenu: () -> Unit,
    onNew: () -> Unit,
    title: @Composable () -> Unit,
    enabled: Boolean = true,
    menuLabel: String = "对话记录",
    showNewAction: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        navigationIcon = {
            IconButton(onClick = onMenu, enabled = enabled) {
                Icon(Icons.Filled.Menu, contentDescription = menuLabel)
            }
        },
        actions = {
            actions()
            if (showNewAction) {
                IconButton(onClick = onNew, enabled = enabled) {
                    Icon(Icons.Filled.Add, contentDescription = interfaceStrings().text(R.string.chat_new_conversation))
                }
            }
        },
    )
}

@Composable
internal fun ChatDrawerPanel(
    width: Dp,
    modifier: Modifier = Modifier,
    docked: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val panelStyle = if (docked) {
        Modifier.drawWithContent {
            drawContent()
            val thickness = 1.dp.toPx()
            val edge = if (layoutDirection == LayoutDirection.Ltr) size.width - thickness / 2 else thickness / 2
            drawLine(dividerColor, Offset(edge, 0f), Offset(edge, size.height), strokeWidth = thickness)
        }
    } else {
        Modifier.padding(vertical = 10.dp)
    }
    Surface(
        shape = if (docked) RectangleShape else SafeRoundedShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = if (docked) 0.dp else 3.dp,
        shadowElevation = if (docked) 0.dp else 12.dp,
        modifier = panelStyle.fillMaxHeight().width(width).then(modifier),
        content = content,
    )
}

@Composable
internal fun ChatHistorySearch(onClick: () -> Unit) {
    Spacer(Modifier.height(8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(if (interfaceIsEnglish()) "Search conversations" else "搜索对话记录", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
internal fun ChatHistoryTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, fontSize = 16.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
internal fun ChatQuestionBubble(pressed: Boolean, content: @Composable () -> Unit) {
    val color by androidx.compose.animation.animateColorAsState(
        targetValue = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (pressed) 0.82f else 0.6f),
        animationSpec = tween(160),
        label = "userMsgPress",
    )
    Surface(color = color, shape = SafeRoundedShape(16.dp), modifier = Modifier.widthIn(max = 300.dp), content = content)
}

@Composable
internal fun ChatComposerCard(content: @Composable () -> Unit) {
    Surface(
        shape = SafeRoundedShape(28.dp),
        color = gravbitCardBg(),
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
        content = content,
    )
}

@Composable
internal fun ChatComposerField(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingValue by remember { mutableStateOf(TextFieldValue(text)) }
    val value = if (editingValue.text == text) editingValue else editingValue.copy(text = text, composition = null)
    SideEffect { if (editingValue != value) editingValue = value }
    fun updateEditor(updated: TextFieldValue) {
        val textChanged = editingValue.text != updated.text
        editingValue = updated
        if (textChanged) onTextChange(updated.text)
    }
    TextField(
        value = value,
        onValueChange = ::updateEditor,
        placeholder = {
            Text(placeholder, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f))
        },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 27.sp, letterSpacing = 0.sp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).then(modifier)
            .onPreviewKeyEvent { event ->
                if ((event.key != Key.Enter && event.key != Key.NumPadEnter) ||
                    editingValue.composition != null
                ) {
                    false
                } else {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        if (event.isShiftPressed) {
                            val current = editingValue
                            val selection = current.selection
                            updateEditor(current.copy(
                                text = current.text.replaceRange(selection.min, selection.max, "\n"),
                                selection = TextRange(selection.min + 1),
                            ))
                        } else {
                            onSend()
                        }
                    }
                    true
                }
            }
            .onFocusChanged { if (it.isFocused) BlockSelectState.close() },
        maxLines = 5,
        shape = SafeRoundedShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatComposerToolbar(
    thinking: Boolean,
    search: Boolean,
    onThinking: () -> Unit,
    onSearch: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    // Reserve the same space when Send replaces the two voice controls.
    val strings = interfaceStrings()
    val english = interfaceIsEnglish()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxWidth < 270.dp + 130.dp * scale
        val icons = maxWidth < 230.dp + (if (english) 100.dp else 78.dp) * scale
        Layout(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
            content = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CapsuleToggle(strings.text(R.string.chat_reasoning), thinking, {
                        Icon(WebIcons.Thinking, null, Modifier.size(16.dp))
                    }, compact = compact, iconOnly = icons, short = if (english) "Think" else "思考", onClick = onThinking)
                    CapsuleToggle(strings.text(R.string.chat_web_search), search, {
                        Icon(WebIcons.Globe, null, Modifier.size(16.dp))
                    }, compact = compact, iconOnly = icons, short = if (english) "Search" else "搜索", onClick = onSearch)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
            },
        ) { measurables, constraints ->
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val features = measurables[0].measure(childConstraints)
            val actions = measurables[1].measure(childConstraints)
            val width = constraints.maxWidth
            val fitsOnOneLine = features.width + 8.dp.roundToPx() + actions.width <= width
            val height = if (fitsOnOneLine) maxOf(features.height, actions.height)
                else features.height + 6.dp.roundToPx() + actions.height
            layout(width, constraints.constrainHeight(height)) {
                features.placeRelative(0, if (fitsOnOneLine) (height - features.height) / 2 else 0)
                val actionY = if (fitsOnOneLine) (height - actions.height) / 2 else features.height + 6.dp.roundToPx()
                actions.placeRelative(width - actions.width, actionY)
            }
        }
    }
}

@Composable
internal fun WelcomeView() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.brand_lockup_stacked),
                contentDescription = null,
                colorFilter = brandDarkTint(),
                contentScale = ContentScale.Fit,
                modifier = Modifier.width(150.dp),
            )
        }
    }
}

@Composable
internal fun ComposerCircleAction(
    desc: String,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (filled) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = if (filled) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.size(40.dp).semantics { contentDescription = desc },
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxSize()) { icon() }
    }
}

@Composable
internal fun CapsuleToggle(
    label: String, selected: Boolean, icon: @Composable () -> Unit,
    compact: Boolean = false, iconOnly: Boolean = false, short: String = label,
    onClick: () -> Unit,
) {
    val bg by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        animationSpec = tween(200),
        label = "capsuleBg",
    )
    val fg by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else cn.funthrive.gravbit.ui.theme.gravbitPillIdleFg(),
        animationSpec = tween(200),
        label = "capsuleFg",
    )
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .then(
                if (selected) Modifier
                else Modifier.border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                    CircleShape,
                ),
            )
            .semantics { contentDescription = label }
            .clickable { onClick() }
            .padding(horizontal = if (iconOnly) 12.dp else if (compact) 8.dp else 14.dp, vertical = if (iconOnly) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides fg) { icon() }
        if (!iconOnly) {
            Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
            Text(if (compact) short else label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
        }
    }
}
