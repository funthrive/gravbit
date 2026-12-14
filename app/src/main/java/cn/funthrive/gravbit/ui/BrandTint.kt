package cn.funthrive.gravbit.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ColorFilter
import cn.funthrive.gravbit.ui.theme.LocalGravbitDark

/** #118 属主口径：黑夜模式品牌 logo/文字商标=去色极简（单色 tint）。 */
@Composable
fun brandDarkTint(): ColorFilter? =
    if (LocalGravbitDark.current) ColorFilter.tint(MaterialTheme.colorScheme.onBackground) else null
