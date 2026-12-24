package com.even99322.album.ui

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.even99322.album.AlbumApp
import com.even99322.album.data.DeviceMedia
import com.even99322.album.data.DevicePhoto
import com.even99322.album.data.Photo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Album : Screen
    data object Import : Screen
    data class Viewer(val photoId: String) : Screen
}

/** 進行中的批次作業，顯示進度並擋住其他操作。 */
data class Progress(val label: String, val item: Int, val count: Int, val fraction: Float)

class AlbumViewModel(app: Application) : AndroidViewModel(app) {

    private val albumApp = app as AlbumApp
    val store = albumApp.store
    val updater = albumApp.updater
    val lock = albumApp.lock
    private val media = albumApp.media

    private val _screen = MutableStateFlow<Screen>(Screen.Album)
    val screen = _screen.asStateFlow()

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress = _progress.asStateFlow()

    private val _devicePhotos = MutableStateFlow<List<DevicePhoto>?>(null)
    val devicePhotos = _devicePhotos.asStateFlow()

    private val _access = MutableStateFlow(media.access())
    val access = _access.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val _deleteRequest = MutableStateFlow<IntentSender?>(null)

    /** 等待顯示的系統刪除確認；畫面解鎖且在前景時才會跳出。 */
    val deleteRequest = _deleteRequest.asStateFlow()

    /** 已安全存入、等待系統確認刪除的原始檔。 */
    private var originals: List<Uri> = emptyList()

    init {
        viewModelScope.launch { store.load() }
    }

    fun open(screen: Screen) {
        _screen.value = screen
    }

    fun needsVideoAccess() = media.needsVideoAccess()

    fun refreshDevicePhotos() {
        _access.value = media.access()
        if (_access.value == DeviceMedia.Access.NONE) return
        viewModelScope.launch { _devicePhotos.value = media.photos() }
    }

    fun import(items: List<DevicePhoto>, removeOriginals: Boolean) = viewModelScope.launch {
        val stored = mutableListOf<Uri>()
        val error = runBatch("正在存入", items, DevicePhoto::size) { item, onBytes ->
            store.add(item.name, item.mime, item.takenAt, item.size, item.durationMs, { media.open(item) }, onBytes)
            stored += item.uri
        }
        store.reload()
        open(Screen.Album)

        val failed = items.size - stored.size
        if (failed > 0) _messages.send("$failed 項存入失敗，原始檔未更動（$error）")
        if (removeOriginals && stored.isNotEmpty()) {
            originals = stored
            requestDelete()
        } else if (stored.isNotEmpty()) {
            _messages.send("已存入 ${stored.size} 項，原始檔仍在手機相簿")
        }
    }

    fun onDeleteResult(confirmed: Boolean) = viewModelScope.launch {
        if (!confirmed) {
            originals = emptyList()
            _messages.send("已存入，但原始檔仍在手機相簿")
            return@launch
        }
        originals = originals.drop(DELETE_LIMIT)
        if (originals.isEmpty()) _messages.send("已存入，手機相簿裡的原始檔已刪除") else requestDelete()
    }

    fun onDeleteRequestShown() {
        _deleteRequest.value = null
    }

    private fun requestDelete() {
        _deleteRequest.value = media.deleteRequest(originals.take(DELETE_LIMIT))
    }

    fun export(photos: List<Photo>, removeFromAlbum: Boolean) = viewModelScope.launch {
        val exported = mutableListOf<Photo>()
        val error = runBatch("正在匯出", photos, Photo::size) { photo, onBytes ->
            media.export(photo, store.file(photo), onBytes)
            exported += photo
        }
        if (removeFromAlbum) store.delete(exported)
        val failed = photos.size - exported.size
        _messages.send(
            if (failed > 0) "$failed 項匯出失敗（$error）" else "已匯出 ${exported.size} 項到 ${DeviceMedia.EXPORT_DIR}",
        )
    }

    fun delete(photos: List<Photo>) = viewModelScope.launch {
        store.delete(photos)
        _messages.send("已刪除 ${photos.size} 項")
    }

    /** 逐一處理；單項失敗不影響其他項。進度依位元組計算，回傳最後一個錯誤訊息。 */
    private suspend fun <T> runBatch(
        label: String,
        items: List<T>,
        size: (T) -> Long,
        action: suspend (T, onBytes: (Long) -> Unit) -> Unit,
    ): String? {
        val total = items.sumOf(size).coerceAtLeast(1)
        var finished = 0L
        var error: String? = null
        try {
            items.forEachIndexed { index, item ->
                val report = { bytes: Long ->
                    val fraction = ((finished + bytes).toFloat() / total).coerceAtMost(1f)
                    _progress.value = Progress(label, index + 1, items.size, fraction)
                }
                report(0)
                try {
                    action(item, report)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: e.javaClass.simpleName
                }
                finished += size(item)
            }
        } finally {
            _progress.value = null
        }
        return error
    }

    private companion object {
        /** MediaStore 一次最多接受 2000 筆刪除。 */
        const val DELETE_LIMIT = 2000
    }
}
