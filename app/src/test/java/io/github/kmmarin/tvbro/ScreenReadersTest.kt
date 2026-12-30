// Copyright 2026 The Orbit authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro

import android.accessibilityservice.AccessibilityServiceInfo as A
import io.github.kmmarin.tvbro.ui.ScreenReaders
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenReadersTest {
    @Test fun aHomeButtonServiceDoesNotReadTheScreen() =
        assertFalse(ScreenReaders.reads(A.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS, A.FEEDBACK_GENERIC))

    @Test fun screenReadersDo() {
        assertTrue(ScreenReaders.reads(A.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT, A.FEEDBACK_GENERIC))
        assertTrue(ScreenReaders.reads(0, A.FEEDBACK_SPOKEN))
        assertTrue(ScreenReaders.reads(0, A.FEEDBACK_BRAILLE))
    }
}
