package com.even99322.album

import com.even99322.album.update.isNewer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    @Test
    fun newerVersions() {
        assertTrue(isNewer("1.0.1", "1.0.0"))
        assertTrue(isNewer("1.10.0", "1.9.9"))
        assertTrue(isNewer("2.0", "1.9.9"))
    }

    @Test
    fun sameOrOlderVersions() {
        assertFalse(isNewer("1.0.0", "1.0.0"))
        assertFalse(isNewer("1.0", "1.0.0"))
        assertFalse(isNewer("0.9.9", "1.0.0"))
    }
}
