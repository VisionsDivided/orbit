// Copyright 2026 The Orbit authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro.data

import android.content.Context
import io.github.kmmarin.tvbro.orbit.OrbitLink
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * The home server's last answers for what the app opens with (Home, Movies and Shows, the profile list), so a start shows them
 * at once and the fresh answer replaces them when it arrives. Each belongs to one server, account and profile
 * ([owner]) and is never shown to another; all are removed when the TV is unlinked. Sealed like the cache files
 * ([Sealed] under [CacheKey]): they say what the household watches. Call off the main thread.
 */
object StartCache {
    const val HOME = "home"
    const val PROFILES = "profiles"
    const val MOVIES = "movies"
    const val SHOWS = "shows"
    private const val MAX = 4_000_000L
    private fun file(dir: File, name: String) = File(dir, "start-$name.bin")

    /** Who an answer belongs to (a hash: no server address or name in the file). */
    fun owner(l: OrbitLink): String = MessageDigest.getInstance("SHA-256")
        .digest(listOf(l.server, l.account, l.profile, l.kids.toString()).joinToString("\u0000").toByteArray())
        .joinToString("") { "%02x".format(it) }

    fun read(ctx: Context, name: String, owner: String): String? = try { read(ctx.filesDir, CacheKey.get(ctx), name, owner) } catch (e: Exception) { null }
    fun write(ctx: Context, name: String, owner: String, body: String) {
        try { write(ctx.filesDir, CacheKey.get(ctx), name, owner, body) } catch (e: Exception) { Diag.log("start cache not saved (${e.javaClass.simpleName})") }
    }
    fun clear(ctx: Context) = clear(ctx.filesDir)

    /** The stored answer, or null when there is none, it belongs to someone else or it cannot be read (then deleted). */
    @Synchronized internal fun read(dir: File, key: ByteArray, name: String, owner: String): String? {
        val f = file(dir, name)
        if (!f.exists()) return null
        return try {
            if (f.length() > MAX) throw java.io.IOException("too large")
            DataInputStream(ByteArrayInputStream(Sealed.open(f.readBytes(), key))).use { i ->
                if (i.readUTF() != owner) null else String(i.readBytes(), Charsets.UTF_8)
            }
        } catch (e: Exception) { f.delete(); null }
    }

    /** Written to a temporary file and renamed, so a power cut never leaves half an answer. */
    @Synchronized internal fun write(dir: File, key: ByteArray, name: String, owner: String, body: String) {
        val b = ByteArrayOutputStream()
        DataOutputStream(b).use { it.writeUTF(owner); it.write(body.toByteArray(Charsets.UTF_8)) }
        if (b.size() > MAX / 2) return
        val f = file(dir, name); val tmp = File(dir, "start-$name.tmp")
        tmp.writeBytes(Sealed.seal(b.toByteArray(), key))
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) tmp.delete() }
    }

    @Synchronized internal fun clear(dir: File) {
        for (n in listOf(HOME, PROFILES, MOVIES, SHOWS)) { file(dir, n).delete(); File(dir, "start-$n.tmp").delete() }
    }
}
