package cn.funthrive.gravbit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/** 视觉锚点规范令牌（2026-11-21）：大底柔和分层——页面浅灰/卡片纯白（深色 #141414/#1E1E1E） */
object GravbitTokens {
    val PageBgLight = Color(0xFFF7F7F8)
    val PageBgDark = Color(0xFF141414)
    val CardLight = Color(0xFFFFFFFF)
    val CardDark = Color(0xFF1E1E1E)
    // Round 4：淡紫病灶根治——行/胶囊底=中性灰族（官方 rgb(241,243,245)）
    val RowLight = Color(0xFFF1F3F5)
    val RowDark = Color(0xFF262628)
    // 拥挤提示条：比页面底更深的浅灰（官方输入框上方提示条）
    val BusyBgLight = Color(0xFFF2F3F5)
    val BusyBgDark = Color(0xFF2A2B2E)
    // 胶囊恒淡蓝：未选中=淡蓝底蓝字，选中=primaryContainer 加深一档
    val PillIdleBgLight = Color(0xFFE8EDFB)
    val PillIdleFgLight = Color(0xFF3B6FC4)
    val PillIdleBgDark = Color(0xFF1E2A40)
    val PillIdleFgDark = Color(0xFF9DB6E8)
    val ToastBg = Color(0xE6303030)
}

/** A-02：App 实际深浅（由 GravbitTheme 按用户偏好注入），品牌令牌只认此值 */
val LocalGravbitDark = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun gravbitPageBg(): Color = if (LocalGravbitDark.current) GravbitTokens.PageBgDark else GravbitTokens.PageBgLight

@Composable
fun gravbitCardBg(): Color = if (LocalGravbitDark.current) GravbitTokens.CardDark else GravbitTokens.CardLight

@Composable
fun gravbitRowBg(): Color = if (LocalGravbitDark.current) GravbitTokens.RowDark else GravbitTokens.RowLight

@Composable
fun gravbitBusyBg(): Color = if (LocalGravbitDark.current) GravbitTokens.BusyBgDark else GravbitTokens.BusyBgLight

/** R51（#089 重做）：拥挤提示四色（bg to fg），对齐 W-29；未知回灰 */
@Composable
fun gravbitBusyPalette(tone: String): Pair<Color, Color> {
    val dark = LocalGravbitDark.current
    return when (tone) {
        "red" -> if (dark) Color(0xFF3A1E1E) to Color(0xFFF3B4B4) else Color(0xFFFDECEC) to Color(0xFFB42318)
        "green" -> if (dark) Color(0xFF163A2A) to Color(0xFFA7E3C0) else Color(0xFFE8F7EE) to Color(0xFF1F7A45)
        "yellow" -> if (dark) Color(0xFF3A3016) to Color(0xFFF5D48A) else Color(0xFFFFF7E0) to Color(0xFF8A5A00)
        else -> gravbitBusyBg() to (if (dark) Color(0xFFE8EAED) else Color(0xFF1F2329))
    }
}

@Composable
fun gravbitPillIdleBg(): Color = if (LocalGravbitDark.current) GravbitTokens.PillIdleBgDark else GravbitTokens.PillIdleBgLight

@Composable
fun gravbitPillIdleFg(): Color = if (LocalGravbitDark.current) GravbitTokens.PillIdleFgDark else GravbitTokens.PillIdleFgLight

// Gravbit 品牌色：深蓝主色（章程 #082E83）+ logo 青绿点缀；无动态取色，保证品牌一致
private val BluePrimary = Color(0xFF082E83)
private val BlueLight = Color(0xFFB2C5FF)
private val BlueContainer = Color(0xFFDCE5FF)
private val BlueOnContainer = Color(0xFF001945)
private val TealAccent = Color(0xFF008A94)
private val TealDark = Color(0xFF63D4DE)

private val LightScheme = lightColorScheme(
    primary = BluePrimary,
    onPrimary = Color.White,
    primaryContainer = BlueContainer,
    onPrimaryContainer = BlueOnContainer,
    secondary = TealAccent,
    onSecondary = Color.White,
    background = GravbitTokens.PageBgLight,
    onBackground = Color(0xFF1A1A1A),
    surface = GravbitTokens.PageBgLight,
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFEFEFF1),
    onSurfaceVariant = Color(0xFF5F6368),
    outline = Color(0xFF74777F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFA),
    surfaceContainer = Color(0xFFF5F5F7),
    surfaceContainerHigh = Color(0xFFF0F1F3),
    surfaceContainerHighest = Color(0xFFEAEBED).copy(alpha = 1f),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

private val DarkScheme = darkColorScheme(
    primary = BlueLight,
    onPrimary = Color(0xFF002A78),
    primaryContainer = Color(0xFF0041B0),
    onPrimaryContainer = Color(0xFFDCE5FF),
    secondary = TealDark,
    onSecondary = Color(0xFF00363C),
    background = GravbitTokens.PageBgDark,
    onBackground = Color(0xFFE2E2E9),
    surface = GravbitTokens.PageBgDark,
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFC5C6D0),
    outline = Color(0xFF8F9099),
    surfaceContainerLowest = Color(0xFF101010),
    surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF1E1E1E),
    surfaceContainerHigh = Color(0xFF232323),
    surfaceContainerHighest = Color(0xFF282828),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

/** 极简圆角令牌：卡片/弹窗 16dp，按钮/输入 12dp（极简品牌语言） */
private val GravbitShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun GravbitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val typography = scaledTypography(cn.funthrive.gravbit.data.SettingsStore.fontScale)
    androidx.compose.runtime.CompositionLocalProvider(LocalGravbitDark provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = typography,
            shapes = GravbitShapes,
            content = content,
        )
    }
}

/** R6-② 字号缩放：官方 Font size 三档=simple 1.0/small 0.9/large 1.15，全局 typography 乘系数 */
private fun scaledTypography(scale: String): androidx.compose.material3.Typography {
    val factor = when (scale) {
        "small" -> 0.9f
        "large" -> 1.15f
        else -> 1.0f
    }
    val base = androidx.compose.material3.Typography()
    // 属主 2026-11-22：字体整体调高一个字号（1sp），再叠加用户字号档位
    fun androidx.compose.ui.text.TextStyle.bump(): androidx.compose.ui.text.TextStyle =
        copy(fontSize = androidx.compose.ui.unit.TextUnit(fontSize.value + 1f, fontSize.type))
    fun androidx.compose.ui.text.TextStyle.s(): androidx.compose.ui.text.TextStyle {
        val lh = if (lineHeight.isSpecified) lineHeight * factor else lineHeight
        return copy(fontSize = fontSize * factor, lineHeight = lh)
    }
    val bumped = base.copy(
        displayLarge = base.displayLarge.bump(), displayMedium = base.displayMedium.bump(), displaySmall = base.displaySmall.bump(),
        headlineLarge = base.headlineLarge.bump(), headlineMedium = base.headlineMedium.bump(), headlineSmall = base.headlineSmall.bump(),
        titleLarge = base.titleLarge.bump(), titleMedium = base.titleMedium.bump(), titleSmall = base.titleSmall.bump(),
        bodyLarge = base.bodyLarge.bump(), bodyMedium = base.bodyMedium.bump(), bodySmall = base.bodySmall.bump(),
        labelLarge = base.labelLarge.bump(), labelMedium = base.labelMedium.bump(), labelSmall = base.labelSmall.bump(),
    )
    // 属主 2026-11-22 视觉统一：正文 17sp / 行高 27sp（≈1.6），小字 14/21；
    // 默认 Material3 的 14/20 偏小，和 DeepSeek 参考排版差距明显。
    val tuned = bumped.copy(
        bodyLarge = bumped.bodyLarge.copy(fontSize = 17.sp, lineHeight = 27.sp, letterSpacing = 0.sp),
        bodyMedium = bumped.bodyMedium.copy(fontSize = 17.sp, lineHeight = 27.sp, letterSpacing = 0.sp),
        bodySmall = bumped.bodySmall.copy(fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
    )
    if (factor == 1.0f) return tuned
    return tuned.copy(
        displayLarge = tuned.displayLarge.s(), displayMedium = tuned.displayMedium.s(), displaySmall = tuned.displaySmall.s(),
        headlineLarge = tuned.headlineLarge.s(), headlineMedium = tuned.headlineMedium.s(), headlineSmall = tuned.headlineSmall.s(),
        titleLarge = tuned.titleLarge.s(), titleMedium = tuned.titleMedium.s(), titleSmall = tuned.titleSmall.s(),
        bodyLarge = tuned.bodyLarge.s(), bodyMedium = tuned.bodyMedium.s(), bodySmall = tuned.bodySmall.s(),
        labelLarge = tuned.labelLarge.s(), labelMedium = tuned.labelMedium.s(), labelSmall = tuned.labelSmall.s(),
    )
}
