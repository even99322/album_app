package com.even99322.album.data

import android.Manifest.permission.ACCESS_MEDIA_LOCATION
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/** 手機共用相簿（MediaStore）裡的一張相片或一段影片。 */
data class DevicePhoto(
    val id: Long,
    val name: String,
    val mime: String,
    val size: Long,
    val takenAt: Long,
    val folder: String,
    /** 所在資料夾的完整路徑，例如 Pictures/旅行/日本；直接放在最上層時是空字串。 */
    val path: String,
    val durationMs: Long,
) {
    val isVideo: Boolean get() = mime.startsWith("video/")
    val uri: Uri get() = ContentUris.withAppendedId(collection(mime), id)
}

private fun collection(mime: String): Uri =
    if (mime.startsWith("video/")) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

class DeviceMedia(private val context: Context) {

    enum class Access { NONE, PARTIAL, FULL }

    private val resolver = context.contentResolver

    fun access() = when {
        granted(READ_MEDIA_IMAGES) -> Access.FULL
        granted(READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
        else -> Access.NONE
    }

    /** 從只支援相片的 1.0.0 升級上來時，還缺影片權限。 */
    fun needsVideoAccess() = granted(READ_MEDIA_IMAGES) && !granted(READ_MEDIA_VIDEO)

    suspend fun photos(): List<DevicePhoto> = withContext(Dispatchers.IO) {
        (query("image/jpeg") + query("video/mp4")).sortedByDescending { it.takenAt }
    }

    private fun query(defaultMime: String): List<DevicePhoto> {
        val columns = arrayOf(
            MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.MIME_TYPE, MediaColumns.SIZE,
            MediaColumns.DATE_TAKEN, MediaColumns.DATE_MODIFIED, MediaColumns.BUCKET_DISPLAY_NAME,
            MediaColumns.DURATION, MediaColumns.RELATIVE_PATH,
        )
        return resolver.query(collection(defaultMime), columns, null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        DevicePhoto(
                            id = c.getLong(0),
                            name = c.getString(1) ?: "media",
                            mime = c.getString(2) ?: defaultMime,
                            size = c.getLong(3),
                            takenAt = c.getLong(4).takeIf { it > 0 } ?: (c.getLong(5) * 1000),
                            folder = c.getString(6) ?: "其他",
                            path = c.getString(8).orEmpty().trim('/'),
                            durationMs = c.getLong(7),
                        ),
                    )
                }
            }
        }.orEmpty()
    }

    /** 沒有要求「原始檔」時，系統會把 EXIF 裡的 GPS 抹掉；刪除原檔後就救不回來了。 */
    fun open(photo: DevicePhoto): InputStream {
        val uri = if (granted(ACCESS_MEDIA_LOCATION)) MediaStore.setRequireOriginal(photo.uri) else photo.uri
        return resolver.openInputStream(uri) ?: throw IOException("無法讀取 ${photo.name}")
    }

    /** 系統會跳出確認視窗，使用者同意後才真的刪除。 */
    fun deleteRequest(uris: List<Uri>): IntentSender = MediaStore.createDeleteRequest(resolver, uris).intentSender

    /** 複製回手機的共用相簿。 */
    suspend fun export(photo: Photo, file: File, onBytes: (Long) -> Unit) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, photo.name)
            put(MediaColumns.MIME_TYPE, photo.mime)
            put(MediaColumns.RELATIVE_PATH, EXPORT_DIR)
            put(MediaColumns.DATE_TAKEN, photo.takenAt)
            put(MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection(photo.mime), values) ?: throw IOException("無法建立檔案")
        try {
            val copied = file.inputStream().use { input ->
                (resolver.openOutputStream(uri) ?: throw IOException("無法寫入檔案")).use { input.copyTo(it, onBytes) }
            }
            if (copied != photo.size) throw IOException("檔案不完整")
            resolver.update(uri, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
        Unit
    }

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PERMISSION_GRANTED

    companion object {
        const val EXPORT_DIR = "Pictures/匯出"
        val PERMISSIONS = arrayOf(
            READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED, ACCESS_MEDIA_LOCATION,
        )
    }
}

/** 挑選畫面使用系統已經做好的縮圖，不必逐張解碼 2 億畫素原檔。 */
class DeviceThumbFetcher(private val photo: DevicePhoto, private val resolver: ContentResolver) : Fetcher {
    override suspend fun fetch(): FetchResult = ImageFetchResult(
        image = resolver.loadThumbnail(photo.uri, Size(384, 384), null).asImage(),
        isSampled = true,
        dataSource = DataSource.DISK,
    )

    class Factory(private val resolver: ContentResolver) : Fetcher.Factory<DevicePhoto> {
        override fun create(data: DevicePhoto, options: Options, imageLoader: ImageLoader) =
            DeviceThumbFetcher(data, resolver)
    }
}

object DeviceThumbKeyer : Keyer<DevicePhoto> {
    override fun key(data: DevicePhoto, options: Options) = "device:${data.id}:${data.size}"
}
