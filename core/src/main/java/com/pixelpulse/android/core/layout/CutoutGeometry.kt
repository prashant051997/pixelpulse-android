package com.pixelpulse.android.core.layout

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure geometric snapshot of the display and system safe zones.
 *
 * All values are supplied dynamically at runtime from WindowMetrics / DisplayCutout /
 * WindowInsets so PixelPulse never hardcodes coordinates for a single Pixel 10 SKU.
 */
data class CutoutRect(
    val leftPx: Int,
    val topPx: Int,
    val rightPx: Int,
    val bottomPx: Int
) {
    val widthPx: Int get() = max(0, rightPx - leftPx)
    val heightPx: Int get() = max(0, bottomPx - topPx)
    val centerXPx: Int get() = leftPx + widthPx / 2
}

data class DisplayGeometrySnapshot(
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val statusBarHeightPx: Int,
    val density: Float,
    val cutoutRects: List<CutoutRect> = emptyList(),
    val isLandscape: Boolean = false
)

data class OverlayPlacement(
    val xOffsetPx: Int,
    val yOffsetPx: Int,
    val maxWidthPx: Int,
    val strategySummary: String,
    val avoidsCutout: Boolean,
    val avoidsStatusIndicators: Boolean
)

/**
 * Computes a safe overlay anchor below the status bar and any top display cutout.
 *
 * Safety invariant: We intentionally place the WindowManager prototype *below* the
 * status bar & camera cutout safe zone so we never obscure Android's clock, battery,
 * microphone/camera privacy indicators, or system dialogs.
 */
object CutoutAwareLayoutStrategy {
    private const val EXTRA_CLEARANCE_DP = 8f
    private const val HORIZONTAL_MARGIN_DP = 16f
    private const val MAX_WIDTH_DP = 360f
    private const val MIN_WIDTH_DP = 180f

    fun computePlacement(
        snapshot: DisplayGeometrySnapshot,
        desiredWidthDp: Float = 240f,
        extraTopSpacingDp: Float = 0f
    ): OverlayPlacement {
        val safeDensity = snapshot.density.coerceAtLeast(1f)
        val clampedExtraDp = extraTopSpacingDp.coerceIn(0f, 32f)
        val clearancePx = ((EXTRA_CLEARANCE_DP + clampedExtraDp) * safeDensity).roundToInt()
        val horizontalMarginPx = (HORIZONTAL_MARGIN_DP * safeDensity).roundToInt()

        val topCutoutBottom = snapshot.cutoutRects
            .filter { it.topPx <= snapshot.screenHeightPx / 4 }
            .maxOfOrNull { it.bottomPx } ?: 0

        val safeTopPx = max(snapshot.statusBarHeightPx, topCutoutBottom) + clearancePx

        val availableWidthPx = max(0, snapshot.screenWidthPx - horizontalMarginPx * 2)
        val capWidthPx = (MAX_WIDTH_DP * safeDensity).roundToInt()
        val minWidthPx = (MIN_WIDTH_DP * safeDensity).roundToInt()
        val desiredPx = (desiredWidthDp * safeDensity).roundToInt()
        val maxWidthPx = if (availableWidthPx <= minWidthPx) {
            availableWidthPx
        } else {
            desiredPx.coerceIn(minWidthPx, minOf(availableWidthPx, capWidthPx))
        }

        // Center horizontally in portrait; keep clear of side cutouts in landscape.
        val leftCutoutRight = snapshot.cutoutRects
            .filter { it.leftPx <= snapshot.screenWidthPx / 4 && it.bottomPx > snapshot.statusBarHeightPx }
            .maxOfOrNull { it.rightPx } ?: 0
        val rightCutoutLeft = snapshot.cutoutRects
            .filter { it.rightPx >= snapshot.screenWidthPx * 3 / 4 && it.bottomPx > snapshot.statusBarHeightPx }
            .minOfOrNull { it.leftPx } ?: snapshot.screenWidthPx

        val usableLeft = max(horizontalMarginPx, leftCutoutRight + clearancePx)
        val usableRight = minOf(snapshot.screenWidthPx - horizontalMarginPx, rightCutoutLeft - clearancePx)
        val usableCenter = (usableLeft + usableRight) / 2
        val centeredOffsetX = usableCenter - (snapshot.screenWidthPx / 2)

        val strategySummary = buildString {
            append(if (snapshot.isLandscape) "Landscape" else "Portrait")
            append(" • Below ")
            if (topCutoutBottom > snapshot.statusBarHeightPx) {
                append("cutout (${topCutoutBottom}px)")
            } else {
                append("status bar (${snapshot.statusBarHeightPx}px)")
            }
            append(" + ${(EXTRA_CLEARANCE_DP + clampedExtraDp).toInt()}dp clearance")
        }

        return OverlayPlacement(
            xOffsetPx = centeredOffsetX,
            yOffsetPx = safeTopPx,
            maxWidthPx = maxWidthPx,
            strategySummary = strategySummary,
            avoidsCutout = true,
            avoidsStatusIndicators = true
        )
    }
}
