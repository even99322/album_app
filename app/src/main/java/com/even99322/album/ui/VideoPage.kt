package com.even99322.album.ui

import android.net.Uri
import android.util.Pair
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import java.io.File

/** @param active 只有目前停留的那一頁才建立播放器，其他頁只顯示縮圖。 */
@Composable
fun VideoPage(file: File, thumb: File, active: Boolean, onControlsVisible: (Boolean) -> Unit) {
    if (active) {
        Player(file, onControlsVisible)
    } else {
        AsyncImage(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Player(file: File, onControlsVisible: (Boolean) -> Unit) {
    val context = LocalContext.current
    var position by rememberSaveable(file.name) { mutableLongStateOf(0L) }
    val player = remember(file) {
        val audio = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), position)
                prepare()
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    // 離開 App 就暫停，並記住位置，解鎖回來後可以接著看
    LifecycleResumeEffect(player) {
        onPauseOrDispose {
            player.pause()
            position = player.currentPosition
        }
    }

    AndroidView(
        factory = {
            PlayerView(it).apply {
                this.player = player
                controllerShowTimeoutMs = 3000
                setShowPreviousButton(false)
                setShowNextButton(false)
                setEnableComposeSurfaceSyncWorkaround(true)
                setErrorMessageProvider { Pair(0, "無法播放這段影片，可以匯出後用其他 App 開啟") }
                setControllerVisibilityListener(
                    PlayerView.ControllerVisibilityListener { visibility -> onControlsVisible(visibility == View.VISIBLE) },
                )
                player.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        keepScreenOn = isPlaying
                    }
                })
            }
        },
        onRelease = {
            // 拆下播放器會觸發「控制列已隱藏」，不能讓它把下一張相片的工具列也收掉
            it.setControllerVisibilityListener(null as PlayerView.ControllerVisibilityListener?)
            it.player = null
        },
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility),
    )
}
