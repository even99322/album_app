package com.even99322.album.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun DeleteDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("永久刪除 $count 張相片？") },
    text = { Text("刪除後無法復原。如果想留在手機相簿，請改用「匯出」。") },
    confirmButton = {
        TextButton(onClick = { onDismiss(); onConfirm() }) {
            Text("刪除", color = MaterialTheme.colorScheme.error)
        }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
)

@Composable
fun ExportDialog(count: Int, onDismiss: () -> Unit, onConfirm: (remove: Boolean) -> Unit) {
    var remove by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("匯出 $count 張到手機相簿？") },
        text = {
            Column {
                Text("匯出後，其他 App 就能看到這些相片。")
                CheckRow("匯出後從私密相簿移除", remove, Modifier.padding(top = 8.dp)) { remove = it }
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm(remove) }) { Text("匯出") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun CheckRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) = Row(
    modifier.fillMaxWidth().clickable { onChange(!checked) },
    verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(checked, onCheckedChange = onChange)
    Text(label)
}
