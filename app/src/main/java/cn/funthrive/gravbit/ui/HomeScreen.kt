package cn.funthrive.gravbit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.R

/** M2 主界面占位：登录态+账户入口；M3 换成聊天抽屉布局 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    Scaffold(
        topBar = {
            // 品牌横版 lockup：drawable 与 drawable-night 深浅自动切换
            TopAppBar(
                title = {
                    Image(
                        painter = painterResource(R.drawable.brand_lockup),
                        contentDescription = null,
                        colorFilter = brandDarkTint(),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(22.dp),
                    )
                },
                actions = {
                    IconButton(onClick = { Session.navigate(Screen.Account) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "账户与设置")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        Session.me?.email ?: "已登录",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "聊天界面随 M3 接入；余额、兑换与隐私在右上角「账户与设置」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}
