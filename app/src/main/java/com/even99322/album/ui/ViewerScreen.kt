package com.even99322.album.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.even99322.album.R
import com.even99322.album.data.Photo
import com.even99322.album.data.Shelf
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState

private val dateFormat = DateTimeFormatter.ofPattern("yyyy/M/d HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(vm: AlbumViewModel, photos: List<Photo>, shelf: Shelf, startId: String) {
    val close = { vm.back() }
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { close() }
        return
    }

    val pager = rememberPagerState(photos.indexOfFirst { it.id == startId }.coerceAtLeast(0)) { photos.size }
    val current = photos[pager.currentPage.coerceIn(photos.indices)]
    var showBars by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }

    SystemBars(visible = showBars)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, key = { photos[it].id }, pageSpacing = 16.dp) { page ->
            val photo = photos[page]
            if (photo.isVideo) {
                VideoPage(vm.store.file(photo), vm.store.thumb(photo), active = pager.settledPage == page) { showBars = it }
                return@HorizontalPager
            }
            val imageState = rememberZoomableImageState()
            ZoomableAsyncImage(
                model = vm.store.file(photo),
                contentDescription = photo.name,
                state = imageState,
                onClick = { showBars = !showBars },
                modifier = Modifier.fillMaxSize(),
            )
            // 滑到別張之後還原縮放
            if (pager.settledPage != page) {
                LaunchedEffect(Unit) { imageState.zoomableState.resetZoom() }
            }
        }
        AnimatedVisibility(showBars, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            TopAppBar(
                title = {
                    Text(dateFormat.format(Instant.ofEpochMilli(current.takenAt).atZone(ZoneId.systemDefault())))
                },
                navigationIcon = {
                    IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
                },
                actions = {
                    IconButton(onClick = { adding = true }) { Icon(Icons.Default.Add, "加入相簿") }
                    IconButton(onClick = { exporting = true }) { Icon(painterResource(R.drawable.ic_export), "匯出") }
                    IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "刪除") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.5f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        }
    }

    if (deleting) DeleteDialog(1, { deleting = false }) { vm.delete(listOf(current)) }
    if (adding) AddToAlbumDialog(
        shelf, shelf.albums, { adding = false },
        onCreate = { vm.createAlbum(listOf(current), it) },
        onPick = { vm.addToAlbum(listOf(current), it) },
    )
    if (exporting) ExportDialog(1, { exporting = false }) { vm.export(listOf(current), it) }
}

/** 黑底時狀態列用淺色圖示；點一下相片可進入全螢幕。 */
@Composable
private fun SystemBars(visible: Boolean) {
    val view = LocalView.current
    val controller = remember(view) { WindowCompat.getInsetsController((view.context as Activity).window, view) }
    DisposableEffect(controller) {
        val lightStatus = controller.isAppearanceLightStatusBars
        val lightNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(visible) {
        val bars = WindowInsetsCompat.Type.systemBars()
        if (visible) controller.show(bars) else controller.hide(bars)
    }
}
