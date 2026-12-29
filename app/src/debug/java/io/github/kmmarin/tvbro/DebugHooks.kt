// Copyright 2026 The tvBro authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro

import android.util.Log
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Test hooks, compiled into DEBUG builds only (the release source set has a no-op copy). Driven with system properties
 * from adb, so no saved setting is ever changed:
 *  - `adb shell setprop debug.tvbro.noautoplay 1`: the next start resumes nothing (no channel, no full screen), so the
 *    UI can be inspected with uiautomator (it cannot dump while video plays on some devices);
 *  - `adb shell setprop debug.tvbro.stop <any new value>`: stops live playback now (full screen closes, preview off);
 *  - `adb shell setprop debug.tvbro.core rust|kotlin|shadow`: which implementation runs from the next start
 *    (see [io.github.kmmarin.tvbro.data.CoreSwitch]); shadow compares both, summary in `files/core-shadow.log`;
 *  - `adb shell setprop debug.tvbro.startprof 1`: samples the main thread for the first 5 s (tag tvbro-prof);
 *  - `adb shell setprop debug.tvbro.epgbench kotlin|core`: one guide store benchmark run at the next start ([EpgBench]);
 *  - logcat tag `tvbro-perf`: key press to the end of the next drawn frame, in ms;
 *  - logcat tag `tvbro-dbg`: screen / section / playing channel / player state on every change, and every new media
 *    item (a re-buffer) of the live player. Stream addresses are never logged.
 */
object DebugHooks {
    private const val TAG = "tvbro-dbg"

    private fun prop(k: String): String = try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, k) as? String ?: ""
    } catch (e: Throwable) { "" }

    fun noAutoplay(): Boolean = prop("debug.tvbro.noautoplay") == "1"

    /**
     * `setprop debug.tvbro.startprof 1`: samples the main thread's stack every 50 ms for the first 5 s after start and
     * logs (tag tvbro-prof) the app frames seen most, to find what holds up the first frame.
     */
    fun startProfile() {
        if (prop("debug.tvbro.startprof") != "1") return
        val mainT = android.os.Looper.getMainLooper().thread
        Thread({
            val counts = HashMap<String, Int>()
            val t0 = android.os.SystemClock.uptimeMillis()
            var n = 0
            while (android.os.SystemClock.uptimeMillis() - t0 < 5000) {
                val st = mainT.stackTrace
                val idle = st.firstOrNull()?.let { it.methodName == "nativePollOnce" } == true
                if (!idle) {
                    n++
                    val frames = st.filter { it.className.startsWith("io.github.kmmarin.tvbro") }.take(3).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                    val top = st.take(2).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                    val k = "$top || $frames"
                    counts[k] = (counts[k] ?: 0) + 1
                    Log.i("tvbro-prof", "+${android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()} $k")
                }
                Thread.sleep(50)
            }
            for ((k, v) in counts.entries.sortedByDescending { it.value }.take(25)) Log.i("tvbro-prof", "TOP $v x50ms $k")
        }, "tvbro-prof").start()
    }

    /** `debug.tvbro.core`: Rust core rollout override for the next start ("rust", "kotlin" or "m3u=rust,pin=kotlin"). */
    fun coreProp(): String = prop("debug.tvbro.core")

    // ---- Speed log (logcat tag `tvbro-perf`): key press to the end of the next drawn frame, and when each screen's
    // content appears (ms after the last key). Measures what the user sees, including keys queued behind slow work.
    private const val PERF = "tvbro-perf"
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastKeyAt = 0L
    private var lastKey = ""

    /** Runs [f] after the next frame has been laid out and drawn on the main thread. */
    private fun afterFrame(f: () -> Unit) { android.view.Choreographer.getInstance().postFrameCallback { main.post(f) } }

    /** Called first in MainActivity.dispatchKeyEvent. */
    fun key(e: android.view.KeyEvent) {
        if (e.action != android.view.KeyEvent.ACTION_DOWN) return
        val t0 = e.eventTime
        val name = android.view.KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")
        lastKeyAt = t0; lastKey = name
        afterFrame { Log.i(PERF, "key $name lat=${android.os.SystemClock.uptimeMillis() - t0}") }
    }

    fun attach(m: AppModel) {
        Log.i(TAG, "debug hooks on, noautoplay=${noAutoplay()}")
        prop("debug.tvbro.epgbench").takeIf { it == "kotlin" || it == "core" }?.let { which ->
            val app = m.getApplication<android.app.Application>()
            Thread({ EpgBench.run(app, which) }, "tvbro-bench").start()
        }
        m.viewModelScope.launch {
            var stopSeen = prop("debug.tvbro.stop")
            var last = ""
            var watched: Player? = null
            while (true) {
                delay(400)
                val s = prop("debug.tvbro.stop")
                if (s != stopSeen) { stopSeen = s; if (s.isNotEmpty()) stop(m) }
                val exo = m.liveExo
                if (exo != null && exo !== watched) { watched = exo; exo.addListener(listener) }
                val st = "screen=${m.screen} section=${m.section} current=${m.current?.name} focus=${m.focusCh?.name} " +
                    "player=${exo?.let { "state=${it.playbackState} playing=${it.isPlaying} vol=${it.volume}" }} loaded=${m.liveKey != null} fg=${m.foreground} liveplayers=${io.github.kmmarin.tvbro.ui.LivePlayer.built} models=${io.github.kmmarin.tvbro.ui.LivePlayer.users} conns=${io.github.kmmarin.tvbro.ui.LiveConns.open}"
                if (st != last) { last = st; Log.i(TAG, st) }
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { Log.i(TAG, "player: new media item (reason $reason)") }
        override fun onPlaybackStateChanged(state: Int) { Log.i(TAG, "player: state $state") }
        override fun onIsPlayingChanged(isPlaying: Boolean) { Log.i(TAG, "player: playing=$isPlaying") }
    }

    private fun stop(m: AppModel) {
        Log.i(TAG, "stop requested")
        if (m.screen == Screen.PLAYER) m.leavePlayer()
        else if (m.screen == Screen.VODPLAY) m.screen = Screen.LIST
        m.current = null
        m.liveExo?.let { it.stop(); it.clearMediaItems() }
        m.liveUrl = null; m.liveKey = null
    }
}
