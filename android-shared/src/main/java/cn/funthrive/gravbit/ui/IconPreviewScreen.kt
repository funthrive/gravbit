package cn.funthrive.gravbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.ui.icons.IconLine

/** 图标预览表（调试入口 intent extra preview-icons；白底 40dp 排开+名称，供统括审规格） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconPreviewScreen() {
    val icons: List<Pair<String, @Composable () -> Unit>> = listOf(
        "账号" to { IconLine.IcAccount(Modifier.size(40.dp)) },
        "数据" to { IconLine.IcData(Modifier.size(40.dp)) },
        "语言" to { IconLine.IcGlobe(Modifier.size(40.dp)) },
        "外观" to { IconLine.IcSun(Modifier.size(40.dp)) },
        "字号" to { IconLine.IaAA(Modifier.size(40.dp)) },
        "语音" to { IconLine.IcSpeaker(Modifier.size(40.dp)) },
        "更新" to { IconLine.IcInfo(Modifier.size(40.dp)) },
        "协议" to { IconLine.IcDoc(Modifier.size(40.dp)) },
        "帮助" to { IconLine.IcHelp(Modifier.size(40.dp)) },
        "退出" to { IconLine.IcLogout(Modifier.size(40.dp)) },
        "个性化" to { IconLine.IcStar(Modifier.size(40.dp)) },
        "思考芒" to { IconLine.IcThink(Modifier.size(40.dp)) },
        "网搜镜" to { IconLine.IcWebSearch(Modifier.size(40.dp)) },
        "同步环" to { IconLine.IcSync(Modifier.size(40.dp)) },
        "相册" to { IconLine.IcPhoto(Modifier.size(40.dp)) },
        "返回角" to { IconLine.IcChevronLeft(Modifier.size(40.dp)) },
        "置顶钉" to { IconLine.IcPin(Modifier.size(40.dp)) },
        "删除桶" to { IconLine.IcTrash(Modifier.size(40.dp)) },
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Text("图标预览 · 24dp 基准 / 2dp 线宽 / 圆端点 / #444", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 16.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            for ((name, draw) in icons) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    draw()
                    Text(name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}
