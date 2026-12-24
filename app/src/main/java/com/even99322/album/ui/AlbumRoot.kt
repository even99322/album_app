package com.even99322.album.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.even99322.album.BuildConfig
import com.even99322.album.update.Updater

@Composable
fun AlbumRoot(vm: AlbumViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

    MaterialTheme(colorScheme = colors) {
        val locked by vm.lock.locked.collectAsStateWithLifecycle()
        val deleteRequest by vm.deleteRequest.collectAsStateWithLifecycle()
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val savedState = rememberSaveableStateHolder()

        // 這兩個系統畫面的結果可能在上鎖期間才回來，所以註冊在鎖定範圍之外
        val confirmDelete = rememberLauncherForActivityResult(StartIntentSenderForResult()) {
            vm.onDeleteResult(confirmed = it.resultCode == Activity.RESULT_OK)
        }
        val allowInstall = rememberLauncherForActivityResult(StartActivityForResult()) {
            (vm.updater.state.value as? Updater.State.Ready)?.let { if (vm.updater.canInstall()) vm.updater.install(it) }
        }
        LaunchedEffect(deleteRequest, locked, lifecycle) {
            val request = deleteRequest
            if (request != null && !locked && lifecycle == Lifecycle.State.RESUMED) {
                vm.onDeleteRequestShown()
                confirmDelete.launch(IntentSenderRequest.Builder(request).build())
            }
        }

        Box(Modifier.fillMaxSize().background(colors.background)) {
            // 上鎖時完全不繪製內容；捲動位置與檢視中的相片會保留到解鎖後
            if (locked) {
                LockScreen(vm.lock)
            } else {
                savedState.SaveableStateProvider("album") {
                    AlbumContent(vm) {
                        allowInstall.launch(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.fromParts("package", BuildConfig.APPLICATION_ID, null),
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumContent(vm: AlbumViewModel, onAllowInstall: () -> Unit) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    Box(Modifier.fillMaxSize()) {
        // 檢視相片時相簿留在底下，返回後捲動位置不變
        if (screen !is Screen.Import) AlbumScreen(vm, onAllowInstall)
        when (val current = screen) {
            Screen.Album -> Unit
            Screen.Import -> ImportScreen(vm)
            is Screen.Viewer -> ViewerScreen(vm, current.photoId)
        }
        progress?.let { ProgressOverlay(it) }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp),
        )
    }
}

@Composable
private fun ProgressOverlay(progress: Progress) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    BackHandler { }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Card(Modifier.padding(40.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp)) {
                Text("${progress.label} ${progress.item} / ${progress.count}")
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
            }
        }
    }
}
