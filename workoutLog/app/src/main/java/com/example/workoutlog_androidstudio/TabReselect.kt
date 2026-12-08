package com.example.workoutlog_androidstudio

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf

/** Tapping the tab you're already on scrolls that tab back to the top, as
 *  in most apps. MainActivity bumps the tab's counter; the tab's list
 *  (made with [rememberTabListState]) sees the change and scrolls up. */
object TabReselect {
    /** One counter per bottom tab, by position: Home, Workouts, Progress, Profile. */
    val ticks = mutableStateListOf(0, 0, 0, 0)

    fun reselect(tabIndex: Int) {
        if (tabIndex in ticks.indices) ticks[tabIndex] = ticks[tabIndex] + 1
    }
}

/** The list state for a tab's main list: saved like any other (so the
 *  scroll position survives recreation), and scrolled to the top when its
 *  tab is tapped again. */
@Composable
fun rememberTabListState(tabIndex: Int): LazyListState {
    val state = rememberLazyListState()
    val tick = TabReselect.ticks[tabIndex]
    LaunchedEffect(tick) {
        if (tick > 0) state.animateScrollToItem(0)
    }
    return state
}
