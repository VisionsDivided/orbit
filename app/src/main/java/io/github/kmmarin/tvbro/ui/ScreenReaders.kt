// Copyright 2026 The Orbit authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Compose describes the whole screen again after every change as soon as any accessibility service is on. On a TV that
 * is often one that only watches for the Home button (a launcher's), which cannot read the screen: in the guide that
 * description was 40 % of the work of each move. The screen is described only when something on the device can use it.
 */
object ScreenReaders {
    /** Whether a service with these [capabilities] and [feedback] can use a description of the screen. */
    fun reads(capabilities: Int, feedback: Int): Boolean =
        capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT != 0 ||
            feedback and (AccessibilityServiceInfo.FEEDBACK_SPOKEN or AccessibilityServiceInfo.FEEDBACK_BRAILLE) != 0

    /** True when in doubt. */
    fun anyOn(am: AccessibilityManager): Boolean = am.isTouchExplorationEnabled || runCatching {
        am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { reads(it.capabilities, it.feedbackType) }
    }.getOrDefault(true)
}

/** For the app's root: leaves the screen undescribed while nothing on the device reads it (see [ScreenReaders]). */
@Composable
fun rememberScreenDescription(): Modifier {
    val ctx = LocalContext.current
    val am = remember(ctx) { ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager }
    var on by remember(am) { mutableStateOf(ScreenReaders.anyOn(am)) }
    DisposableEffect(am) {
        val check = { on = ScreenReaders.anyOn(am) }
        val state = AccessibilityManager.AccessibilityStateChangeListener { check() }
        val touch = AccessibilityManager.TouchExplorationStateChangeListener { check() }
        am.addAccessibilityStateChangeListener(state); am.addTouchExplorationStateChangeListener(touch)
        // a second service turned on while another already was: Android 13 tells, before that it is seen on return to the app
        val services = if (Build.VERSION.SDK_INT >= 33) AccessibilityManager.AccessibilityServicesStateChangeListener { check() }
            .also { am.addAccessibilityServicesStateChangeListener(it) } else null
        onDispose {
            am.removeAccessibilityStateChangeListener(state); am.removeTouchExplorationStateChangeListener(touch)
            if (Build.VERSION.SDK_INT >= 33 && services != null) am.removeAccessibilityServicesStateChangeListener(services)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { on = ScreenReaders.anyOn(am) }
    return if (on) Modifier else Modifier.clearAndSetSemantics { }
}
