package com.even99322.album.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun AlbumRoot(vm: AlbumViewModel = viewModel()) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

    MaterialTheme(colorScheme = colors) {
        val screen by vm.screen.collectAsStateWithLifecycle()
        val progress by vm.progress.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }

        val confirmDelete = rememberLauncherForActivityResult(StartIntentSenderForResult()) {
            vm.onDeleteResult(confirmed = it.resultCode == Activity.RESULT_OK)
        }
        LaunchedEffect(Unit) {
            vm.deleteRequests.collect { confirmDelete.launch(IntentSenderRequest.Builder(it).build()) }
        }
        LaunchedEffect(Unit) {
            vm.messages.collect { snackbar.showSnackbar(it) }
        }

        Box(Modifier.fillMaxSize().background(colors.background)) {
            // 檢視相片時相簿留在底下，返回後捲動位置不變
            if (screen !is Screen.Import) AlbumScreen(vm)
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
                Text("${progress.label} ${progress.done + 1} / ${progress.total}")
                LinearProgressIndicator(
                    progress = { progress.done.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
            }
        }
    }
}
