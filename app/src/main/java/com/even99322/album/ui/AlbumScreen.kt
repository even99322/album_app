package com.even99322.album.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.even99322.album.data.Shelf

private enum class AlbumDialog { RENAME, DELETE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumScreen(vm: AlbumViewModel, shelf: Shelf, albumId: Long) {
    val album = shelf.albums.find { it.id == albumId }
    if (album == null) {
        // 相簿剛被刪除
        LaunchedEffect(Unit) { vm.back() }
        return
    }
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
            if (album.photos.isEmpty()) {
                Hint("這本相簿是空的", "按「加入」挑選要放進來的相片或影片。")
            } else {
                PhotoGrid(
                    vm.store, album.photos, vm.columns, selection.ids.takeIf { selecting },
                    padding.calculateBottomPadding() + if (selecting) 0.dp else FAB_SPACE,
                    onClick = { if (selecting) selection.toggle(it) else vm.open(Screen.Viewer(it.id, album.id)) },
                    onLongClick = selection::toggle,
                )
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        AlbumDialog.RENAME -> NameDialog("重新命名", album.name, close) { vm.renameAlbum(album, it) }
        AlbumDialog.DELETE -> ConfirmDialog(
            title = "刪除相簿「${album.name}」？",
            text = "只會刪掉這本相簿，裡面的 ${album.photos.size} 項仍在「相片」裡。",
            confirm = "刪除相簿",
            onDismiss = close,
        ) { vm.deleteAlbum(album) }
        null -> Unit
    }
}
