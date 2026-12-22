package cn.funthrive.gravbit.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
internal fun ByokExitDialog(onDismiss: () -> Unit) {
    val english = interfaceIsEnglish()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (english) "Remove API key?" else "移除 API Key？") },
        text = { Text(if (english) "Only the saved key will be removed. Your conversations, drafts and attachments stay on this device." else "只移除已保存的 Key。对话、草稿和附件会保留在此设备。") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                onDismiss()
                Session.exitByokMode()
            }) { Text(if (english) "Remove key" else "移除 Key") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(if (english) "Cancel" else "取消")
            }
        },
    )
}
