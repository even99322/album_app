package com.even99322.album.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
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

/** 使用者自己分類的相簿；一張相片可以同時在好幾本相簿裡。[parentId] 為 null 代表最上層。 */
data class Album(val id: Long, val name: String, val photos: List<Photo>, val parentId: Long? = null)

/** 兩個互不相通的空間，各有自己的相片、相簿與開啟順序。 */
enum class Space { MAIN, HIDDEN }

/** 一個空間裡的全部內容；相片依拍攝時間由新到舊。 */
data class Shelf(val photos: List<Photo>, val albums: List<Album>) {
    private val children = albums.groupBy { it.parentId }
    private val nested = HashMap<Long, List<Photo>>()

    /** 下一層的相簿；null 代表最上層。 */
    fun childrenOf(albumId: Long?): List<Album> = children[albumId].orEmpty()

    /** 這本相簿底下每一層的子相簿，不含自己。 */
    fun descendantsOf(album: Album): List<Album> = childrenOf(album.id).flatMap { listOf(it) + descendantsOf(it) }

    /** 這本相簿和所有子相簿裡的相片，同一張只算一次。 */
    fun allPhotosIn(album: Album): List<Photo> = nested.getOrPut(album.id) {
        (listOf(album) + descendantsOf(album)).flatMap { it.photos }.distinctBy { it.id }
    }

    /** 含上層的名稱，例如「旅行 › 日本」；不同層可能有同名的相簿。 */
    fun label(album: Album): String =
        generateSequence(album) { child -> albums.find { it.id == child.parentId } }
            .toList().asReversed().joinToString(" › ") { it.name }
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

    private val _shelves = MutableStateFlow<Map<Space, Shelf>?>(null)

    /** null 代表尚未載入。 */
    val shelves: StateFlow<Map<Space, Shelf>?> = _shelves.asStateFlow()

    fun file(photo: Photo) = File(photosDir, photo.id)

    /** 縮圖；極少數無法產生縮圖的格式退回原檔。 */
    fun thumb(photo: Photo): File = File(thumbsDir, photo.id).takeIf { it.exists() } ?: file(photo)

    suspend fun load() = withContext(Dispatchers.IO) {
        writeLock.withLock {
            if (_shelves.value != null) return@withLock
            // 上次匯入中途被系統關閉時留下的半成品
            photosDir.listFiles { f -> f.name.endsWith(TMP) }?.forEach { it.delete() }
            refresh()
        }
    }

    /**
     * 完整複製一個檔案並寫入磁碟後才回傳；任何一步失敗都會丟出例外且不留下紀錄，
     * 因此呼叫端可以放心在成功後刪除原始檔。同一個空間裡相同內容不會重複存放。
     * 整批完成後要呼叫 [reload]。
     *
     * @param albumId 存入後放進這本相簿；null 代表最上層。
     * @param path 在 [albumId] 底下逐層往下的子相簿名稱，沒有的會建立；相片放進最後一層。
     */
    suspend fun add(
        space: Space,
        albumId: Long?,
        path: List<String>,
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
                val known = find(sha256, space)
                if (known != null) {
                    db.writableDatabase.transaction { putInAlbum(this, known, space, albumId, path) }
                    return@withLock
                }

                val photo = Photo(id, name, mime, takenAt, copied, sha256, durationMs)
                if (!tmp.renameTo(file(photo))) throw IOException("無法寫入相簿")
                runCatching { createThumb(photo) }
                db.writableDatabase.transaction {
                    insert(this, photo, space)
                    putInAlbum(this, photo.id, space, albumId, path)
                }
            } finally {
                tmp.delete()
            }
        }
    }

    suspend fun delete(photos: Collection<Photo>) {
        change { photos.forEach { delete(PHOTOS, "id = ?", arrayOf(it.id)) } }
        withContext(Dispatchers.IO) { photos.forEach(::deleteFiles) }
    }

    /** 換到另一個空間；原本的相簿分類不會跟過去。 */
    suspend fun move(photos: Collection<Photo>, to: Space, albumId: Long?) {
        val duplicates = mutableListOf<Photo>()
        change {
            photos.forEach { photo ->
                val twin = find(photo.sha256, to)
                if (twin != null) {
                    // 那邊已經有一模一樣的檔案，留一份就好
                    delete(PHOTOS, "id = ?", arrayOf(photo.id))
                    duplicates += photo
                } else {
                    delete(ALBUM_PHOTOS, "photo_id = ?", arrayOf(photo.id))
                    update(PHOTOS, ContentValues().apply { put("space", to.ordinal) }, "id = ?", arrayOf(photo.id))
                }
                putInAlbum(this, twin ?: photo.id, to, albumId, emptyList())
            }
        }
        withContext(Dispatchers.IO) { duplicates.forEach(::deleteFiles) }
    }

    suspend fun addToAlbum(photos: Collection<Photo>, albumId: Long) = change {
        photos.forEach { link(this, albumId, it.id) }
    }

    /** 在 [parentId] 底下建立相簿並放進相片；同一層已經有這個名稱時直接放進那一本。 */
    suspend fun createAlbum(photos: Collection<Photo>, space: Space, parentId: Long?, name: String) = change {
        val id = albumNamed(this, space, parentId, name)
        photos.forEach { link(this, id, it.id) }
    }

    suspend fun removeFromAlbum(photos: Collection<Photo>, albumId: Long) = change {
        photos.forEach { delete(ALBUM_PHOTOS, "album_id = ? AND photo_id = ?", arrayOf("$albumId", it.id)) }
    }

    /** 同一層已經有這個名稱時回傳 false。 */
    suspend fun renameAlbum(albumId: Long, name: String): Boolean = change {
        val values = ContentValues().apply { put("name", name) }
        updateWithOnConflict(ALBUMS, values, "id = ?", arrayOf("$albumId"), SQLiteDatabase.CONFLICT_IGNORE) > 0
    }

    /** 連同子相簿一起刪除，裡面的相片還在。 */
    suspend fun deleteAlbum(albumId: Long) {
        change { delete(ALBUMS, "id = ?", arrayOf("$albumId")) }
    }

    suspend fun reload() = withContext(Dispatchers.IO) { writeLock.withLock { refresh() } }

    private suspend fun <T> change(block: SQLiteDatabase.() -> T): T = withContext(Dispatchers.IO) {
        writeLock.withLock { db.writableDatabase.transaction(block).also { refresh() } }
    }

    private fun deleteFiles(photo: Photo) {
        file(photo).delete()
        File(thumbsDir, photo.id).delete()
    }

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

    private fun find(sha256: String, space: Space): String? = db.readableDatabase
        .rawQuery("SELECT id FROM $PHOTOS WHERE sha256 = ? AND space = ?", arrayOf(sha256, "${space.ordinal}"))
        .use { if (it.moveToFirst()) it.getString(0) else null }

    private fun insert(db: SQLiteDatabase, photo: Photo, space: Space) {
        val values = ContentValues().apply {
            put("id", photo.id)
            put("name", photo.name)
            put("mime", photo.mime)
            put("taken_at", photo.takenAt)
            put("size", photo.size)
            put("sha256", photo.sha256)
            put("duration_ms", photo.durationMs)
            put("space", space.ordinal)
        }
        db.insertOrThrow(PHOTOS, null, values)
    }

    private fun putInAlbum(db: SQLiteDatabase, photoId: String, space: Space, albumId: Long?, path: List<String>) {
        val id = path.fold(albumId) { parent, name -> albumNamed(db, space, parent, name) } ?: return
        link(db, id, photoId)
    }

    private fun link(db: SQLiteDatabase, albumId: Long, photoId: String) {
        db.execSQL("INSERT OR IGNORE INTO $ALBUM_PHOTOS (album_id, photo_id) VALUES (?, ?)", arrayOf(albumId, photoId))
    }

    private fun albumNamed(db: SQLiteDatabase, space: Space, parentId: Long?, name: String): Long {
        db.execSQL(
            "INSERT OR IGNORE INTO $ALBUMS (name, space, parent_id) VALUES (?, ?, ?)",
            arrayOf(name, space.ordinal, parentId),
        )
        return db.rawQuery(
            "SELECT id FROM $ALBUMS WHERE name = ? AND space = ${space.ordinal} AND IFNULL(parent_id, 0) = ${parentId ?: 0}",
            arrayOf(name),
        ).use { it.moveToFirst(); it.getLong(0) }
    }

    private fun refresh() {
        val db = db.readableDatabase
        _shelves.value = Space.entries.associateWith { space ->
            val photos = db.rows(
                "SELECT id, name, mime, taken_at, size, sha256, duration_ms FROM $PHOTOS WHERE space = ${space.ordinal} " +
                    "ORDER BY taken_at DESC, id",
            ) { Photo(getString(0), getString(1), getString(2), getLong(3), getLong(4), getString(5), getLong(6)) }
            val members = db.rows(
                "SELECT album_id, photo_id FROM $ALBUM_PHOTOS JOIN $ALBUMS ON id = album_id WHERE space = ${space.ordinal}",
            ) { getLong(0) to getString(1) }.groupBy({ it.first }, { it.second })
            val albums = db.rows(
                "SELECT id, name, parent_id FROM $ALBUMS WHERE space = ${space.ordinal} ORDER BY name COLLATE LOCALIZED",
            ) {
                val inside = members[getLong(0)].orEmpty().toSet()
                Album(
                    getLong(0), getString(1), photos.filter { it.id in inside },
                    parentId = if (isNull(2)) null else getLong(2),
                )
            }
            Shelf(photos, albums)
        }
    }

    private fun <T> SQLiteDatabase.rows(sql: String, read: Cursor.() -> T): List<T> = rawQuery(sql, null).use { c ->
        buildList { while (c.moveToNext()) add(c.read()) }
    }

    private fun extension(name: String, mime: String): String {
        val ext = name.substringAfterLast('.', "").lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,5}")) }
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        return if (ext == null) "" else ".$ext"
    }

    private class Db(context: Context) : SQLiteOpenHelper(context, "album.db", null, 4) {
        override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

        override fun onCreate(db: SQLiteDatabase) {
            createPhotos(db)
            createAlbums(db)
        }

        /** 由系統包在同一個交易裡；中途失敗會整個還原，不會只升級一半。 */
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // 1.0.0 只能存相片，沒有影片長度
            if (oldVersion < 2) db.execSQL("ALTER TABLE $PHOTOS ADD COLUMN duration_ms INTEGER NOT NULL DEFAULT 0")
            // 1.1.1 以前沒有隱藏空間；「內容不重複」要改成各空間分開計算，SQLite 只能重建表格
            if (oldVersion < 3) {
                db.execSQL("ALTER TABLE $PHOTOS RENAME TO old_photos")
                createPhotos(db)
                db.execSQL(
                    "INSERT INTO $PHOTOS (id, name, mime, taken_at, size, sha256, duration_ms) " +
                        "SELECT id, name, mime, taken_at, size, sha256, duration_ms FROM old_photos",
                )
                db.execSQL("DROP TABLE old_photos")
                createAlbums(db)
            } else if (oldVersion < 4) {
                // 1.2.0 的相簿沒有上下層；「名稱不重複」要改成同一層才算，一樣只能重建表格。
                // 先改名並搬完資料，最後才刪舊表，而且先刪關聯表，免得外鍵連帶刪掉分類。
                db.execSQL("ALTER TABLE $ALBUMS RENAME TO old_albums")
                db.execSQL("ALTER TABLE $ALBUM_PHOTOS RENAME TO old_album_photos")
                createAlbums(db)
                db.execSQL("INSERT INTO $ALBUMS (id, name, space) SELECT id, name, space FROM old_albums")
                db.execSQL("INSERT INTO $ALBUM_PHOTOS SELECT album_id, photo_id FROM old_album_photos")
                db.execSQL("DROP TABLE old_album_photos")
                db.execSQL("DROP TABLE old_albums")
            }
        }

        private fun createPhotos(db: SQLiteDatabase) = db.execSQL(
            """CREATE TABLE $PHOTOS (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                mime TEXT NOT NULL,
                taken_at INTEGER NOT NULL,
                size INTEGER NOT NULL,
                sha256 TEXT NOT NULL,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                space INTEGER NOT NULL DEFAULT 0,
                UNIQUE (sha256, space)
            )""",
        )

        private fun createAlbums(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE $ALBUMS (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    space INTEGER NOT NULL,
                    parent_id INTEGER REFERENCES $ALBUMS(id) ON DELETE CASCADE
                )""",
            )
            // SQLite 把每個 NULL 都當成不同的值，所以最上層要換成 0 才比得出重複
            db.execSQL("CREATE UNIQUE INDEX album_names ON $ALBUMS (space, IFNULL(parent_id, 0), name)")
            db.execSQL(
                """CREATE TABLE $ALBUM_PHOTOS (
                    album_id INTEGER NOT NULL REFERENCES $ALBUMS(id) ON DELETE CASCADE,
                    photo_id TEXT NOT NULL REFERENCES $PHOTOS(id) ON DELETE CASCADE,
                    PRIMARY KEY (album_id, photo_id)
                )""",
            )
        }
    }

    private companion object {
        const val PHOTOS = "photos"
        const val ALBUMS = "albums"
        const val ALBUM_PHOTOS = "album_photos"
        const val TMP = ".tmp"
        const val MIN_FREE_SPACE = 200L * 1024 * 1024
        const val THUMB_SIZE = 480
    }
}

private fun <T> SQLiteDatabase.transaction(block: SQLiteDatabase.() -> T): T {
    beginTransaction()
    try {
        return block().also { setTransactionSuccessful() }
    } finally {
        endTransaction()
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
