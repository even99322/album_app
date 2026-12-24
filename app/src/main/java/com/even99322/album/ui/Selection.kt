package com.even99322.album.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.even99322.album.R
import com.even99322.album.data.Album
import com.even99322.album.data.Photo
import com.even99322.album.data.Shelf
import com.even99322.album.data.Space

/** 長按進入的多選狀態。 */
class Selection {
    var ids by mutableStateOf(emptySet<String>())
        private set

    fun toggle(photo: Photo) {
        ids = if (photo.id in ids) ids - photo.id else ids + photo.id
    }

    fun set(photos: List<Photo>) {
        ids = photos.map { it.id }.toSet()
    }

    fun clear() {
        ids = emptySet()
    }
}

@Composable
fun rememberSelection(): Selection {
    val selection = remember { Selection() }
    BackHandler(enabled = selection.ids.isNotEmpty()) { selection.clear() }
    return selection
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopBar(selection: Selection, photos: List<Photo>, selected: List<Photo>) = TopAppBar(
    title = { Text("已選 ${selected.size} 項") },
    navigationIcon = { IconButton(onClick = selection::clear) { Icon(Icons.Default.Close, "取消選取") } },
    actions = {
        if (selected.size < photos.size) TextButton(onClick = { selection.set(photos) }) { Text("全選") }
    },
)

private enum class SelectionDialog { ADD, EXPORT, DELETE, RETURN }

/** @param album 目前所在的相簿；在「相片」分頁時為 null。 */
@Composable
fun SelectionBottomBar(vm: AlbumViewModel, shelf: Shelf, album: Album?, selection: Selection, selected: List<Photo>) {
    var dialog by remember { mutableStateOf<SelectionDialog?>(null) }
    val close = { dialog = null }

    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
            val slot = Modifier.weight(1f)
            Action("加入相簿", rememberVectorPainter(Icons.Default.Add), slot) { dialog = SelectionDialog.ADD }
            if (album != null) {
                Action("移出相簿", rememberVectorPainter(Icons.Default.Clear), slot) {
                    vm.removeFromAlbum(selected, album)
                    selection.clear()
                }
            }
            if (vm.space == Space.HIDDEN) {
                Action("取消隱藏", rememberVectorPainter(Icons.AutoMirrored.Filled.ArrowBack), slot) {
                    dialog = SelectionDialog.RETURN
                }
            }
            Action("匯出", painterResource(R.drawable.ic_export), slot) { dialog = SelectionDialog.EXPORT }
            Action("刪除", rememberVectorPainter(Icons.Default.Delete), slot) { dialog = SelectionDialog.DELETE }
        }
    }

    when (dialog) {
        SelectionDialog.ADD -> AddToAlbumDialog(
            shelf, shelf.albums.filter { it.id != album?.id }, close,
            onCreate = {
                vm.createAlbum(selected, it)
                selection.clear()
            },
            onPick = {
                vm.addToAlbum(selected, it)
                selection.clear()
            },
        )
        SelectionDialog.EXPORT -> ExportDialog(selected.size, close) { remove ->
            vm.export(selected, remove)
            selection.clear()
        }
        SelectionDialog.DELETE -> DeleteDialog(selected.size, close) {
            vm.delete(selected)
            selection.clear()
        }
        SelectionDialog.RETURN -> ConfirmDialog(
            title = "把 ${selected.size} 項移回一般相簿？",
            text = "移回後，用一般相簿的順序就看得到。",
            confirm = "移回",
            onDismiss = close,
        ) {
            vm.returnToMain(selected)
            selection.clear()
        }
        null -> Unit
    }
}

@Composable
private fun Action(label: String, icon: Painter, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clickable(onClick = onClick).padding(vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(icon, null)
    Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
}
