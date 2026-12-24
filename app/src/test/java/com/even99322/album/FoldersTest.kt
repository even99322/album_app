package com.even99322.album

import com.even99322.album.data.DevicePhoto
import com.even99322.album.data.albumPath
import com.even99322.album.data.foldersIn
import com.even99322.album.data.isInside
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldersTest {
    private var nextId = 0L

    private fun photo(path: String) =
        DevicePhoto(nextId++, "a.jpg", "image/jpeg", 1, 0, path.substringAfterLast('/'), path, 0)

    private val photos = listOf(
        photo(""),
        photo("Pictures"),
        photo("Pictures/旅行/日本/東京"),
        photo("Pictures/旅行/日本/大阪"),
        photo("Pictures/旅行/韓國"),
        photo("Pictures/旅行2"),
        photo("mod"),
    )

    @Test
    fun topLevelCountsEverythingBelow() {
        val folders = foldersIn(photos, "")
        assertEquals(listOf("mod", "Pictures"), folders.map { it.path })
        assertEquals(5, folders.last().photos.size)
        assertEquals(2, folders.last().subfolders)
    }

    @Test
    fun foldersWithoutOwnPhotosAreListed() {
        val travel = foldersIn(photos, "Pictures").first()
        assertEquals("旅行", travel.name)
        assertEquals(3, travel.photos.size)
        assertEquals(2, travel.subfolders)
        assertEquals(listOf("大阪", "東京"), foldersIn(photos, "Pictures/旅行/日本").map { it.name })
        assertTrue(foldersIn(photos, "Pictures/旅行/韓國").isEmpty())
    }

    @Test
    fun similarNameIsNotInside() {
        assertTrue(isInside("Pictures/旅行", "Pictures/旅行"))
        assertTrue(isInside("Pictures/旅行/日本", "Pictures/旅行"))
        assertFalse(isInside("Pictures/旅行2", "Pictures/旅行"))
    }

    @Test
    fun albumsStartAtTheChosenFolder() {
        assertEquals(listOf("旅行"), albumPath("Pictures/旅行", "Pictures/旅行"))
        assertEquals(listOf("旅行", "日本", "東京"), albumPath("Pictures/旅行/日本/東京", "Pictures/旅行"))
        assertEquals(listOf("mod"), albumPath("mod", "mod"))
    }
}
