package com.orbit.personalmanager

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/**
 * One level of the pages drawn below the timer and the sheets (ADR 0016): 0 the four main pages,
 * 1 Settings, 2 a page inside Settings, 3 an item's detail. [key] tells two pages of one level apart.
 */
internal data class StackPage(val depth: Int, val key: Any? = null)

/** Going deeper, or to another page of the same level (a related item's detail), moves forward. */
internal fun movesForward(from: StackPage, to: StackPage): Boolean = to.depth >= from.depth

internal const val PAGE_SLIDE_MS = 360
private const val PAGE_FADE_OUT_MS = 120
private const val PAGE_FADE_IN_MS = 240

/**
 * Forward: the new page slides in a quarter width from the end and fades in, while the old one drifts an eighth
 * the other way and fades out first, so the two never read as one cluttered frame. Back is the mirror image.
 * Durations follow the 240/360ms scale of ADR 0012; the system's "remove animations" setting shortens them.
 */
internal fun AnimatedContentTransitionScope<StackPage>.stackTransition(): ContentTransform {
    val sign = if (movesForward(initialState, targetState)) 1 else -1
    val enter = slideInHorizontally(tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing)) { sign * it / 4 } +
        fadeIn(tween(PAGE_FADE_IN_MS, delayMillis = PAGE_FADE_OUT_MS, easing = LinearOutSlowInEasing))
    val exit = slideOutHorizontally(tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing)) { -sign * it / 8 } +
        fadeOut(tween(PAGE_FADE_OUT_MS, easing = FastOutLinearInEasing))
    return enter togetherWith exit
}
