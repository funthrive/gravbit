package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.ui.icons.IconLine
import cn.funthrive.gravbit.ui.theme.gravbitCardBg
import cn.funthrive.gravbit.ui.theme.gravbitPageBg
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.ByokEraseChoice
import cn.funthrive.gravbit.data.applyByokEraseChoice
import cn.funthrive.gravbit.data.SettingsStore
import cn.funthrive.gravbit.net.Updater
import kotlinx.coroutines.launch

/**
 * 设置页（视觉锚点批 Round 1，对照官方 f5df9bdf/ba38b73d）：
 * iOS 分组卡形态=分组标签（13 灰）+ 白圆角卡（20）+ 行（标签 16 + 右侧灰值/细 chevron，无分割线留白分组）；
 * About 组「检查更新」行右侧直接显示版本号；退出=独立卡。
 * BYOK 态：账户类行隐藏，数据控制=清除本机数据，退出=退出自带 Key（工单二）。
 * 动效：页面淡入、弹层 sheet、选中态色过渡——禁硬切。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val strings = interfaceStrings()
        val byok = ByokStore.isByok && ByokStore.hasKey
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // R31（#038-⑤）：进入设置即强刷 Meta，管理端改模型名一分钟内可见
    androidx.compose.runtime.LaunchedEffect(Unit) { cn.funthrive.gravbit.net.Meta.load(force = true) }
    val versionText = strings.text(R.string.ui_version_build, Updater.localVersionName(ctx), Updater.localVersionCode(ctx))
    var showModelSheet by remember { mutableStateOf(false) }
    var showStatusSheet by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }
    var confirmClearLocal by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    val englishByok = interfaceIsEnglish()
    val standaloneName = androidx.compose.ui.res.stringResource(cn.funthrive.gravbit.R.string.app_name)
    var showStandaloneHelp by remember { mutableStateOf(false) }
    if (showStandaloneHelp && byok) {
        AlertDialog(
            onDismissRequest = { showStandaloneHelp = false },
            title = { Text(if (englishByok) "Help and updates" else "帮助与更新") },
            text = {
                Text(if (englishByok)
                    "This is the standalone BYOK app. Use the same release page where you got this APK for updates. The official Gravbit app is a separate installation."
                else "这是独立 BYOK 版。更新时请回到下载此 APK 的原发布页；官网 Gravbit 是另一个应用。")
            },
            confirmButton = {
                TextButton(onClick = { showStandaloneHelp = false }) {
                    Text(if (englishByok) "Close" else "关闭")
                }
            },
        )
    }
    BackLayer("settingsSheets", 40) {
        when {
            showModelSheet -> { showModelSheet = false; true }
            showStatusSheet -> { showStatusSheet = false; true }
            showAppearanceSheet -> { showAppearanceSheet = false; true }
            showFontSheet -> { showFontSheet = false; true }
            else -> false
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(120)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
            // 顶栏：返回 + 居中标题（官方形态）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
            ) {
                // 官方返回钮：圆形浅灰底+细 chevron，无文字
                Surface(
                    onClick = { Session.navigateBack(Screen.Home) },
                    shape = CircleShape,
                    color = gravbitCardBg(),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        // Round 3 校准：官方返回=细 chevron「<」非全箭头
                        IconLine.IcChevronLeft(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Text(
                    strings.text(R.string.ui_settings),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (!byok) {
                GroupLabel(strings.text(R.string.ui_profile))
                SettingsCard {
                    SettingRow(strings.text(R.string.ui_account_settings), icon = { IconLine.IcAccount() }) { Session.navigate(Screen.Account) }
                    SettingRow(strings.text(R.string.ui_data_controls), icon = { IconLine.IcData() }) { Session.navigate(Screen.DataControls) }
                }
            } else {
                // R14 双模式：BYOK 也须有数据管理入口（导入/导出纯本地可用；删除/注销行在子页自动隐藏）
                GroupLabel(strings.text(R.string.ui_data))
                SettingsCard {
                    SettingRow(strings.text(R.string.ui_data_controls), icon = { IconLine.IcData() }) { Session.navigate(Screen.DataControls) }
                }
            }

            GroupLabel(strings.text(R.string.ui_application))
            SettingsCard {
                SettingRow(strings.text(R.string.ui_model), value = ChatEngineName.current(), icon = { IconLine.IcGlobe() }) { showModelSheet = true }
                SettingRow(strings.text(R.string.ui_appearance), value = appearanceName(strings), icon = { IconLine.IcSun() }) { showAppearanceSheet = true }
                SettingRow(strings.text(R.string.ui_text_size), value = fontScaleName(strings), icon = { IconLine.IaAA() }) { showFontSheet = true }
                InterfaceLanguageMenu(Modifier.padding(horizontal = 8.dp))
                SettingSwitchRow(strings.text(R.string.ui_fold_thinking), SettingsStore.thinkAutoCollapse) {
                    SettingsStore.updateThinkAutoCollapse(it)
                }
                // R6-8：深度思考/联网搜索两行删除（聊天框胶囊为唯一开关途径，去重复设置）
                // R9 追补-3：历史同步恒开（属主产品决策）——UI 删除，blob 键保留

            }

            GroupLabel(if (!byok) "关于" else if (englishByok) "About $standaloneName" else "关于 $standaloneName")
            SettingsCard {
                SettingRow(
                    if (byok && englishByok) "Local version" else "本地版本",
                    value = if (byok && englishByok)
                        Updater.localVersionName(ctx) + " · Build " + Updater.localVersionCode(ctx) else versionText,
                    icon = { IconLine.IcInfo() },
                )
                SettingRow(strings.text(R.string.ui_privacy), icon = { IconLine.IcDoc() }) { Session.navigate(Screen.Privacy) }
                // #231（属主口径）：key 相关两行仅 BYOK 模式显示，平台账号模式隐藏
                if (byok) {
                    // #225：用户可验证性——信任用户 CA，用户可用 mitmproxy/Fiddler 自行审计流量
                    SettingRow(strings.text(R.string.ui_connection_audit), icon = { IconLine.IcGlobe() })
                    // #226：本地 Key 状态自证（互斥模式：登录账号即物理删除）
                    SettingRow(
                        strings.text(R.string.ui_saved_key),
                        value = if (ByokStore.hasKey) strings.text(R.string.ui_key_saved, ByokStore.keyMasked()) else strings.text(R.string.ui_key_not_saved),
                        icon = { IconLine.IcInfo() },
                    )
                }
            }

            if (byok) {
                GroupLabel(strings.text(R.string.ui_local_data))
                SettingsCard {
                    SettingRow(if (englishByok) "Delete local conversations" else "清除本机对话数据", danger = true, icon = { IconLine.IcData() }) { confirmClearLocal = true }
                }
            }

            Spacer(Modifier.height(28.dp))
            SettingsCard {
                if (byok) {
                    SettingRow(if (englishByok) "Help and updates" else "帮助与更新", icon = { IconLine.IcHelp() }) {
                        showStandaloneHelp = true
                    }
                } else SettingRow("帮助与反馈", value = "support@gravbit.invalid", icon = { IconLine.IcHelp() }) {
                    try {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
                            data = android.net.Uri.parse("mailto:support@gravbit.invalid")
                            putExtra(android.content.Intent.EXTRA_SUBJECT, "Gravbit 反馈")
                        }
                        ctx.startActivity(android.content.Intent.createChooser(intent, strings.text(R.string.ui_email_send)))
                    } catch (_: Exception) {
                        GravitToast.show(strings.text(R.string.ui_email_unavailable))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            SettingsCard {
                // Round 3 裁决：退出=黑字（对齐官方 Log out）；数据销毁类保留红
                SettingRow(if (byok) (if (englishByok) "Remove API key" else "移除 API Key") else "退出登录", danger = false, icon = { IconLine.IcLogout() }) { confirmLogout = true }
            }
            Spacer(Modifier.height(28.dp))

            // —— 模型选择底部弹层（官方=子页；sheet 位移+淡入=自然动效）——
            if (showModelSheet) {
                androidx.compose.runtime.LaunchedEffect(Unit) { cn.funthrive.gravbit.net.Meta.load(force = true) }
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(onDismissRequest = { showModelSheet = false }, sheetState = sheetState) {
                    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                        Text(strings.text(R.string.ui_model), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
                        Text(
                            strings.text(R.string.ui_model_vision_hint),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        for (m in cn.funthrive.gravbit.net.Meta.models.ifEmpty {
                            listOf(
                                cn.funthrive.gravbit.net.Meta.ModelInfo(SettingsStore.MODEL_STANDARD, "V4-Flash", true),
                                cn.funthrive.gravbit.net.Meta.ModelInfo(SettingsStore.MODEL_FLAGSHIP, "V4-Pro", false),
                            )
                        }) {
                            SheetPickRow(
                                label = m.name,
                                subtitle = cn.funthrive.gravbit.net.Meta.priceOf(m.id),
                                badge = if (m.vision) strings.text(R.string.ui_model_vision) else strings.text(R.string.ui_model_text),
                                selected = SettingsStore.model == m.id,
                            ) {
                                SettingsStore.updateModel(m.id)
                                showModelSheet = false
                            }
                        }
                        cn.funthrive.gravbit.net.Meta.peakText().takeIf { it.isNotBlank() }?.let { notice ->
                            Text(
                                notice,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                }
            }
            // —— 服务状态：官方状态页/第三方监控/公告/X 四源入口（拥挤异常时先查官方） ——
            if (showStatusSheet) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(onDismissRequest = { showStatusSheet = false }, sheetState = sheetState) {
                    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                        Text(strings.text(R.string.ui_deepseek_status), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
                        Text(
                            strings.text(R.string.ui_status_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                        StatusLinkRow(strings.text(R.string.ui_deepseek_live), "https://status.deepseek.com")
                        StatusLinkRow(strings.text(R.string.ui_status_third_party), "https://www.deepseekstatus.com")
                        StatusLinkRow(strings.text(R.string.ui_deepseek_news), "https://api-docs.deepseek.com/news")
                        StatusLinkRow("DeepSeek X", "https://x.com/deepseek_ai")
                    }
                }
            }
            if (showFontSheet) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(onDismissRequest = { showFontSheet = false }, sheetState = sheetState) {
                    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                        Text(strings.text(R.string.ui_text_size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                        for ((v, n) in listOf("small" to strings.text(R.string.ui_text_small), "simple" to strings.text(R.string.ui_text_standard), "large" to strings.text(R.string.ui_text_large))) {
                            SheetPickRow(label = n, selected = SettingsStore.fontScale == v) {
                                SettingsStore.updateFontScale(v)
                                showFontSheet = false
                            }
                        }
                    }
                }
            }
            if (showAppearanceSheet) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(onDismissRequest = { showAppearanceSheet = false }, sheetState = sheetState) {
                    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                        Text(strings.text(R.string.ui_appearance), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                        for ((v, n) in listOf("system" to strings.text(R.string.ui_language_system), "light" to strings.text(R.string.ui_light), "dark" to strings.text(R.string.ui_dark))) {
                            SheetPickRow(label = n, selected = SettingsStore.themePreference == v) {
                                SettingsStore.updateThemePreference(v)
                                showAppearanceSheet = false
                            }
                        }
                    }
                }
            }
            }
        }

        if (confirmLogout && byok) {
            ByokExitDialog { confirmLogout = false }
        } else if (confirmLogout) {
            AlertDialog(
                onDismissRequest = { confirmLogout = false },
                title = { Text(if (byok) (if (englishByok) "Remove API key" else "移除 API Key") else "退出登录") },
                text = { Text(if (byok) (if (englishByok) "Removes only the saved API key and returns to setup. Conversations, drafts and attachments stay on this device." else "仅移除本机保存的 API Key 并返回设置。对话、草稿和附件保留在此设备。") else "退出后需要重新登录。") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmLogout = false
                        Session.logout()
                    }) { Text(strings.text(R.string.ui_confirm), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(strings.text(R.string.ui_cancel)) } },
            )
        }
        if (confirmClearLocal) {
            AlertDialog(
                onDismissRequest = { confirmClearLocal = false; applyByokEraseChoice(ByokEraseChoice.CANCEL, {}, {}) },
                title = { Text(if (englishByok) "Delete local conversations?" else "清除本机对话数据？") },
                text = {
                    Column {
                        Text(if (englishByok) "This permanently deletes the conversations stored on this device. The history export does not back up unsent drafts or settings." else "此操作将永久删除本机对话记录。历史导出不备份未发送草稿或设置。")
                        TextButton(onClick = {
                            confirmClearLocal = false
                            applyByokEraseChoice(ByokEraseChoice.EXPORT, { Session.navigate(Screen.DataControls) }, {})
                        }) { Text(if (englishByok) "Open history export" else "打开历史导出") }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClearLocal = false
                        applyByokEraseChoice(ByokEraseChoice.CONFIRM, {}, { AppChat.deleteAllLocal() })
                    }) { Text(if (englishByok) "Delete conversations" else "删除对话", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirmClearLocal = false }) { Text(if (englishByok) "Cancel" else "取消") } },
            )
        }
    }
}

/** 分组标签：13 灰非全大写，左侧对齐卡内文 */
@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontSize = 13.sp,
        color = Color(0xFF9E9EA3),
        modifier = Modifier.padding(start = 20.dp, top = 26.dp, bottom = 8.dp),
    )
}

/** 白圆角卡容器（深色 #1E1E1E），radius 20 */
@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(200))
            .background(gravbitCardBg(), RoundedCornerShape(20.dp))
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) { content() }
}

/** 行：标签 16 + 右侧灰值 + 细 chevron；无分割线（行间留白 6） */
@Composable
private fun SettingRow(label: String, value: String = "", danger: Boolean = false, icon: (@Composable () -> Unit)? = null, onClick: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by androidx.compose.animation.animateColorAsState(
        if (pressed) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else Color.Transparent,
        tween(140),
        label = "settingRowPress",
    )
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.992f else 1f,
        tween(140),
        label = "settingRowScale",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 2.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            )
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.size(14.dp))
        }
        Text(
            label,
            fontSize = 16.sp,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (value.isNotBlank()) {
            Text(value, fontSize = 13.5.sp, color = Color(0xFF8E8E93))
            Spacer(Modifier.size(6.dp))
        }
        Text("›", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
    }
}

/** 开关行（Switch 自带缓动） */
@Composable
private fun SwitchRow(label: String, checked: Boolean, icon: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { icon(); Spacer(Modifier.size(14.dp)) }
        Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedTrackColor = Color(0xFFD1D1D6),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** 弹层单选项：选中态=淡蓝胶囊底+勾，未选=白底（色过渡动画） */
@Composable
private fun SheetPickRow(label: String, selected: Boolean, subtitle: String? = null, badge: String? = null, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        animationSpec = tween(200),
        label = "pick",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
                if (!badge.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    ) {
                        Text(
                            badge,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (selected) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
    }
}

/** 外链行：整行可点，右侧外链箭头；失败静默（无浏览器时不打扰） */
@Composable
private fun StatusLinkRow(label: String, url: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(),
            ) {
                runCatching {
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text("↗", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun fontScaleName(strings: InterfaceStrings): String = when (SettingsStore.fontScale) {
    "small" -> strings.text(R.string.ui_text_small)
    "large" -> strings.text(R.string.ui_text_large)
    else -> strings.text(R.string.ui_text_standard)
}

private fun appearanceName(strings: InterfaceStrings): String = when (SettingsStore.themePreference) {
    "light" -> strings.text(R.string.ui_light)
    "dark" -> strings.text(R.string.ui_dark)
    else -> strings.text(R.string.ui_language_system)
}

/** 当前模型显示名（meta 驱动，未加载回退 id） */
private object ChatEngineName {
    fun current(): String = cn.funthrive.gravbit.net.Meta.displayName(SettingsStore.model)
}
