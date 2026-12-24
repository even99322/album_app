package com.even99322.album.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.even99322.album.BuildConfig
import com.even99322.album.R
import com.even99322.album.data.Photo
import com.even99322.album.data.PhotoStore
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

private enum class AlbumDialog { DELETE, EXPORT, ABOUT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumScreen(vm: AlbumViewModel, onAllowInstall: () -> Unit) {
    val photos = vm.store.photos.collectAsStateWithLifecycle().value ?: return
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var dialog by remember { mutableStateOf<AlbumDialog?>(null) }
    val selected = photos.filter { it.id in selectedIds }
    val selecting = selected.isNotEmpty()

    fun toggle(photo: Photo) {
        selectedIds = if (photo.id in selectedIds) selectedIds - photo.id else selectedIds + photo.id
    }

    BackHandler(enabled = selecting) { selectedIds = emptySet() }

    Scaffold(
        // 橫向時避開側邊導覽列與鏡頭開孔
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("已選 ${selected.size} 項") },
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }) { Icon(Icons.Default.Close, "取消選取") }
                    },
                    actions = {
                        IconButton(onClick = { dialog = AlbumDialog.EXPORT }) {
                            Icon(painterResource(R.drawable.ic_export), "匯出")
                        }
                        IconButton(onClick = { dialog = AlbumDialog.DELETE }) { Icon(Icons.Default.Delete, "刪除") }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text("私密相簿") },
                    actions = {
                        IconButton(onClick = { dialog = AlbumDialog.ABOUT }) { Icon(Icons.Outlined.Info, "關於與更新") }
                    },
                )
            }
        },
        floatingActionButton = {
            if (!selecting) {
                ExtendedFloatingActionButton(
                    text = { Text("加入") },
                    icon = { Icon(Icons.Default.Add, "加入相片或影片") },
                    onClick = { vm.open(Screen.Import) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            UpdateBanner(vm.updater, onAllowInstall)
            if (photos.isEmpty()) {
                EmptyAlbum()
            } else {
                PhotoGrid(vm.store, photos, selectedIds, selecting, padding.calculateBottomPadding(), ::toggle) {
                    vm.open(Screen.Viewer(it.id))
                }
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        AlbumDialog.DELETE -> DeleteDialog(selected.size, close) {
            vm.delete(selected)
            selectedIds = emptySet()
        }
        AlbumDialog.EXPORT -> ExportDialog(selected.size, close) { remove ->
            vm.export(selected, remove)
            selectedIds = emptySet()
        }
        AlbumDialog.ABOUT -> AboutDialog(photos, vm.lock.available, close, onCheck = { close(); vm.updater.check() })
        null -> Unit
    }
}

@Composable
private fun PhotoGrid(
    store: PhotoStore,
    photos: List<Photo>,
    selectedIds: Set<String>,
    selecting: Boolean,
    bottomPadding: Dp,
    onToggle: (Photo) -> Unit,
    onOpen: (Photo) -> Unit,
) {
    val months = remember(photos) {
        val zone = ZoneId.systemDefault()
        photos.groupBy { YearMonth.from(Instant.ofEpochMilli(it.takenAt).atZone(zone)) }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(110.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 96.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        months.forEach { (month, group) ->
            item(key = month.toString(), span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "${month.year} 年 ${month.monthValue} 月",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
                )
            }
            items(group, key = { it.id }) { photo ->
                PhotoCell(
                    model = store.thumb(photo),
                    description = photo.name,
                    durationMs = photo.durationMs,
                    selected = if (selecting) photo.id in selectedIds else null,
                    onClick = { if (selecting) onToggle(photo) else onOpen(photo) },
                    onLongClick = { onToggle(photo) },
                )
            }
        }
    }
}

@Composable
private fun EmptyAlbum() = Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("還沒有相片或影片", style = MaterialTheme.typography.titleLarge)
        Text(
            "按「加入」把手機裡的相片或影片移進來。存入後只有在這個 App 裡才看得到。",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 80.dp),
        )
    }
}

@Composable
private fun AboutDialog(photos: List<Photo>, lockAvailable: Boolean, onDismiss: () -> Unit, onCheck: () -> Unit) {
    val size = Formatter.formatFileSize(LocalContext.current, photos.sumOf { it.size })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("私密相簿 ${BuildConfig.VERSION_NAME}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("共 ${photos.size} 項，使用 $size")
                if (!lockAvailable) Text("手機沒有設定螢幕鎖，所以相簿也不會上鎖。")
                Text(
                    "相片和影片只存在這個 App 裡。解除安裝或清除資料會一併刪除，換手機或移除 App 前請先匯出。",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = { TextButton(onClick = onCheck) { Text("檢查更新") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("關閉") } },
    )
}
