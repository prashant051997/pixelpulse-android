package com.pixelpulse.android.core.layout

import kotlin.math.abs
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
    val centerYPx: Int get() = topPx + heightPx / 2

    fun toShortString(): String = "[$leftPx, $topPx - $rightPx, $bottomPx] (${widthPx}x${heightPx}px)"
}

data class DisplayGeometrySnapshot(
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val statusBarHeightPx: Int,
    val density: Float,
    val cutoutRects: List<CutoutRect> = emptyList(),
    val isLandscape: Boolean = false,
    val densityDpi: Int = (density * 160f).roundToInt(),
    val displayRotationDegrees: Int = 0,
    val windowMetricsLeftPx: Int = 0,
    val windowMetricsTopPx: Int = 0,
    val windowMetricsRightPx: Int = screenWidthPx,
    val windowMetricsBottomPx: Int = screenHeightPx,
    val displayCutoutAvailable: Boolean = cutoutRects.isNotEmpty(),
    val safeInsetTopPx: Int = cutoutRects.filter { it.topPx <= screenHeightPx / 4 }.maxOfOrNull { it.bottomPx } ?: 0,
    val safeInsetBottomPx: Int = 0,
    val safeInsetLeftPx: Int = 0,
    val safeInsetRightPx: Int = 0,
    val statusBarInsetTopPx: Int = statusBarHeightPx,
    val coordinateSpace: String = "FULL_SCREEN_WINDOW_METRICS"
) {
    /**
     * Selects the primary front-camera cutout on the top edge (closest to horizontal center).
     */
    fun detectTopCameraRect(): CutoutRect? {
        val topCandidates = cutoutRects.filter {
            it.widthPx > 0 && it.heightPx > 0 && it.topPx <= screenHeightPx / 4
        }
        if (topCandidates.isEmpty()) return null
        val screenCenterX = screenWidthPx / 2
        return topCandidates.minByOrNull { abs(it.centerXPx - screenCenterX) }
    }
}

data class OverlayPlacement(
    val xOffsetPx: Int,
    val yOffsetPx: Int,
    val maxWidthPx: Int,
    val strategySummary: String,
    val avoidsCutout: Boolean,
    val avoidsStatusIndicators: Boolean,
    val heightPx: Int = 0,
    val gravityLabel: String = "TOP|START",
    val appliedStatusBarInsetPx: Int = 0,
    val cameraRect: CutoutRect? = null,
    val isIdleMode: Boolean = true,
    val plannedCenterXPx: Int = xOffsetPx + maxWidthPx / 2,
    val plannedCenterYPx: Int = yOffsetPx + heightPx / 2
)

enum class OverlayIslandMode(val label: String) {
    IDLE("IDLE"),
    ACTIVE("ACTIVE"),
    EXPANDED("EXPANDED")
}

data class CameraAlignmentDiagnostics(
    val geometry: DisplayGeometrySnapshot,
    val cameraRect: CutoutRect?,
    val islandMode: OverlayIslandMode,
    val overlayAttached: Boolean,
    val layoutParamsWidthPx: Int,
    val layoutParamsHeightPx: Int,
    val gravityLabel: String,
    val layoutParamsX: Int,
    val layoutParamsY: Int,
    val appliedStatusBarInsetPx: Int,
    val cutoutLayoutModeLabel: String,
    val fitInsetsTypesLabel: String,
    val plannedCenterXPx: Int,
    val plannedCenterYPx: Int,
    val measuredRect: CutoutRect? = null,
    val windowInsetsSource: String = "WindowManager.currentWindowMetrics"
) {
    fun formatPlainText(): String = buildString {
        val activeCenterX = measuredRect?.centerXPx ?: plannedCenterXPx
        val activeCenterY = measuredRect?.centerYPx ?: plannedCenterYPx
        val camCenterX = cameraRect?.centerXPx
        val camCenterY = cameraRect?.centerYPx

        appendLine("PixelPulse Camera Alignment Diagnostics")
        appendLine("=======================================")
        appendLine("DISPLAY")
        appendLine("- Screen width x height: ${geometry.screenWidthPx} x ${geometry.screenHeightPx} px")
        appendLine("- Density: ${geometry.density} (densityDpi: ${geometry.densityDpi} dpi)")
        appendLine("- Display rotation: ${geometry.displayRotationDegrees} deg")
        appendLine(
            "- WindowMetrics bounds: [${geometry.windowMetricsLeftPx}, ${geometry.windowMetricsTopPx} - " +
                "${geometry.windowMetricsRightPx}, ${geometry.windowMetricsBottomPx}] " +
                "(${geometry.windowMetricsRightPx - geometry.windowMetricsLeftPx}x" +
                "${geometry.windowMetricsBottomPx - geometry.windowMetricsTopPx} px)"
        )
        appendLine()
        appendLine("CUTOUT")
        appendLine("- Insets source: $windowInsetsSource")
        appendLine("- DisplayCutout available: ${geometry.displayCutoutAvailable}")
        appendLine(
            "- DisplayCutout.boundingRects: " +
                if (geometry.cutoutRects.isEmpty()) "[]"
                else geometry.cutoutRects.joinToString(prefix = "[", postfix = "]") { it.toShortString() }
        )
        appendLine("- safeInsetTop: ${geometry.safeInsetTopPx} px")
        appendLine("- statusBarInsetTop: ${geometry.statusBarInsetTopPx} px")
        appendLine("- Camera bounding rect: ${cameraRect?.toShortString() ?: "none detected"}")
        if (camCenterX != null && camCenterY != null && cameraRect != null) {
            appendLine("- Camera centre (X, Y): ($camCenterX, $camCenterY) px")
            appendLine("- Camera width x height: ${cameraRect.widthPx} x ${cameraRect.heightPx} px")
        } else {
            appendLine("- Camera centre (X, Y): unavailable")
            appendLine("- Camera width x height: unavailable")
        }
        appendLine()
        appendLine("OVERLAY")
        appendLine("- Island mode: ${islandMode.label}")
        appendLine("- Overlay attached: $overlayAttached")
        appendLine("- Coordinate space: ${geometry.coordinateSpace}")
        appendLine("- layoutInDisplayCutoutMode: $cutoutLayoutModeLabel")
        appendLine("- fitInsetsTypes: $fitInsetsTypesLabel")
        appendLine("- Duplicate status bar inset prevented: ${appliedStatusBarInsetPx == 0}")
        appendLine("- LayoutParams width x height: $layoutParamsWidthPx x $layoutParamsHeightPx px")
        appendLine("- Gravity: $gravityLabel")
        appendLine("- LayoutParams (x, y): ($layoutParamsX, $layoutParamsY) px")
        appendLine("- Applied status bar inset: $appliedStatusBarInsetPx px")
        appendLine("- Planned overlay centre (X, Y): ($plannedCenterXPx, $plannedCenterYPx) px")
        appendLine("- Measured on-screen view rect: ${measuredRect?.toShortString() ?: "detached / pending layout"}")
        appendLine(
            "- Measured overlay centre (X, Y): " +
                if (measuredRect != null) "(${measuredRect.centerXPx}, ${measuredRect.centerYPx}) px"
                else "detached / pending layout"
        )
        if (camCenterX != null && camCenterY != null) {
            val dx = activeCenterX - camCenterX
            val dy = activeCenterY - camCenterY
            appendLine("- Delta (overlay centre - camera centre): (dx=$dx, dy=$dy) px")
            if (measuredRect != null) {
                val shiftX = measuredRect.centerXPx - plannedCenterXPx
                val shiftY = measuredRect.centerYPx - plannedCenterYPx
                appendLine("- OS inset shift (measured - planned): (dx=$shiftX, dy=$shiftY) px")
            }
        } else {
            appendLine("- Delta (overlay centre - camera centre): unavailable (no cutout detected)")
        }
    }.trimEnd()
}

/**
 * Computes overlay placements from live runtime DisplayMetrics / WindowMetrics / DisplayCutout.
 *
 * Root-cause fix for Pixel 10 vertical offset:
 * Previously, `computePlacement()` added `max(statusBarHeightPx, topCutoutBottom) + 8dp`
 * on top of a WindowManager overlay that lacked `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`
 * and `fitInsetsTypes = 0` — causing a double inset pushing the island far below the camera.
 *
 * [computeCameraAnchoredPlacement] now uses full-screen `(0, 0)` coordinates with ZERO
 * duplicate status-bar inset so the idle ring wraps the exact detected camera hole and
 * active/expanded states expand smoothly from that same camera anchor.
 */
object CutoutAwareLayoutStrategy {
    private const val EXTRA_CLEARANCE_DP = 8f
    private const val IDLE_RING_TOTAL_CLEARANCE_DP = 6f
    private const val HORIZONTAL_MARGIN_DP = 16f
    private const val MAX_WIDTH_DP = 360f
    private const val MIN_WIDTH_DP = 180f

    /**
     * Legacy below-cutout placement kept for non-camera-anchored layout calculations and tests.
     */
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
            avoidsStatusIndicators = true,
            gravityLabel = "TOP|CENTER_HORIZONTAL",
            appliedStatusBarInsetPx = max(snapshot.statusBarHeightPx, topCutoutBottom),
            cameraRect = snapshot.detectTopCameraRect(),
            isIdleMode = false
        )
    }

    /**
     * Full-screen camera-anchored placement for `Gravity.TOP | Gravity.START` with
     * `layoutInDisplayCutoutMode = ALWAYS` (API 30+) and `fitInsetsTypes = 0`.
     *
     * Never adds status bar inset to `yOffsetPx` (no double inset).
     * - [OverlayIslandMode.IDLE]: wraps the detected camera diameter with minimal clearance.
     * - [OverlayIslandMode.ACTIVE] / [OverlayIslandMode.EXPANDED]: expands from the same camera anchor.
     */
    fun computeCameraAnchoredPlacement(
        snapshot: DisplayGeometrySnapshot,
        mode: OverlayIslandMode,
        activeWidthDp: Float = 228f,
        extraTopSpacingDp: Float = 0f
    ): OverlayPlacement {
        val safeDensity = snapshot.density.coerceAtLeast(1f)
        val extraOffsetPx = (extraTopSpacingDp.coerceIn(0f, 32f) * safeDensity).roundToInt()
        val cameraRect = snapshot.detectTopCameraRect()
        val ringClearancePx = (IDLE_RING_TOTAL_CLEARANCE_DP * safeDensity).roundToInt()
        val horizontalMarginPx = (HORIZONTAL_MARGIN_DP * safeDensity).roundToInt()

        val anchorCenterX = cameraRect?.centerXPx ?: (snapshot.screenWidthPx / 2)
        val fallbackCameraDiameter = (28f * safeDensity).roundToInt()
        val cameraWidth = cameraRect?.widthPx ?: fallbackCameraDiameter
        val cameraHeight = cameraRect?.heightPx ?: fallbackCameraDiameter
        val anchorCenterY = cameraRect?.centerYPx ?: (snapshot.statusBarHeightPx / 2)

        val ringWidthPx = cameraWidth + ringClearancePx
        val ringHeightPx = cameraHeight + ringClearancePx

        val overlayWidthPx: Int
        val overlayHeightPx: Int
        val xPx: Int
        val yPx: Int

        when (mode) {
            OverlayIslandMode.IDLE -> {
                overlayWidthPx = ringWidthPx
                overlayHeightPx = ringHeightPx
                xPx = (anchorCenterX - overlayWidthPx / 2).coerceIn(0, max(0, snapshot.screenWidthPx - overlayWidthPx))
                yPx = max(0, anchorCenterY - overlayHeightPx / 2 + extraOffsetPx)
            }

            OverlayIslandMode.ACTIVE -> {
                val maxAllowed = max(ringWidthPx, snapshot.screenWidthPx - horizontalMarginPx * 2)
                overlayWidthPx = (activeWidthDp * safeDensity).roundToInt().coerceIn(ringWidthPx, minOf(maxAllowed, (MAX_WIDTH_DP * safeDensity).roundToInt()))
                overlayHeightPx = max(ringHeightPx, (36f * safeDensity).roundToInt())
                xPx = (anchorCenterX - overlayWidthPx / 2).coerceIn(
                    horizontalMarginPx.coerceAtMost(max(0, snapshot.screenWidthPx - overlayWidthPx)),
                    max(0, snapshot.screenWidthPx - horizontalMarginPx - overlayWidthPx)
                )
                yPx = max(0, anchorCenterY - ringHeightPx / 2 + extraOffsetPx)
            }

            OverlayIslandMode.EXPANDED -> {
                val maxAllowed = max(ringWidthPx, snapshot.screenWidthPx - horizontalMarginPx * 2)
                overlayWidthPx = minOf(maxAllowed, (MAX_WIDTH_DP * safeDensity).roundToInt())
                overlayHeightPx = max(ringHeightPx, (76f * safeDensity).roundToInt())
                xPx = (anchorCenterX - overlayWidthPx / 2).coerceIn(
                    horizontalMarginPx.coerceAtMost(max(0, snapshot.screenWidthPx - overlayWidthPx)),
                    max(0, snapshot.screenWidthPx - horizontalMarginPx - overlayWidthPx)
                )
                yPx = max(0, anchorCenterY - ringHeightPx / 2 + extraOffsetPx)
            }
        }

        val plannedCenterX = xPx + overlayWidthPx / 2
        val plannedCenterY = yPx + overlayHeightPx / 2

        val summary = buildString {
            append(mode.label)
            append(" • ")
            if (cameraRect != null) {
                append("Camera anchor (${cameraRect.centerXPx}, ${cameraRect.centerYPx})px")
            } else {
                append("Fallback status-bar center (no cutout)")
            }
            append(" • TOP|START • 0 inset")
        }

        return OverlayPlacement(
            xOffsetPx = xPx,
            yOffsetPx = yPx,
            maxWidthPx = overlayWidthPx,
            heightPx = overlayHeightPx,
            strategySummary = summary,
            avoidsCutout = cameraRect == null,
            avoidsStatusIndicators = true,
            gravityLabel = "TOP|START",
            appliedStatusBarInsetPx = 0,
            cameraRect = cameraRect,
            isIdleMode = mode == OverlayIslandMode.IDLE,
            plannedCenterXPx = plannedCenterX,
            plannedCenterYPx = plannedCenterY
        )
    }
}
