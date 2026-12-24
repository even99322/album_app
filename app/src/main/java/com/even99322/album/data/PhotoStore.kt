package com.even99322.album.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ThumbnailUtils
import android.util.Size
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID

/** 相簿裡的一張相片或一段影片。 */
data class Photo(
    val id: String,
    val name: String,
    val mime: String,
    val takenAt: Long,
    val size: Long,
    val sha256: String,
    /** 影片長度；相片為 0。 */
    val durationMs: Long,
) {
    val isVideo: Boolean get() = mime.startsWith("video/")
}

/**
 * 相片與影片本體放在 App 的內部儲存空間（/data/data/<package>/files/photos）。
 * Android 只允許本 App 讀取這個位置，所以檔案管理器與相簿 App 都看不到。
 */
class PhotoStore(context: Context) {

    private val photosDir = File(context.filesDir, "photos").apply { mkdirs() }
    private val thumbsDir = File(context.filesDir, "thumbs").apply { mkdirs() }
    private val db = Db(context)
    private val writeLock = Mutex()

    private val _photos = MutableStateFlow<List<Photo>?>(null)

    /** null 代表尚未載入。依拍攝時間由新到舊。 */
    val photos: StateFlow<List<Photo>?> = _photos.asStateFlow()

    fun file(photo: Photo) = File(photosDir, photo.id)

    /** 縮圖；極少數無法產生縮圖的格式退回原檔。 */
    fun thumb(photo: Photo): File = File(thumbsDir, photo.id).takeIf { it.exists() } ?: file(photo)

    suspend fun load() = withContext(Dispatchers.IO) {
        writeLock.withLock {
            // 上次匯入中途被系統關閉時留下的半成品
            photosDir.listFiles { f -> f.name.endsWith(TMP) }?.forEach { it.delete() }
            refresh()
        }
    }

    /**
     * 完整複製一個檔案並寫入磁碟後才回傳；任何一步失敗都會丟出例外且不留下紀錄，
     * 因此呼叫端可以放心在成功後刪除原始檔。相同內容不會重複存放。
     */
    suspend fun add(
        name: String,
        mime: String,
        takenAt: Long,
        expectedSize: Long,
        durationMs: Long,
        open: () -> InputStream,
        onBytes: (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        writeLock.withLock {
            if (photosDir.usableSpace < expectedSize + MIN_FREE_SPACE) throw IOException("手機儲存空間不足")

            val id = UUID.randomUUID().toString() + extension(name, mime)
            val tmp = File(photosDir, id + TMP)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                val copied = DigestInputStream(open(), digest).use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, onBytes).also { output.fd.sync() }
                    }
                }
                if (copied == 0L || (expectedSize > 0 && copied != expectedSize)) {
                    throw IOException("檔案不完整（$copied / $expectedSize bytes）")
                }
                val sha256 = digest.digest().toHex()
                if (exists(sha256)) return@withLock

                val photo = Photo(id, name, mime, takenAt, copied, sha256, durationMs)
                if (!tmp.renameTo(file(photo))) throw IOException("無法寫入相簿")
                runCatching { createThumb(photo) }
                insert(photo)
            } finally {
                tmp.delete()
            }
        }
    }

    suspend fun delete(photos: Collection<Photo>) = withContext(Dispatchers.IO) {
        writeLock.withLock {
            photos.forEach { photo ->
                db.writableDatabase.delete(TABLE, "id = ?", arrayOf(photo.id))
                file(photo).delete()
                File(thumbsDir, photo.id).delete()
            }
            refresh()
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) { writeLock.withLock { refresh() } }

    private fun createThumb(photo: Photo) {
        val bitmap = if (photo.isVideo) {
            ThumbnailUtils.createVideoThumbnail(file(photo), Size(THUMB_SIZE, THUMB_SIZE), null)
        } else {
            decodeScaled(file(photo))
        }
        FileOutputStream(File(thumbsDir, photo.id)).use {
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it)
        }
        bitmap.recycle()
    }

    private fun decodeScaled(file: File): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = THUMB_SIZE.toFloat() / minOf(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
        }

    private fun exists(sha256: String) = db.readableDatabase
        .rawQuery("SELECT 1 FROM $TABLE WHERE sha256 = ?", arrayOf(sha256))
        .use { it.moveToFirst() }

    private fun insert(photo: Photo) {
        val values = ContentValues().apply {
            put("id", photo.id)
            put("name", photo.name)
            put("mime", photo.mime)
            put("taken_at", photo.takenAt)
            put("size", photo.size)
            put("sha256", photo.sha256)
            put("duration_ms", photo.durationMs)
        }
        db.writableDatabase.insertOrThrow(TABLE, null, values)
    }

    private fun refresh() {
        _photos.value = db.readableDatabase.rawQuery(
            "SELECT id, name, mime, taken_at, size, sha256, duration_ms FROM $TABLE ORDER BY taken_at DESC, id", null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Photo(
                            c.getString(0), c.getString(1), c.getString(2),
                            c.getLong(3), c.getLong(4), c.getString(5), c.getLong(6),
                        ),
                    )
                }
            }
        }
    }

    private fun extension(name: String, mime: String): String {
        val ext = name.substringAfterLast('.', "").lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,5}")) }
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        return if (ext == null) "" else ".$ext"
    }

    private class Db(context: Context) : SQLiteOpenHelper(context, "album.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE $TABLE (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    mime TEXT NOT NULL,
                    taken_at INTEGER NOT NULL,
                    size INTEGER NOT NULL,
                    sha256 TEXT NOT NULL UNIQUE,
                    duration_ms INTEGER NOT NULL DEFAULT 0
                )""",
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // 1.0.0 只能存相片，沒有影片長度
            if (oldVersion < 2) db.execSQL("ALTER TABLE $TABLE ADD COLUMN duration_ms INTEGER NOT NULL DEFAULT 0")
        }
    }

    private companion object {
        const val TABLE = "photos"
        const val TMP = ".tmp"
        const val MIN_FREE_SPACE = 200L * 1024 * 1024
        const val THUMB_SIZE = 480
    }
}

/** 複製並持續回報累計位元組數；回傳總數。 */
fun InputStream.copyTo(output: OutputStream, onBytes: (Long) -> Unit): Long {
    val buffer = ByteArray(1 shl 20)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) return total
        output.write(buffer, 0, read)
        total += read
        onBytes(total)
    }
}

fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
