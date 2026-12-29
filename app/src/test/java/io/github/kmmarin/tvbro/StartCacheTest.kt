// Copyright 2026 The Orbit authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro

import io.github.kmmarin.tvbro.data.StartCache
import io.github.kmmarin.tvbro.orbit.OrbitLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StartCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = ByteArray(32) { it.toByte() }
    private fun link(profile: String, kids: Boolean = false) = OrbitLink("https://orbit.example.com", "s", "c", "a", "u", profile, kids, "TV")

    @Test fun givesBackWhatWasStored() {
        val o = StartCache.owner(link("Ana"))
        StartCache.write(tmp.root, key, StartCache.HOME, o, "{\"rows\":[\"é\"]}")
        assertEquals("{\"rows\":[\"é\"]}", StartCache.read(tmp.root, key, StartCache.HOME, o))
        assertFalse("sealed on disk", File(tmp.root, "start-home.bin").readBytes().toString(Charsets.ISO_8859_1).contains("rows"))
    }

    @Test fun neverShownToAnotherProfile() {
        val a = StartCache.owner(link("Ana")); val kids = StartCache.owner(link("Ana", kids = true)); val b = StartCache.owner(link("Ben"))
        assertNotEquals(a, kids); assertNotEquals(a, b)
        StartCache.write(tmp.root, key, StartCache.HOME, a, "{}")
        assertNull(StartCache.read(tmp.root, key, StartCache.HOME, b))
        assertNull(StartCache.read(tmp.root, key, StartCache.HOME, kids))
        assertEquals("{}", StartCache.read(tmp.root, key, StartCache.HOME, a)) // still there for its own profile
    }

    @Test fun damagedOrForeignFileIsDropped() {
        val o = StartCache.owner(link("Ana")); val f = File(tmp.root, "start-home.bin")
        StartCache.write(tmp.root, key, StartCache.HOME, o, "{}")
        f.writeBytes(f.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertNull(StartCache.read(tmp.root, key, StartCache.HOME, o)); assertFalse(f.exists())
        StartCache.write(tmp.root, key, StartCache.HOME, o, "{}")
        assertNull(StartCache.read(tmp.root, ByteArray(32), StartCache.HOME, o)); assertFalse(f.exists())
    }

    @Test fun unlinkRemovesEverything() {
        val o = StartCache.owner(link("Ana"))
        StartCache.write(tmp.root, key, StartCache.HOME, o, "{}"); StartCache.write(tmp.root, key, StartCache.PROFILES, o, "{}")
        assertTrue(tmp.root.list()!!.isNotEmpty())
        StartCache.clear(tmp.root)
        assertEquals(0, tmp.root.list()!!.size)
    }
}
