package com.even99322.album.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.even99322.album.data.Album
import com.even99322.album.data.Shelf

@Composable
fun DeleteDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("永久刪除 $count 項？") },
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
        title = { Text("匯出 $count 項到手機相簿？") },
        text = {
            Column {
                Text("匯出後，其他 App 就能看到這些檔案。")
                CheckRow("匯出後從這裡移除", remove, Modifier.padding(top = 8.dp)) { remove = it }
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm(remove) }) { Text("匯出") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
)

/** 選一本現有的相簿，或直接取名建立新的。 */
@Composable
fun AddToAlbumDialog(
    shelf: Shelf,
    albums: List<Album>,
    onDismiss: () -> Unit,
    onCreate: (name: String) -> Unit,
    onPick: (Album) -> Unit,
) {
    val sorted = remember(shelf, albums) { albums.map { it to shelf.label(it) }.sortedBy { it.second } }
    var naming by remember { mutableStateOf(albums.isEmpty()) }
    if (naming) {
        NameDialog("新增相簿", "", onDismiss, onCreate)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("加入相簿") },
        text = {
            LazyColumn {
                item { ChoiceRow("＋ 新增相簿") { naming = true } }
                items(sorted, key = { it.first.id }) { (album, label) ->
                    ChoiceRow("$label（${album.photos.size}）") { onDismiss(); onPick(album) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val confirm = { onDismiss(); onConfirm(name.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("相簿名稱") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { if (name.isNotBlank()) confirm() },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = confirm, enabled = name.isNotBlank()) { Text("確定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun ChoiceRow(label: String, onClick: () -> Unit) = Text(
    label,
    style = MaterialTheme.typography.bodyLarge,
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
)

@Composable
fun CheckRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) = Row(
    modifier.fillMaxWidth().clickable { onChange(!checked) },
    verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(checked, onCheckedChange = onChange)
    Text(label)
}
