// Copyright 2026 The Orbit authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kmmarin.tvbro.ui.SafeFocus
import io.github.kmmarin.tvbro.ui.movies.DetailButton
import io.github.kmmarin.tvbro.ui.movies.DetailData
import io.github.kmmarin.tvbro.ui.movies.DetailView
import io.github.kmmarin.tvbro.ui.movies.EpCard
import io.github.kmmarin.tvbro.ui.orbit5.NavTab
import io.github.kmmarin.tvbro.ui.orbit5.OrbitCanvas
import io.github.kmmarin.tvbro.ui.shell.ShellFrame
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A show's page with the remote: the season tabs are one press away from any episode (DetailScreen.kt DetailView). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class SeasonFocusTest {
    @get:Rule val rule = createComposeRule()
    private var season by mutableIntStateOf(0)

    private fun page(count: Int, episodes: Int = 24, start: Int = 0) {
        season = start
        rule.setContent {
            val play = remember { SafeFocus() }
            OrbitCanvas {
                ShellFrame(active = NavTab.SHOWS, onTab = {}, onSearch = {}, onAvatar = {}, profileName = "Dani", legend = false) {
                    DetailView(
                        DetailData("Harbour Lights", "Series", synopsis = "A port town."),
                        listOf(DetailButton("Play S1 E1", primary = true), DetailButton("Play from start"), DetailButton("My list"), DetailButton("Trailer"), DetailButton("More")),
                        seasons = (1..count).map { "Season $it" }, season = season, onSeason = { season = it },
                        episodes = (1..episodes).map { EpCard("s$season-e$it", "E$it", "40 min", null) }, playFocus = play,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun key(k: Key, times: Int = 1) = repeat(times) { rule.onRoot().performKeyInput { pressKey(k) }; rule.waitForIdle() }
    private fun focused(tag: String) = rule.onNodeWithTag(tag).assertIsFocused()
    private fun intoEpisodes() { rule.onNodeWithTag("season-$season").requestFocus(); rule.waitForIdle(); key(Key.DirectionDown) }

    @Test fun upFromALateEpisodeReachesItsSeason() {
        page(3); intoEpisodes(); key(Key.DirectionRight, 15)
        key(Key.DirectionUp)
        focused("season-0"); assertEquals(0, season)
    }

    @Test fun upNeverChangesTheSeason() {
        page(6, start = 4); intoEpisodes()
        key(Key.DirectionUp)
        focused("season-4"); assertEquals(4, season)
    }

    @Test fun anotherSeasonFromALateEpisodeAndDownIntoIt() {
        page(3); intoEpisodes(); key(Key.DirectionRight, 12); key(Key.DirectionUp); key(Key.DirectionRight)
        focused("season-1"); assertEquals(1, season)
        key(Key.DirectionDown)
        rule.onNode(isFocused() and hasAnyAncestor(hasTestTag("ep-s1-e1"))).assertExists()     // the new season starts at its first episode
        key(Key.DirectionRight, 10); key(Key.DirectionUp)
        focused("season-1")
        key(Key.DirectionLeft)
        focused("season-0")
    }

    @Test fun everySeasonOfALongShowCanBeReached() {
        page(18); rule.onNodeWithTag("season-0").requestFocus(); rule.waitForIdle()
        key(Key.DirectionRight, 17)
        focused("season-17"); rule.onNodeWithTag("season-17").assertIsDisplayed(); assertEquals(17, season)
        key(Key.DirectionRight)
        focused("season-17")
        key(Key.DirectionDown); key(Key.DirectionUp)
        focused("season-17")
    }

    @Test fun aLateSeasonIsShownWhenThePageOpens() {
        page(18, start = 15)
        rule.onNodeWithTag("season-15").assertIsDisplayed()
    }

    @Test fun downFromAnyButtonReachesTheSeasonAndUpGoesBack() {
        page(3, start = 1); rule.onNodeWithTag("detail-btn-4").requestFocus(); rule.waitForIdle()
        key(Key.DirectionDown)
        focused("season-1")
        key(Key.DirectionUp)
        focused("detail-btn-0")
    }
}
