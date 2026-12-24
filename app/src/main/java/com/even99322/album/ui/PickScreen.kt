package com.even99322.album.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.even99322.album.data.Shelf

/** 從已經存在 App 裡的相片挑選：放進同一空間的相簿，或從一般相簿移到隱藏相簿。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickScreen(vm: AlbumViewModel, shelf: Shelf, pick: Screen.Pick) {
    val moving = pick.from != vm.space
    val target = shelf.albums.find { it.id == pick.albumId }
    val source = if (moving) vm.mainShelf.collectAsStateWithLifecycle().value ?: return else shelf
    var albumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }

    val inside = remember(target, moving) { if (moving) emptySet() else target?.photos.orEmpty().map { it.id }.toSet() }
    val visible = (source.albums.find { it.id == albumId }?.photos ?: source.photos).filter { it.id !in inside }
    val selected = source.photos.filter { it.id in selectedIds }

    Scaffold(
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selected.isNotEmpty()) "已選 ${selected.size} 項"
                        else if (moving) "從一般相簿移入" else "加入「${target?.name.orEmpty()}」",
                    )
                },
                navigationIcon = {
                    IconButton(onClick = vm::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                actions = { ColumnsButton(vm.columns) },
            )
        },
        bottomBar = {
            if (selected.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Button(
                        onClick = {
                            if (moving) vm.takeFromMain(selected, target?.id)
                            else if (target != null) vm.addToAlbum(selected, target)
                            vm.back()
                        },
                        modifier = Modifier.navigationBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) { Text(if (moving) "移入 ${selected.size} 項" else "加入 ${selected.size} 項") }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (source.albums.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { FilterChip(albumId == null, { albumId = null }, { Text("全部") }) }
                    items(source.albums.filter { it.id != target?.id || moving }, key = { it.id }) {
                        FilterChip(albumId == it.id, { albumId = it.id }, { Text(source.label(it)) })
                    }
                }
            }
            if (visible.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("沒有可以挑選的相片") }
            } else {
                PhotoGrid(
                    vm.store, visible, vm.columns, selectedIds, padding.calculateBottomPadding(),
                    onClick = { selectedIds = if (it.id in selectedIds) selectedIds - it.id else selectedIds + it.id },
                )
            }
        }
    }
}
