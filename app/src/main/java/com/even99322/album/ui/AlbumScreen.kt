package com.even99322.album.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.even99322.album.data.Album
import com.even99322.album.data.PhotoStore
import com.even99322.album.data.Shelf

private enum class AlbumDialog { ADD_CHILD, RENAME, DELETE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumScreen(vm: AlbumViewModel, shelf: Shelf, albumId: Long) {
    val album = shelf.albums.find { it.id == albumId }
    if (album == null) {
        // 相簿剛被刪除
        LaunchedEffect(Unit) { vm.back() }
        return
    }
    val children = shelf.childrenOf(album.id)
    val selection = rememberSelection()
    val selected = album.photos.filter { it.id in selection.ids }
    val selecting = selected.isNotEmpty()
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<AlbumDialog?>(null) }

    Scaffold(
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        topBar = {
            if (selecting) {
                SelectionTopBar(selection, album.photos, selected)
            } else {
                TopAppBar(
                    title = { Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = vm::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                    },
                    actions = {
                        ColumnsButton(vm.columns)
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "更多") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("新增子相簿") }, { menu = false; dialog = AlbumDialog.ADD_CHILD })
                                DropdownMenuItem({ Text("重新命名") }, { menu = false; dialog = AlbumDialog.RENAME })
                                DropdownMenuItem({ Text("刪除相簿") }, { menu = false; dialog = AlbumDialog.DELETE })
                            }
                        }
                    },
                )
            }
        },
        bottomBar = { if (selecting) SelectionBottomBar(vm, shelf, album, selection, selected) },
        floatingActionButton = { if (!selecting) AddButton(vm, album) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (album.photos.isEmpty() && children.isEmpty()) {
                Hint("這本相簿是空的", "按「加入」挑選要放進來的相片或影片。")
            } else {
                PhotoGrid(
                    vm.store, album.photos, vm.columns, selection.ids.takeIf { selecting },
                    padding.calculateBottomPadding() + if (selecting) 0.dp else FAB_SPACE,
                    onClick = { if (selecting) selection.toggle(it) else vm.open(Screen.Viewer(it.id, album.id)) },
                    onLongClick = selection::toggle,
                ) {
                    items(children, key = { "album-${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { child ->
                        ChildAlbumRow(vm.store, shelf, child) { vm.open(Screen.AlbumView(child.id)) }
                    }
                }
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        AlbumDialog.ADD_CHILD -> NameDialog("新增子相簿", "", close) { vm.createAlbum(emptyList(), it, album) }
        AlbumDialog.RENAME -> NameDialog("重新命名", album.name, close) { vm.renameAlbum(album, it) }
        AlbumDialog.DELETE -> ConfirmDialog(
            title = "刪除相簿「${album.name}」？",
            text = shelf.descendantsOf(album).size.let { nested ->
                val scope = if (nested > 0) "這本相簿和底下的 $nested 本子相簿" else "這本相簿"
                "只會刪掉$scope，裡面的 ${shelf.allPhotosIn(album).size} 項仍在「相片」裡。"
            },
            confirm = "刪除相簿",
            onDismiss = close,
        ) { vm.deleteAlbum(album) }
        null -> Unit
    }
}

@Composable
private fun ChildAlbumRow(store: PhotoStore, shelf: Shelf, album: Album, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        shelf.allPhotosIn(album).firstOrNull()?.let {
            AsyncImage(store.thumb(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
    Column(Modifier.weight(1f).padding(start = 16.dp)) {
        Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            countLabel(shelf, album),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}
