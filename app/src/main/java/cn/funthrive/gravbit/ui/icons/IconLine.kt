package cn.funthrive.gravbit.ui.icons

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * 线性图标集（视觉锚点批 Round 2，统括规格：24dp 画布 / 2dp 线宽 / 圆端点圆拐角 / 深灰 #444）。
 * 实现=Canvas stroke（ImageVector 仅支持填充，无法保证统一 2dp 描边规格——Canvas 才是该规格的正解）。
 * 用法：IconLine.IcAccount() 尺寸经 modifier 传入；颜色默认 line，可参数覆盖。
 */
object IconLine {

    val Default = Color(0xFF444444)

    @Composable
    fun Base(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified, content: DrawScope.(Float, Stroke, Color) -> Unit) {
        // 未显式指定色=跟随内容色（浅色≈#444 观感、深色自动变亮；显式传色者不受影响）
        val c = if (color == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else color
        Canvas(modifier) {
            val u = size.width / 24f // 单位刻度（任意尺寸等比缩放）
            val stroke = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            content(u, stroke, c)
        }
    }

    /** 账号：人形（头圆+肩弧） */
    @Composable
    fun IcAccount(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 3.4f * u, center = Offset(12 * u, 8.2f * u), style = stroke)
        val p = Path().apply {
            moveTo(5.2f * u, 19.2f * u)
            quadraticTo(5.2f * u, 14.6f * u, 12f * u, 14.6f * u)
            quadraticTo(18.8f * u, 14.6f * u, 18.8f * u, 19.2f * u)
        }
        drawPath(p, c, style = stroke)
    }

    /** 数据：圆柱（顶椭圆+侧线+底弧） */
    @Composable
    fun IcData(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawOval(c, topLeft = Offset(5.5f * u, 4.2f * u), size = Size(13f * u, 5f * u), style = stroke)
        drawLine(c, Offset(5.5f * u, 6.8f * u), Offset(5.5f * u, 17.2f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(18.5f * u, 6.8f * u), Offset(18.5f * u, 17.2f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val p = Path().apply {
            moveTo(5.5f * u, 17.2f * u)
            quadraticTo(12f * u, 20.6f * u, 18.5f * u, 17.2f * u)
        }
        drawPath(p, c, style = stroke)
    }

    /** 地球：圆+经线弧+纬线 */
    @Composable
    fun IcGlobe(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 8f * u, center = Offset(12 * u, 12 * u), style = stroke)
        drawLine(c, Offset(4f * u, 12 * u), Offset(20f * u, 12 * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val p = Path().apply {
            moveTo(12f * u, 4f * u)
            quadraticTo(7.6f * u, 12f * u, 12f * u, 20f * u)
            moveTo(12f * u, 4f * u)
            quadraticTo(16.4f * u, 12f * u, 12f * u, 20f * u)
        }
        drawPath(p, c, style = stroke)
    }

    /** 太阳（外观）：中心圆+八射线 */
    @Composable
    fun IcSun(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 4f * u, center = Offset(12 * u, 12 * u), style = stroke)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val cx = Math.cos(a).toFloat(); val sy = Math.sin(a).toFloat()
            drawLine(c, Offset((12 + 6.6f * cx) * u, (12 + 6.6f * sy) * u), Offset((12 + 9f * cx) * u, (12 + 9f * sy) * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
    }

    /** AA（字号）：大小两 A */
    @Composable
    fun IaAA(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val big = Path().apply {
            moveTo(2.6f * u, 18.4f * u); lineTo(7.4f * u, 5.4f * u); lineTo(12.2f * u, 18.4f * u)
            moveTo(4.4f * u, 14f * u); lineTo(10.4f * u, 14f * u)
        }
        drawPath(big, c, style = stroke)
        val small = Path().apply {
            moveTo(13.8f * u, 18.4f * u); lineTo(17f * u, 9.6f * u); lineTo(20.2f * u, 18.4f * u)
            moveTo(15f * u, 15.4f * u); lineTo(19f * u, 15.4f * u)
        }
        drawPath(small, c, style = stroke)
    }

    /** 喇叭（语音）：喇叭体+两声波弧 */
    @Composable
    fun IcSpeaker(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val body = Path().apply {
            moveTo(4f * u, 9.6f * u); lineTo(7.6f * u, 9.6f * u); lineTo(12f * u, 5.4f * u)
            lineTo(12f * u, 18.6f * u); lineTo(7.6f * u, 14.4f * u); lineTo(4f * u, 14.4f * u); close()
        }
        drawPath(body, c, style = stroke)
        val w1 = Path().apply { moveTo(15f * u, 8.8f * u); quadraticTo(17.4f * u, 12f * u, 15f * u, 15.2f * u) }
        drawPath(w1, c, style = stroke)
        val w2 = Path().apply { moveTo(17.4f * u, 6.4f * u); quadraticTo(21f * u, 12f * u, 17.4f * u, 17.6f * u) }
        drawPath(w2, c, style = stroke)
    }

    /** 自动朗读：喇叭 + 动态斜线（slashProgress=1 显示斜线，0 完全消失；滑出+淡出） */
    @Composable
    fun IcSpeakerMute(
        modifier: Modifier = Modifier.size(24.dp),
        color: Color = Color.Unspecified,
        slashProgress: Float = 0f,
    ) = Base(modifier, color) { u, stroke, c ->
        val body = Path().apply {
            moveTo(4.2f * u, 9.4f * u); lineTo(7.8f * u, 9.4f * u); lineTo(12.2f * u, 5.2f * u)
            lineTo(12.2f * u, 18.8f * u); lineTo(7.8f * u, 14.6f * u); lineTo(4.2f * u, 14.6f * u); close()
        }
        drawPath(body, c, style = stroke)
        val w1 = Path().apply { moveTo(15.2f * u, 8.8f * u); quadraticTo(17.6f * u, 12f * u, 15.2f * u, 15.2f * u) }
        drawPath(w1, c, style = stroke)
        val w2 = Path().apply { moveTo(17.6f * u, 6.2f * u); quadraticTo(21.2f * u, 12f * u, 17.6f * u, 17.8f * u) }
        drawPath(w2, c, style = stroke)
        if (slashProgress > 0.01f) {
            val p = slashProgress.coerceIn(0f, 1f)
            val shift = (1f - p) * 8f * u
            drawLine(
                color = c.copy(alpha = p),
                start = Offset(3.6f * u + shift, 3.6f * u + shift),
                end = Offset(20.4f * u + shift, 20.4f * u + shift),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round,
            )
        }
    }

    /** 会话气泡（搜索行圆形图标）：圆角矩形+左下尾巴 */
    @Composable
    fun IcChatBubble(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val p = Path().apply {
            moveTo(4.5f * u, 7f * u)
            quadraticTo(4.5f * u, 5.2f * u, 6.3f * u, 5.2f * u)
            lineTo(17.7f * u, 5.2f * u)
            quadraticTo(19.5f * u, 5.2f * u, 19.5f * u, 7f * u)
            lineTo(19.5f * u, 14.2f * u)
            quadraticTo(19.5f * u, 16f * u, 17.7f * u, 16f * u)
            lineTo(9.6f * u, 16f * u)
            lineTo(5.6f * u, 19.2f * u)
            lineTo(5.6f * u, 16f * u)
            quadraticTo(4.5f * u, 16f * u, 4.5f * u, 14.2f * u)
            close()
        }
        drawPath(p, c, style = stroke)
    }

    /** ⓘ（更新/关于）：圆+感叹 */
    @Composable
    fun IcInfo(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 8.2f * u, center = Offset(12 * u, 12 * u), style = stroke)
        drawLine(c, Offset(12f * u, 7.4f * u), Offset(12f * u, 7.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(12f * u, 11f * u), Offset(12f * u, 16.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 文档（协议）：折角页+两横线 */
    @Composable
    fun IcDoc(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val p = Path().apply {
            moveTo(6.6f * u, 3.6f * u); lineTo(14f * u, 3.6f * u); lineTo(17.4f * u, 7f * u)
            lineTo(17.4f * u, 20.4f * u); lineTo(6.6f * u, 20.4f * u); close()
            moveTo(14f * u, 3.6f * u); lineTo(14f * u, 7f * u); lineTo(17.4f * u, 7f * u)
        }
        drawPath(p, c, style = stroke)
        drawLine(c, Offset(9.4f * u, 11.6f * u), Offset(14.6f * u, 11.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(9.4f * u, 15.4f * u), Offset(14.6f * u, 15.4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** ？（帮助）：圆+问号 */
    @Composable
    fun IcHelp(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 8.2f * u, center = Offset(12 * u, 12 * u), style = stroke)
        val q = Path().apply {
            moveTo(9.6f * u, 9.4f * u)
            quadraticTo(9.6f * u, 7f * u, 12f * u, 7f * u)
            quadraticTo(14.4f * u, 7f * u, 14.4f * u, 9.4f * u)
            quadraticTo(14.4f * u, 11.4f * u, 12f * u, 12.6f * u)
            lineTo(12f * u, 14.8f * u)
        }
        drawPath(q, c, style = stroke)
        drawLine(c, Offset(12f * u, 17.4f * u), Offset(12f * u, 17.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 退出：门框+右箭头 */
    @Composable
    fun IcLogout(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val door = Path().apply {
            moveTo(13.4f * u, 4.4f * u); lineTo(5.6f * u, 4.4f * u); lineTo(5.6f * u, 19.6f * u); lineTo(13.4f * u, 19.6f * u)
        }
        drawPath(door, c, style = stroke)
        drawLine(c, Offset(10f * u, 12 * u), Offset(19f * u, 12 * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val ar = Path().apply {
            moveTo(15.6f * u, 8.6f * u); lineTo(19f * u, 12 * u); lineTo(15.6f * u, 15.4f * u)
        }
        drawPath(ar, c, style = stroke)
    }

    /** 勾选（对勾） */
    @Composable
    fun IcCheck(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val p = Path().apply { moveTo(5f * u, 12.6f * u); lineTo(10f * u, 17.4f * u); lineTo(19f * u, 7.2f * u) }
        drawPath(p, c, style = stroke)
    }

    /** 圆圈（多选未选态） */
    @Composable
    fun IcCircle(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 7.6f * u, center = Offset(12f * u, 12f * u), style = stroke)
    }

    /** 分享（三节点两连线） */
    @Composable
    fun IcShare(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 2.6f * u, center = Offset(17.4f * u, 6.4f * u), style = stroke)
        drawCircle(c, radius = 2.6f * u, center = Offset(17.4f * u, 17.6f * u), style = stroke)
        drawCircle(c, radius = 2.6f * u, center = Offset(6.8f * u, 12f * u), style = stroke)
        drawLine(c, Offset(9.1f * u, 10.8f * u), Offset(15.1f * u, 7.3f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(9.1f * u, 13.2f * u), Offset(15.1f * u, 16.7f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 分享=官方右向弯曲箭头（R9-修正2 s_008/s_048 对帧：头括号+弧形箭身+左下弯尾） */
    @Composable
    fun IcShareCurved(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        // R29（令 #032-B）：对照 official-video-frames f_033 重绘——官方=右向弯尾箭头轮廓
        // （弧形尾巴自左下卷上，接箭头背板，尖端朝右，底部内凹），单笔闭合、圆角连接。
        val p = Path().apply {
            moveTo(6.0f * u, 18.4f * u)
            cubicTo(5.2f * u, 12.8f * u, 8.4f * u, 9.4f * u, 13.2f * u, 8.9f * u)
            lineTo(13.2f * u, 6.8f * u)
            lineTo(19.6f * u, 12.2f * u)
            lineTo(13.2f * u, 17.6f * u)
            lineTo(13.2f * u, 15.8f * u)
            cubicTo(10.6f * u, 15.9f * u, 8.2f * u, 16.7f * u, 6.0f * u, 18.4f * u)
        }
        drawPath(p, c, style = stroke)
    }

    /** 举报（旗） */
    @Composable
    fun IcFlag(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawLine(c, Offset(6f * u, 4.2f * u), Offset(6f * u, 20f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val flag = Path().apply {
            moveTo(6f * u, 4.6f * u); lineTo(17.4f * u, 7.4f * u); lineTo(6f * u, 10.6f * u); close()
        }
        drawPath(flag, c, style = stroke)
    }

    /** 赞（拇指向上） */
    @Composable
    fun IcLike(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val thumb = Path().apply {
            moveTo(7.2f * u, 18.6f * u)
            lineTo(7.2f * u, 10.4f * u)
            lineTo(11.4f * u, 4.2f * u)
            quadraticTo(12.6f * u, 3.2f * u, 13.2f * u, 4.6f * u)
            quadraticTo(13.7f * u, 5.8f * u, 13.3f * u, 7.4f * u)
            lineTo(12.8f * u, 9.4f * u)
            lineTo(17.4f * u, 9.4f * u)
            quadraticTo(18.9f * u, 9.5f * u, 18.7f * u, 11f * u)
            lineTo(17.6f * u, 16.6f * u)
            quadraticTo(17.4f * u, 18.4f * u, 15.6f * u, 18.6f * u)
            close()
        }
        drawPath(thumb, c, style = stroke)
        drawLine(c, Offset(4.6f * u, 10.2f * u), Offset(7.2f * u, 10.2f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(4.6f * u, 10.2f * u), Offset(4.6f * u, 18.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(4.6f * u, 18.6f * u), Offset(7.2f * u, 18.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 踩（拇指向下） */
    @Composable
    fun IcDislike(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val thumb = Path().apply {
            moveTo(7.2f * u, 5.4f * u)
            lineTo(7.2f * u, 13.6f * u)
            lineTo(11.4f * u, 19.8f * u)
            quadraticTo(12.6f * u, 20.8f * u, 13.2f * u, 19.4f * u)
            quadraticTo(13.7f * u, 18.2f * u, 13.3f * u, 16.6f * u)
            lineTo(12.8f * u, 14.6f * u)
            lineTo(17.4f * u, 14.6f * u)
            quadraticTo(18.9f * u, 14.5f * u, 18.7f * u, 13f * u)
            lineTo(17.6f * u, 7.4f * u)
            quadraticTo(17.4f * u, 5.6f * u, 15.6f * u, 5.4f * u)
            close()
        }
        drawPath(thumb, c, style = stroke)
        drawLine(c, Offset(4.6f * u, 13.8f * u), Offset(7.2f * u, 13.8f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(4.6f * u, 13.8f * u), Offset(4.6f * u, 5.4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(4.6f * u, 5.4f * u), Offset(7.2f * u, 5.4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 拍照（机身+取景凸台+镜头圆） */
    @Composable
    fun IcCamera(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val body = Path().apply {
            moveTo(4.4f * u, 8.8f * u)
            lineTo(8.6f * u, 8.8f * u); lineTo(10f * u, 6.2f * u); lineTo(14f * u, 6.2f * u)
            lineTo(15.4f * u, 8.8f * u); lineTo(19.6f * u, 8.8f * u)
            lineTo(19.6f * u, 17.8f * u); lineTo(4.4f * u, 17.8f * u); close()
        }
        drawPath(body, c, style = stroke)
        drawCircle(c, radius = 3.2f * u, center = Offset(12f * u, 13.4f * u), style = stroke)
    }

    /** 置顶（图钉=上箭头+底线） */
    @Composable
    fun IcPin(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawLine(c, Offset(12f * u, 4.6f * u), Offset(12f * u, 14.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val head = Path().apply { moveTo(8.2f * u, 8.4f * u); lineTo(12f * u, 4.6f * u); lineTo(15.8f * u, 8.4f * u) }
        drawPath(head, c, style = stroke)
        drawLine(c, Offset(7f * u, 19.4f * u), Offset(17f * u, 19.4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 删除（垃圾桶）：盖+提手+桶身两竖线 */
    @Composable
    fun IcTrash(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawLine(c, Offset(4.8f * u, 7f * u), Offset(19.2f * u, 7f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val handle = Path().apply { moveTo(9.4f * u, 7f * u); lineTo(9.4f * u, 4.8f * u); lineTo(14.6f * u, 4.8f * u); lineTo(14.6f * u, 7f * u) }
        drawPath(handle, c, style = stroke)
        val body = Path().apply {
            moveTo(6.6f * u, 7f * u); lineTo(7.4f * u, 19.4f * u); lineTo(16.6f * u, 19.4f * u); lineTo(17.4f * u, 7f * u)
        }
        drawPath(body, c, style = stroke)
        drawLine(c, Offset(10.4f * u, 10f * u), Offset(10.6f * u, 16.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(13.6f * u, 10f * u), Offset(13.4f * u, 16.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 放大镜（搜索条前缀） */
    @Composable
    fun IcSearch(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 6f * u, center = Offset(10.4f * u, 10.4f * u), style = stroke)
        drawLine(c, Offset(15f * u, 15f * u), Offset(20f * u, 20f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 细左 chevron（返回钮，官方=「<」非全箭头） */
    @Composable
    fun IcChevronLeft(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val p = Path().apply {
            moveTo(14.6f * u, 5.2f * u); lineTo(8.2f * u, 12f * u); lineTo(14.6f * u, 18.8f * u)
        }
        drawPath(p, c, style = stroke)
    }

    /** 思绪星芒（深度思考）：大四尖芒+小芒 */
    @Composable
    fun IcThink(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val big = Path().apply {
            moveTo(10.6f * u, 3.4f * u)
            quadraticTo(11.5f * u, 8.6f * u, 16.8f * u, 9.5f * u)
            quadraticTo(11.5f * u, 10.4f * u, 10.6f * u, 15.6f * u)
            quadraticTo(9.7f * u, 10.4f * u, 4.4f * u, 9.5f * u)
            quadraticTo(9.7f * u, 8.6f * u, 10.6f * u, 3.4f * u)
            close()
        }
        drawPath(big, c, style = stroke)
        val small = Path().apply {
            moveTo(17.6f * u, 14f * u)
            quadraticTo(18.2f * u, 17.3f * u, 21.4f * u, 17.9f * u)
            quadraticTo(18.2f * u, 18.5f * u, 17.6f * u, 21.8f * u)
            quadraticTo(17f * u, 18.5f * u, 13.8f * u, 17.9f * u)
            quadraticTo(17f * u, 17.3f * u, 17.6f * u, 14f * u)
            close()
        }
        drawPath(small, c, style = stroke)
    }

    /** 放大镜+地球（联网搜索）：地球小圆内十字经纬+镜柄 */
    @Composable
    fun IcWebSearch(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawCircle(c, radius = 5.6f * u, center = Offset(10.2f * u, 10.2f * u), style = stroke)
        drawLine(c, Offset(4.9f * u, 10.2f * u), Offset(15.5f * u, 10.2f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val mer = Path().apply {
            moveTo(10.2f * u, 4.6f * u)
            quadraticTo(7.6f * u, 10.2f * u, 10.2f * u, 15.8f * u)
            moveTo(10.2f * u, 4.6f * u)
            quadraticTo(12.8f * u, 10.2f * u, 10.2f * u, 15.8f * u)
        }
        drawPath(mer, c, style = stroke)
        drawLine(c, Offset(14.2f * u, 14.2f * u), Offset(19.6f * u, 19.6f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 双箭头循环（历史同步）：上下两段圆弧+两端箭头 */
    @Composable
    fun IcSync(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val rect = androidx.compose.ui.geometry.Rect(4.5f * u, 4.5f * u, 19.5f * u, 19.5f * u)
        drawArc(c, startAngle = 205f, sweepAngle = 130f, useCenter = false, topLeft = rect.topLeft, size = rect.size, style = stroke)
        drawArc(c, startAngle = 25f, sweepAngle = 130f, useCenter = false, topLeft = rect.topLeft, size = rect.size, style = stroke)
        // 上弧末端（335°≈(19.7,8.6)）箭头指向右下
        val a1 = Path().apply {
            moveTo(16.6f * u, 7.9f * u); lineTo(19.8f * u, 8.9f * u); lineTo(19.6f * u, 5.6f * u)
        }
        drawPath(a1, c, style = stroke)
        // 下弧末端（155°≈(4.3,15.4)）箭头指向左上
        val a2 = Path().apply {
            moveTo(7.4f * u, 16.1f * u); lineTo(4.2f * u, 15.1f * u); lineTo(4.4f * u, 18.4f * u)
        }
        drawPath(a2, c, style = stroke)
    }

    /** 麦克风（语音输入入口）：胶囊+支架 */
    @Composable
    fun IcMic(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val capsule = Path().apply {
            moveTo(9f * u, 7.2f * u)
            quadraticTo(9f * u, 4.2f * u, 12f * u, 4.2f * u)
            quadraticTo(15f * u, 4.2f * u, 15f * u, 7.2f * u)
            lineTo(15f * u, 11.8f * u)
            quadraticTo(15f * u, 14.8f * u, 12f * u, 14.8f * u)
            quadraticTo(9f * u, 14.8f * u, 9f * u, 11.8f * u)
            close()
        }
        drawPath(capsule, c, style = stroke)
        drawArc(
            c,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(7f * u, 7.4f * u),
            size = Size(10f * u, 9f * u),
            style = stroke,
        )
        drawLine(c, Offset(12f * u, 16.4f * u), Offset(12f * u, 19.4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(9.4f * u, 19.4f * u), Offset(14.6f * u, 19.4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 键盘（语音模式返回文字输入） */
    @Composable
    fun IcKeyboard(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawRoundRect(
            c,
            topLeft = Offset(3.2f * u, 6.8f * u),
            size = Size(17.6f * u, 10.4f * u),
            cornerRadius = CornerRadius(2.2f * u, 2.2f * u),
            style = stroke,
        )
        for (x in listOf(6.2f, 9.2f, 12f, 14.8f, 17.8f)) {
            drawCircle(c, radius = 0.55f * u, center = Offset(x * u, 10.2f * u))
        }
        for (x in listOf(7.6f, 12f, 16.4f)) {
            drawCircle(c, radius = 0.55f * u, center = Offset(x * u, 12.7f * u))
        }
        drawLine(c, Offset(8.6f * u, 15.1f * u), Offset(15.4f * u, 15.1f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 相册（附件来源）：圆角框+山脊+日点 */
    @Composable
    fun IcPhoto(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val frame = Path().apply {
            moveTo(4.6f * u, 8.2f * u)
            quadraticTo(4.6f * u, 5.8f * u, 7f * u, 5.8f * u)
            lineTo(17f * u, 5.8f * u)
            quadraticTo(19.4f * u, 5.8f * u, 19.4f * u, 8.2f * u)
            lineTo(19.4f * u, 16.4f * u)
            quadraticTo(19.4f * u, 18.8f * u, 17f * u, 18.8f * u)
            lineTo(7f * u, 18.8f * u)
            quadraticTo(4.6f * u, 18.8f * u, 4.6f * u, 16.4f * u)
            close()
        }
        drawPath(frame, c, style = stroke)
        val ridge = Path().apply {
            moveTo(6.4f * u, 16.8f * u); lineTo(10.6f * u, 11.4f * u); lineTo(13.6f * u, 14.8f * u)
            lineTo(15.8f * u, 12.4f * u); lineTo(17.8f * u, 14.8f * u)
        }
        drawPath(ridge, c, style = stroke)
        drawCircle(c, radius = 1.3f * u, center = Offset(15.8f * u, 9f * u))
    }

    /** 星标（个性化，预留） */
    @Composable
    fun IcStar(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val p = Path().apply {
            moveTo(12f * u, 4.4f * u); lineTo(14.4f * u, 9.4f * u); lineTo(19.8f * u, 10f * u)
            lineTo(15.9f * u, 13.8f * u); lineTo(17f * u, 19.2f * u); lineTo(12f * u, 16.5f * u)
            lineTo(7f * u, 19.2f * u); lineTo(8.1f * u, 13.8f * u); lineTo(4.2f * u, 10f * u)
            lineTo(9.6f * u, 9.4f * u); close()
        }
        drawPath(p, c, style = stroke)
    }

    /**
     * R28（令 #031-B）：播放中三竖条（等化器）。
     * 绿色 #34A853，三根圆头竖条高度错相脉动，600ms 往返=1.2s 循环；
     * 仅在 TtsState.speaking=true 时组合进树，停止即移除（零动画）。
     */
    @Composable
    fun IcVoiceBars(
        modifier: Modifier = Modifier.size(18.dp),
        color: Color = Color(0xFF34A853),
    ) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "voiceBars")
        val h1 by t.animateFloat(
            0.35f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(600),
                androidx.compose.animation.core.RepeatMode.Reverse,
                androidx.compose.animation.core.StartOffset(0),
            ),
            label = "bar1",
        )
        val h2 by t.animateFloat(
            0.35f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(600),
                androidx.compose.animation.core.RepeatMode.Reverse,
                androidx.compose.animation.core.StartOffset(200),
            ),
            label = "bar2",
        )
        val h3 by t.animateFloat(
            0.35f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(600),
                androidx.compose.animation.core.RepeatMode.Reverse,
                androidx.compose.animation.core.StartOffset(400),
            ),
            label = "bar3",
        )
        Canvas(modifier) {
            val u = size.width / 24f
            val w = 4f * u
            val gap = (size.width - 3f * w) / 2f
            val maxH = 16f * u
            val cy = size.height / 2f
            fun bar(x: Float, frac: Float) {
                val bh = maxH * frac
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, cy - bh / 2f),
                    size = Size(w, bh),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f, w / 2f),
                )
            }
            bar(0f, h1)
            bar(w + gap, h2)
            bar(2f * (w + gap), h3)
        }
    }
    /** 复制：两张错位圆角纸（表格/代码工具条） */
    @Composable
    fun IcCopyLines(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawRoundRect(
            color = c,
            topLeft = Offset(8.5f * u, 3.5f * u),
            size = Size(11f * u, 12f * u),
            cornerRadius = CornerRadius(2f * u, 2f * u),
            style = stroke,
        )
        drawRoundRect(
            color = c,
            topLeft = Offset(4.5f * u, 8.5f * u),
            size = Size(11f * u, 12f * u),
            cornerRadius = CornerRadius(2f * u, 2f * u),
            style = stroke,
        )
    }

    /** 下载：向下箭头 + 托盘 */
    @Composable
    fun IcDownload(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawLine(c, Offset(12f * u, 4f * u), Offset(12f * u, 14.5f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(8f * u, 10.5f * u); lineTo(12f * u, 14.5f * u); lineTo(16f * u, 10.5f * u)
        }
        drawPath(arrow, c, style = stroke)
        val tray = Path().apply {
            moveTo(5f * u, 16.5f * u); lineTo(5f * u, 19.5f * u); lineTo(19f * u, 19.5f * u); lineTo(19f * u, 16.5f * u)
        }
        drawPath(tray, c, style = stroke)
    }

    /** 放大：两向外斜箭头 */
    @Composable
    fun IcExpand(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawLine(c, Offset(14f * u, 10f * u), Offset(20f * u, 4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(20f * u, 4f * u), Offset(15f * u, 4f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(20f * u, 4f * u), Offset(20f * u, 9f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(10f * u, 14f * u), Offset(4f * u, 20f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(4f * u, 20f * u), Offset(9f * u, 20f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(c, Offset(4f * u, 20f * u), Offset(4f * u, 15f * u), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }

    /** 旋转手机：竖屏矩形 + 外弧箭头（放大页横竖切换） */
    @Composable
    fun IcRotate(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        drawRoundRect(
            color = c,
            topLeft = Offset(8.5f * u, 4.5f * u),
            size = Size(7f * u, 15f * u),
            cornerRadius = CornerRadius(2f * u, 2f * u),
            style = stroke,
        )
        val arc = Path().apply {
            moveTo(18f * u, 7f * u)
            cubicTo(21.5f * u, 10f * u, 21.5f * u, 14f * u, 18f * u, 17f * u)
        }
        drawPath(arc, c, style = stroke)
        val head = Path().apply {
            moveTo(18f * u, 7f * u); lineTo(20.5f * u, 8.5f * u); lineTo(21.2f * u, 5.6f * u)
        }
        drawPath(head, c, style = stroke)
    }
    @Composable
    fun IcLink(modifier: Modifier = Modifier.size(24.dp), color: Color = Color.Unspecified) = Base(modifier, color) { u, stroke, c ->
        val left = Path().apply {
            moveTo(10.2f * u, 13.8f * u)
            lineTo(8.2f * u, 15.8f * u)
            cubicTo(5.8f * u, 18.2f * u, 8.2f * u, 20.6f * u, 10.6f * u, 18.2f * u)
            lineTo(14.6f * u, 14.2f * u)
            cubicTo(17f * u, 11.8f * u, 14.6f * u, 9.4f * u, 12.2f * u, 11.8f * u)
            lineTo(11f * u, 13f * u)
        }
        val right = Path().apply {
            moveTo(13.8f * u, 10.2f * u)
            lineTo(15.8f * u, 8.2f * u)
            cubicTo(18.2f * u, 5.8f * u, 20.6f * u, 8.2f * u, 18.2f * u, 10.6f * u)
            lineTo(14.2f * u, 14.6f * u)
            cubicTo(11.8f * u, 17f * u, 9.4f * u, 14.6f * u, 11.8f * u, 12.2f * u)
            lineTo(13f * u, 11f * u)
        }
        drawPath(left, c, style = stroke)
        drawPath(right, c, style = stroke)
    }

}
