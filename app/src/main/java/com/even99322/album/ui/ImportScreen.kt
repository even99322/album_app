package com.even99322.album.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.even99322.album.BuildConfig
import com.even99322.album.data.Album
import com.even99322.album.data.DeviceMedia
import com.even99322.album.data.DeviceMedia.Access
import com.even99322.album.data.DevicePhoto
import com.even99322.album.data.albumPath
import com.even99322.album.data.foldersIn
import com.even99322.album.data.isInside

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(vm: AlbumViewModel, album: Album?) {
    val access by vm.access.collectAsStateWithLifecycle()
    val all = vm.devicePhotos.collectAsStateWithLifecycle().value.orEmpty()
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var removeOriginals by rememberSaveable { mutableStateOf(true) }
    var byFolder by rememberSaveable { mutableStateOf(true) }
    val columns by vm.columns.count.collectAsStateWithLifecycle()

    val folders = remember(all) { all.groupingBy { it.folder }.eachCount().entries.sortedByDescending { it.value } }
    // 「資料夾」分頁：目前瀏覽到哪一層，以及勾選了哪些資料夾（不會同時勾選上下層）
    var folderTab by rememberSaveable { mutableStateOf(false) }
    var directory by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    val root = { photo: DevicePhoto -> picked.firstOrNull { isInside(photo.path, it) } }
    val visible = remember(all, folder) { if (folder == null) all else all.filter { it.folder == folder } }
    val selected = remember(all, folderTab, selectedIds, picked) {
        if (folderTab) all.filter { root(it) != null } else all.filter { it.id in selectedIds }
    }
    BackHandler(enabled = folderTab && directory.isNotEmpty()) { directory = directory.substringBeforeLast('/', "") }

    val askPermission = rememberLauncherForActivityResult(RequestMultiplePermissions()) { vm.refreshDevicePhotos() }
    LaunchedEffect(Unit) {
        if (vm.needsVideoAccess()) askPermission.launch(DeviceMedia.PERMISSIONS)
    }
    LifecycleResumeEffect(Unit) {
        vm.refreshDevicePhotos()
        onPauseOrDispose { }
    }

    Scaffold(
        // 橫向時避開側邊導覽列與鏡頭開孔
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        topBar = {
            TopAppBar(
                title = { Text(if (selected.isEmpty()) "選擇要存入${album?.let { "「${it.name}」" }.orEmpty()}的項目" else "已選 ${selected.size} 項") },
                navigationIcon = {
                    IconButton(onClick = vm::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    if (!folderTab && visible.isNotEmpty()) {
                        val visibleIds = visible.map { it.id }.toSet()
                        val allSelected = selectedIds.containsAll(visibleIds)
                        TextButton(
                            onClick = { selectedIds = if (allSelected) selectedIds - visibleIds else selectedIds + visibleIds },
                        ) { Text(if (allSelected) "取消全選" else "全選") }
                    }
                },
            )
        },
        bottomBar = {
            if (selected.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        CheckRow("存入後刪除手機裡的原始檔", removeOriginals) { removeOriginals = it }
                        if (folderTab) {
                            val albums = selected.map { albumPath(it.path, root(it)!!) }.distinct()
                                .flatMap { path -> path.indices.map { path.take(it + 1) } }.distinct().size
                            Text(
                                "會依資料夾分成 $albums 本相簿" + if (albums > picked.size) "，子資料夾會成為子相簿" else "",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                            )
                        } else if (album == null) {
                            CheckRow("依手機裡的資料夾分到同名相簿", byFolder) { byFolder = it }
                        }
                        Button(
                            onClick = {
                                vm.import(selected, removeOriginals, album?.id) {
                                    when {
                                        folderTab -> albumPath(it.path, root(it)!!)
                                        album == null && byFolder -> listOf(it.folder)
                                        else -> emptyList()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (removeOriginals) "移入 ${selected.size} 項" else "複製 ${selected.size} 項") }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (access == Access.NONE) {
                NeedAccess { askPermission.launch(DeviceMedia.PERMISSIONS) }
                return@Column
            }
            if (access == Access.PARTIAL) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("目前只能看到你允許的項目", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { askPermission.launch(DeviceMedia.PERMISSIONS) }) { Text("選擇更多") }
                }
            }
            PrimaryTabRow(if (folderTab) 1 else 0) {
                Tab(!folderTab, onClick = { folderTab = false }, text = { Text("相片") })
                Tab(folderTab, onClick = { folderTab = true }, text = { Text("資料夾") })
            }
            if (folderTab) {
                FolderBrowser(all, directory, picked, padding.calculateBottomPadding(), onOpen = { directory = it }) { path ->
                    // 勾選上層時，底下已勾選的就併進來
                    picked = if (path in picked) picked - path else picked.filterNot { isInside(it, path) }.toSet() + path
                }
                return@Column
            }
            if (folders.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item { FilterChip(folder == null, { folder = null }, { Text("全部 ${all.size}") }) }
                    items(folders, key = { it.key }) { (name, count) ->
                        FilterChip(folder == name, { folder = name }, { Text("$name $count") })
                    }
                }
            }
            LazyVerticalGrid(
                columns = photoCells(columns),
                contentPadding = PaddingValues(top = 4.dp, bottom = padding.calculateBottomPadding()),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxSize().pinchColumns(vm.columns),
            ) {
                items(visible, key = { it.id }) { photo ->
                    val isSelected = photo.id in selectedIds
                    PhotoCell(
                        model = photo,
                        description = photo.name,
                        durationMs = photo.durationMs,
                        selected = isSelected,
                        onClick = { selectedIds = if (isSelected) selectedIds - photo.id else selectedIds + photo.id },
                    )
                }
            }
        }
    }
}

/** 像檔案管理器一樣逐層瀏覽；勾選就是整個資料夾，包含底下的子資料夾。 */
@Composable
private fun FolderBrowser(
    photos: List<DevicePhoto>,
    directory: String,
    picked: Set<String>,
    bottomPadding: Dp,
    onOpen: (String) -> Unit,
    onToggle: (String) -> Unit,
) {
    val folders = remember(photos, directory) { foldersIn(photos, directory) }
    val direct = remember(photos, directory) { photos.count { it.path == directory } }
    val crumbs = directory.split('/').filter { it.isNotEmpty() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        item { TextButton(onClick = { onOpen("") }) { Text("內部儲存空間") } }
        itemsIndexed(crumbs) { i, name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = muted)
                TextButton(onClick = { onOpen(crumbs.take(i + 1).joinToString("/")) }) { Text(name) }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        items(folders, key = { it.path }) { folder ->
            val inherited = picked.any { it != folder.path && isInside(folder.path, it) }
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(folder.path) }.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    folder.photos.first(), null,
                    Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentScale = ContentScale.Crop,
                )
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text(folder.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${folder.photos.size} 項" + if (folder.subfolders > 0) " · ${folder.subfolders} 個子資料夾" else "",
                        color = muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Checkbox(
                    checked = inherited || folder.path in picked,
                    onCheckedChange = { onToggle(folder.path) },
                    // 上層已經整個勾選
                    enabled = !inherited,
                    modifier = Modifier.semantics { contentDescription = "選取整個「${folder.name}」" },
                )
            }
        }
        item {
            Text(
                when {
                    direct > 0 && directory.isEmpty() -> "另有 $direct 項不在任何資料夾裡，請到「相片」分頁選取。"
                    direct > 0 -> "這一層另有 $direct 項相片或影片。"
                    folders.isEmpty() -> "這裡沒有相片或影片。"
                    else -> "勾選資料夾會存入裡面全部的相片和影片。"
                },
                color = muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun NeedAccess(onAllow: () -> Unit) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("需要相片和影片存取權限", style = MaterialTheme.typography.titleLarge)
            Text(
                "允許之後，才能從手機相簿挑選要存進來的項目。建議選「全部允許」。",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            Button(onClick = onAllow) { Text("允許存取") }
            TextButton(
                onClick = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", BuildConfig.APPLICATION_ID, null),
                        ),
                    )
                },
            ) { Text("沒有跳出視窗？前往系統設定") }
        }
    }
}
