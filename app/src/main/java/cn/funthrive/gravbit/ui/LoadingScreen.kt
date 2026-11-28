package cn.funthrive.gravbit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.R

/** 启动校验过渡页：竖版 lockup（真透明底）——R7-⑤ 属主定案：开屏不去转圈，静态图案即可 */
@Composable
fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.brand_lockup_stacked),
                contentDescription = null,
                colorFilter = brandDarkTint(),
                contentScale = ContentScale.Fit,
                modifier = Modifier.width(160.dp),
            )

        }
    }
}

/** R7-⑤：全局静态加载标识=品牌 mark 停着（属主口径"去掉转圈图案停着就好"；深浅自动切，可 tint） */
@Composable
fun BusyMark(modifier: Modifier = Modifier.size(20.dp), tint: Color? = null) {
    Image(
        painter = painterResource(R.drawable.brand_mark),
        contentDescription = null,
        colorFilter = tint?.let { androidx.compose.ui.graphics.ColorFilter.tint(it) } ?: brandDarkTint(),
        contentScale = ContentScale.Fit,
        modifier = modifier,
    )
}
