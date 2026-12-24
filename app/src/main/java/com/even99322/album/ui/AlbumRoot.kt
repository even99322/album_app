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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.even99322.album.AlbumApp
import com.even99322.album.AppLock.State
import com.even99322.album.BuildConfig
import com.even99322.album.data.Space
import com.even99322.album.update.Updater

@Composable
fun AlbumRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as AlbumApp
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

    MaterialTheme(colorScheme = colors) {
        val state by app.lock.state.collectAsStateWithLifecycle()
        val savedState = rememberSaveableStateHolder()
        val rooms = Space.entries.associateWith { spaceViewModel(it) }

        // 這些系統畫面的結果可能在關上之後才回來，所以註冊在外層
        rooms.values.forEach { ConfirmDelete(it, isOpen = state == State.Open(it.space)) }
        val allowInstall = rememberLauncherForActivityResult(StartActivityForResult()) {
            (app.updater.state.value as? Updater.State.Ready)?.let {
                if (app.updater.canInstall()) app.updater.install(it)
            }
        }

        Box(Modifier.fillMaxSize().background(colors.background)) {
            // 沒打開時完全不繪製相簿內容；捲動位置與檢視中的相片會保留到下次打開
            when (val current = state) {
                State.Closed -> if (app.lock.hasCode(Space.MAIN)) StockScreen(app.stocks, app.lock) else WelcomeScreen(app.lock)
                State.Verified -> CodeSetupScreen(
                    app.stocks, app.lock, Space.MAIN,
                    onDone = { app.lock.open(Space.MAIN) },
                    onCancel = if (app.lock.hasCode(Space.MAIN)) app.lock::close else null,
                )
                is State.Open -> savedState.SaveableStateProvider(current.space.name) {
                    AlbumContent(rooms.getValue(current.space)) {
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
private fun spaceViewModel(space: Space): AlbumViewModel = viewModel(
    key = space.name,
    factory = viewModelFactory { initializer { AlbumViewModel(this[APPLICATION_KEY]!!, space) } },
)

/** 存入後由系統詢問是否刪除原始檔；只在那個空間打開且位於前景時才跳出。 */
@Composable
private fun ConfirmDelete(vm: AlbumViewModel, isOpen: Boolean) {
    val request by vm.deleteRequest.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val launcher = rememberLauncherForActivityResult(StartIntentSenderForResult()) {
        vm.onDeleteResult(confirmed = it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(request, isOpen, lifecycle) {
        val pending = request
        if (pending != null && isOpen && lifecycle == Lifecycle.State.RESUMED) {
            vm.onDeleteRequestShown()
            launcher.launch(IntentSenderRequest.Builder(pending).build())
        }
    }
}

@Composable
private fun AlbumContent(vm: AlbumViewModel, onAllowInstall: () -> Unit) {
    val stack by vm.stack.collectAsStateWithLifecycle()
    val shelf = vm.shelf.collectAsStateWithLifecycle().value ?: return
    val progress by vm.progress.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val savedState = rememberSaveableStateHolder()
    val message = vm.messages.collectAsStateWithLifecycle().value.firstOrNull()
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message.text)
            vm.onMessageShown(message)
        }
    }
    // 已經離開的畫面不保留捲動位置與篩選條件
    var shown by remember { mutableStateOf(stack) }
    LaunchedEffect(stack) {
        (shown - stack.toSet()).forEach { savedState.removeState(it.toString()) }
        shown = stack
    }
    BackHandler { if (stack.size > 1) vm.back() else vm.lock.close() }

    Box(Modifier.fillMaxSize()) {
        // 檢視相片時清單留在底下，返回後捲動位置不變
        val base = stack.last { it !is Screen.Viewer }
        savedState.SaveableStateProvider(base.toString()) {
            when (base) {
                Screen.Home -> HomeScreen(vm, shelf, onAllowInstall)
                is Screen.AlbumView -> AlbumScreen(vm, shelf, base.albumId)
                is Screen.Import -> ImportScreen(vm, shelf.albums.find { it.id == base.albumId })
                is Screen.Pick -> PickScreen(vm, shelf, base)
                is Screen.SetCode -> CodeSetupScreen(
                    vm.stocks, vm.lock, base.target,
                    onDone = {
                        vm.back()
                        vm.notify(
                            if (base.target == vm.space) "已換成新的順序"
                            else "隱藏相簿已建立。回到股市畫面，依序點剛才的股票就會打開",
                        )
                    },
                    onCancel = vm::back,
                )
                is Screen.Viewer -> Unit
            }
        }
        (stack.last() as? Screen.Viewer)?.let { viewer ->
            val album = shelf.albums.find { it.id == viewer.albumId }
            ViewerScreen(vm, album?.photos ?: shelf.photos, shelf.albums, viewer.photoId)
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
