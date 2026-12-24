package com.even99322.album.ui

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.even99322.album.BuildConfig
import com.even99322.album.data.Album
import com.even99322.album.data.PhotoStore
import com.even99322.album.data.Shelf
import com.even99322.album.data.Space

/** 避免最後一列被「加入」按鈕蓋住。 */
val FAB_SPACE = 96.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AlbumViewModel, shelf: Shelf, onAllowInstall: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val savedState = rememberSaveableStateHolder()
    val selection = rememberSelection()
    val selected = shelf.photos.filter { it.id in selection.ids }
    val selecting = selected.isNotEmpty()
    var settings by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }

    Scaffold(
        // 橫向時避開側邊導覽列與鏡頭開孔
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        topBar = {
            if (selecting) {
                SelectionTopBar(selection, shelf.photos, selected)
            } else {
                TopAppBar(
                    title = { Text(if (vm.space == Space.HIDDEN) "隱藏相簿" else "相簿") },
                    actions = {
                        if (tab == 0) ColumnsButton(vm.columns)
                        IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Info, "設定與更新") }
                    },
                )
            }
        },
        bottomBar = { if (selecting) SelectionBottomBar(vm, shelf, null, selection, selected) },
        floatingActionButton = {
            if (tab == 1) {
                ExtendedFloatingActionButton(
                    text = { Text("新增相簿") },
                    icon = { Icon(Icons.Default.Add, "新增相簿") },
                    onClick = { naming = true },
                )
            } else if (!selecting) {
                AddButton(vm, null)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            PrimaryTabRow(tab) {
                Tab(tab == 0, onClick = { tab = 0 }, text = { Text("相片 ${shelf.photos.size}") })
                Tab(tab == 1, onClick = { tab = 1; selection.clear() }, text = { Text("相簿 ${shelf.childrenOf(null).size}") })
            }
            UpdateBanner(vm.updater, onAllowInstall)
            val bottom = padding.calculateBottomPadding() + if (selecting) 0.dp else FAB_SPACE
            savedState.SaveableStateProvider(tab) {
                when {
                    tab == 1 && shelf.albums.isEmpty() ->
                        Hint("還沒有相簿", "按「新增相簿」建立，或在「相片」長按選取幾張，再按「加入相簿」。")
                    tab == 1 -> AlbumGrid(vm.store, shelf, PaddingValues(12.dp, 12.dp, 12.dp, bottom)) {
                        vm.open(Screen.AlbumView(it.id))
                    }
                    shelf.photos.isEmpty() ->
                        Hint("還沒有相片或影片", "按「加入」把相片或影片移進來。存入後只有在這裡才看得到。")
                    else -> PhotoGrid(
                        vm.store, shelf.photos, vm.columns, selection.ids.takeIf { selecting }, bottom,
                        onClick = { if (selecting) selection.toggle(it) else vm.open(Screen.Viewer(it.id, null)) },
                        onLongClick = selection::toggle,
                    )
                }
            }
        }
    }

    if (naming) NameDialog("新增相簿", "", { naming = false }) { vm.createAlbum(emptyList(), it) }
    if (settings) SettingsDialog(vm, shelf) { settings = false }
}

/** 只有一種來源時直接打開，否則先問要從哪裡加入。 */
@Composable
fun AddButton(vm: AlbumViewModel, album: Album?) {
    var choosing by remember { mutableStateOf(false) }
    val sources = buildList {
        if (album != null) add("從已存入的相片挑選" to Screen.Pick(vm.space, album.id))
        if (vm.space == Space.HIDDEN) add("從一般相簿移入" to Screen.Pick(Space.MAIN, album?.id))
        add("從手機存入相片或整個資料夾" to Screen.Import(album?.id))
    }
    ExtendedFloatingActionButton(
        text = { Text("加入") },
        icon = { Icon(Icons.Default.Add, "加入相片或影片") },
        onClick = { if (sources.size == 1) vm.open(sources.single().second) else choosing = true },
    )
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("加入相片或影片") },
            text = {
                Column {
                    sources.forEach { (label, screen) -> ChoiceRow(label) { choosing = false; vm.open(screen) } }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun AlbumGrid(store: PhotoStore, shelf: Shelf, padding: PaddingValues, onOpen: (Album) -> Unit) =
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(shelf.childrenOf(null), key = { it.id }) { album ->
            Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { onOpen(album) }) {
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    shelf.allPhotosIn(album).firstOrNull()?.let {
                        AsyncImage(store.thumb(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
                Text(
                    album.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp),
                )
                Text(
                    countLabel(shelf, album),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
                )
            }
        }
    }

/** 含所有子相簿的張數，例如「120 · 3 本子相簿」。 */
fun countLabel(shelf: Shelf, album: Album): String {
    val children = shelf.childrenOf(album.id).size
    return "${shelf.allPhotosIn(album).size}" + if (children > 0) " · $children 本子相簿" else ""
}

@Composable
fun Hint(title: String, text: String) = Box(
    Modifier.fillMaxSize().padding(40.dp),
    contentAlignment = Alignment.Center,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            text,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 80.dp),
        )
    }
}

@Composable
private fun SettingsDialog(vm: AlbumViewModel, shelf: Shelf, onDismiss: () -> Unit) {
    val lock = vm.lock
    val size = Formatter.formatFileSize(LocalContext.current, shelf.photos.sumOf { it.size })
    var askFingerprint by remember { mutableStateOf(lock.askFingerprint) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("設定") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("版本 ${BuildConfig.VERSION_NAME}，共 ${shelf.photos.size} 項，使用 $size")
                if (lock.canVerify) {
                    CheckRow("順序點對後再驗證指紋", askFingerprint, Modifier.padding(top = 8.dp)) {
                        askFingerprint = it
                        lock.askFingerprint = it
                    }
                } else {
                    Text("手機沒有設定螢幕鎖，所以只靠點選順序保護，忘記也無法重設。", Modifier.padding(top = 8.dp))
                }
                ChoiceRow("變更開啟順序") { onDismiss(); vm.open(Screen.SetCode(vm.space)) }
                // 建立之後就不再顯示，一般相簿裡看不出有沒有隱藏相簿
                if (vm.space == Space.MAIN && !lock.hasCode(Space.HIDDEN)) {
                    ChoiceRow("建立隱藏相簿") { onDismiss(); vm.open(Screen.SetCode(Space.HIDDEN)) }
                }
                ChoiceRow("檢查更新") { onDismiss(); vm.updater.check() }
                Text(
                    "相片和影片只存在這個 App 裡。解除安裝或清除資料會一併刪除，換手機或移除 App 前請先匯出。",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("關閉") } },
    )
}
