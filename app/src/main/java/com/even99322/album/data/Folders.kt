package com.even99322.album.data

/** 手機裡的一個資料夾；[photos] 包含底下所有子資料夾的相片。 */
data class DeviceFolder(val path: String, val photos: List<DevicePhoto>, val subfolders: Int) {
    val name: String get() = path.substringAfterLast('/')
}

/** [parent] 底下一層的資料夾；空字串代表內部儲存空間的最上層。只列出裡面有相片或影片的。 */
fun foldersIn(photos: List<DevicePhoto>, parent: String): List<DeviceFolder> {
    val prefix = if (parent.isEmpty()) "" else "$parent/"
    return photos
        .filter { it.path.startsWith(prefix) && it.path.length > prefix.length }
        .groupBy { prefix + it.path.removePrefix(prefix).substringBefore('/') }
        .map { (path, inside) ->
            val children = inside.filter { it.path != path }
                .distinctBy { it.path.removePrefix("$path/").substringBefore('/') }
            DeviceFolder(path, inside, children.size)
        }
        .sortedBy { it.name.lowercase() }
}

/** [path] 就是 [folder]，或在它底下。 */
fun isInside(path: String, folder: String) = path == folder || path.startsWith("$folder/")

/**
 * 匯入整個 [folder] 時，位於 [path] 的相片要放進哪一層相簿。
 * 例如匯入 Pictures/旅行，Pictures/旅行/日本 的相片放進「旅行 › 日本」。
 */
fun albumPath(path: String, folder: String): List<String> =
    listOf(folder.substringAfterLast('/')) +
        path.removePrefix(folder).split('/').filter { it.isNotEmpty() }
