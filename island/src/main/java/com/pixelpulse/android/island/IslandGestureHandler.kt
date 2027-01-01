package com.pixelpulse.android.island

import com.pixelpulse.android.core.layout.OverlayIslandMode
import kotlin.math.abs

/**
 * Concrete, implemented actions produced by interactions on the floating island overlay.
 */
enum class IslandGestureAction {
    NONE,
    EXPAND,
    COLLAPSE,
    DISMISS_ACTIVITY,
    OPEN_APP
}

/**
 * Pure, testable interaction state machine for tap, long-press, and swipe gestures.
 */
object IslandGestureHandler {

    fun onSingleTap(
        mode: OverlayIslandMode,
        hasActiveEvent: Boolean
    ): IslandGestureAction = when {
        !hasActiveEvent || mode == OverlayIslandMode.IDLE -> IslandGestureAction.OPEN_APP
        mode == OverlayIslandMode.EXPANDED -> IslandGestureAction.COLLAPSE
        else -> IslandGestureAction.EXPAND
    }

    fun onLongPress(): IslandGestureAction = IslandGestureAction.OPEN_APP

    fun onSwipe(
        deltaX: Float,
        deltaY: Float,
        thresholdPx: Float,
        mode: OverlayIslandMode,
        hasActiveEvent: Boolean
    ): IslandGestureAction {
        if (!hasActiveEvent || thresholdPx <= 0f) return IslandGestureAction.NONE
        val absX = abs(deltaX)
        val absY = abs(deltaY)

        // Horizontal swipe (left/right) dismisses the active temporary activity.
        if (absX >= thresholdPx && absX > absY) {
            return IslandGestureAction.DISMISS_ACTIVITY
        }
        // Swipe up dismisses the active temporary activity.
        if (deltaY <= -thresholdPx && absY >= absX) {
            return IslandGestureAction.DISMISS_ACTIVITY
        }
        // Swipe down expands a compact active pill.
        if (deltaY >= thresholdPx && absY > absX && mode == OverlayIslandMode.ACTIVE) {
            return IslandGestureAction.EXPAND
        }
        return IslandGestureAction.NONE
    }
}
