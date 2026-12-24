package com.even99322.album.ui

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.even99322.album.AlbumApp
import com.even99322.album.data.Album
import com.even99322.album.data.DeviceMedia
import com.even99322.album.data.DevicePhoto
import com.even99322.album.data.Photo
import com.even99322.album.data.Space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data class AlbumView(val albumId: Long) : Screen

    /** [albumId] 為 null 時左右滑動的是全部相片。 */
    data class Viewer(val photoId: String, val albumId: Long?) : Screen

    /** 從手機相簿存入；[albumId] 是存入後要放進的相簿。 */
    data class Import(val albumId: Long?) : Screen

    /** 從 [from] 空間已存入的相片挑選。 */
    data class Pick(val from: Space, val albumId: Long?) : Screen
    data class SetCode(val target: Space) : Screen
}

/** 進行中的批次作業，顯示進度並擋住其他操作。 */
data class Progress(val label: String, val item: Int, val count: Int, val fraction: Float)

/** 不是 data class：內容相同的兩則訊息也要各顯示一次。 */
class Message(val text: String)

/** 每個空間各有一份，畫面位置、進度與訊息都不會跑到另一個空間。 */
class AlbumViewModel(app: Application, val space: Space) : AndroidViewModel(app) {

    private val albumApp = app as AlbumApp
    val store = albumApp.store
    val updater = albumApp.updater
    val lock = albumApp.lock
    val stocks = albumApp.stocks
    val columns = albumApp.columns
    private val media = albumApp.media

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))

    /** 最後一個是目前的畫面。 */
    val stack = _stack.asStateFlow()

    /** 這個空間的內容；null 代表尚未載入。 */
    val shelf = shelfOf(space)

    /** 隱藏空間要從一般相簿挑相片移進來；反過來不會有這條路，一般相簿看不到隱藏的內容。 */
    val mainShelf = shelfOf(Space.MAIN)

    private fun shelfOf(space: Space) = store.shelves.map { it?.get(space) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, store.shelves.value?.get(space))

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress = _progress.asStateFlow()

    private val _devicePhotos = MutableStateFlow<List<DevicePhoto>?>(null)
    val devicePhotos = _devicePhotos.asStateFlow()

    private val _access = MutableStateFlow(media.access())
    val access = _access.asStateFlow()

    private val _messages = MutableStateFlow<List<Message>>(emptyList())

    /** 等待顯示的訊息。顯示完才移除，途中離開 App 的話下次打開會再顯示。 */
    val messages = _messages.asStateFlow()

    private val _deleteRequest = MutableStateFlow<IntentSender?>(null)

    /** 等待顯示的系統刪除確認；畫面解鎖且在前景時才會跳出。 */
    val deleteRequest = _deleteRequest.asStateFlow()

    /** 已安全存入、等待系統確認刪除的原始檔。 */
    private var originals: List<Uri> = emptyList()

    init {
        viewModelScope.launch { store.load() }
    }

    fun open(screen: Screen) = _stack.update { it + screen }

    fun back() = _stack.update { if (it.size > 1) it.dropLast(1) else it }

    fun notify(text: String) = _messages.update { it + Message(text) }

    fun onMessageShown(message: Message) = _messages.update { it - message }

    fun needsVideoAccess() = media.needsVideoAccess()

    fun refreshDevicePhotos() {
        _access.value = media.access()
        if (_access.value == DeviceMedia.Access.NONE) return
        viewModelScope.launch { _devicePhotos.value = media.photos() }
    }

    /** @param albumPath 每個項目要放進 [albumId] 底下哪一層子相簿；空的就直接放在 [albumId]。 */
    fun import(
        items: List<DevicePhoto>,
        removeOriginals: Boolean,
        albumId: Long?,
        albumPath: (DevicePhoto) -> List<String>,
    ) = viewModelScope.launch {
        val stored = mutableListOf<Uri>()
        val error = runBatch("正在存入", items, DevicePhoto::size) { item, onBytes ->
            store.add(
                space, albumId, albumPath(item),
                item.name, item.mime, item.takenAt, item.size, item.durationMs, { media.open(item) }, onBytes,
            )
            stored += item.uri
        }
        store.reload()
        _stack.update { stack -> stack.filterNot { it is Screen.Import } }

        val failed = items.size - stored.size
        if (failed > 0) notify("$failed 項存入失敗，原始檔未更動（$error）")
        if (removeOriginals && stored.isNotEmpty()) {
            originals = stored
            requestDelete()
        } else if (stored.isNotEmpty()) {
            notify("已存入 ${stored.size} 項，原始檔仍在手機相簿")
        }
    }

    fun onDeleteResult(confirmed: Boolean) = viewModelScope.launch {
        if (!confirmed) {
            originals = emptyList()
            notify("已存入，但原始檔仍在手機相簿")
            return@launch
        }
        originals = originals.drop(DELETE_LIMIT)
        if (originals.isEmpty()) notify("已存入，手機相簿裡的原始檔已刪除") else requestDelete()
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
        notify(
            if (failed > 0) "$failed 項匯出失敗（$error）" else "已匯出 ${exported.size} 項到 ${DeviceMedia.EXPORT_DIR}",
        )
    }

    fun delete(photos: List<Photo>) = viewModelScope.launch {
        store.delete(photos)
        notify("已刪除 ${photos.size} 項")
    }

    fun addToAlbum(photos: List<Photo>, album: Album) = viewModelScope.launch {
        store.addToAlbum(photos, album.id)
        notify("已加入「${album.name}」")
    }

    /** [parent] 為 null 時建立在最上層。 */
    fun createAlbum(photos: List<Photo>, name: String, parent: Album? = null) = viewModelScope.launch {
        store.createAlbum(photos, space, parent?.id, name)
        if (photos.isNotEmpty()) notify("已加入「$name」")
    }

    fun removeFromAlbum(photos: List<Photo>, album: Album) = viewModelScope.launch {
        store.removeFromAlbum(photos, album.id)
        notify("已從「${album.name}」移出 ${photos.size} 項，仍在「相片」裡")
    }

    fun renameAlbum(album: Album, name: String) = viewModelScope.launch {
        if (!store.renameAlbum(album.id, name)) notify("同一層已經有「$name」這本相簿")
    }

    fun deleteAlbum(album: Album) = viewModelScope.launch { store.deleteAlbum(album.id) }

    /** 隱藏空間專用：從一般相簿移進來。 */
    fun takeFromMain(photos: List<Photo>, albumId: Long?) = viewModelScope.launch {
        store.move(photos, Space.HIDDEN, albumId)
        notify("已移入 ${photos.size} 項")
    }

    /** 隱藏空間專用：還給一般相簿。 */
    fun returnToMain(photos: List<Photo>) = viewModelScope.launch {
        store.move(photos, Space.MAIN, null)
        notify("已移回一般相簿 ${photos.size} 項")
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
