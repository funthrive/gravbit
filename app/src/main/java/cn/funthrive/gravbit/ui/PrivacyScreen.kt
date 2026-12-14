package cn.funthrive.gravbit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.net.PrivacyPolicyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 隐私政策页：随包同步网页 legal/privacy.html 的 v2.1 全文。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen() {
        val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val r = runCatching {
            withContext(Dispatchers.IO) { PrivacyPolicyStore.load(context) }
        }
        r.onSuccess { notice = it.trim() }
            .onFailure { error = "隐私政策加载失败，请稍后重试" }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("隐私政策") },
                navigationIcon = {
                    IconButton(onClick = { Session.navigateBack(Screen.Account) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp),
        ) {
            when {
                notice != null -> MarkdownText(
                    notice ?: "",
                    MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp, bottom = 28.dp),
                )
                error != null -> Text(
                    error ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
                else -> BusyMark(
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .size(26.dp),
                )
            }
        }
    }
}
