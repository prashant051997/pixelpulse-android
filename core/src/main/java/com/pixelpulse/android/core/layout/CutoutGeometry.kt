package com.pixelpulse.android.core.layout

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Axis-aligned pixel rectangle representing a cutout, aperture, or measured view bounds.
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

    fun isValid(): Boolean = widthPx > 0 && heightPx > 0

    fun translate(dx: Int, dy: Int): CutoutRect = CutoutRect(
        leftPx = leftPx + dx,
        topPx = topPx + dy,
        rightPx = rightPx + dx,
        bottomPx = bottomPx + dy
    )

    fun toShortString(): String = "[$leftPx, $topPx - $rightPx, $bottomPx] (${widthPx}x${heightPx}px)"
}

/**
 * Explicit coordinate transforms between window-local inset coordinates,
 * natural display coordinates, and rotated screen coordinates.
 */
object CutoutCoordinateTransform {
    /**
     * Converts a rectangle expressed relative to a window whose top-left sits at
     * ([windowOriginX], [windowOriginY]) into full-screen display coordinates.
     *
     * Fixes the Pixel 10 bug where `overlayView.rootWindowInsets.displayCutout.boundingRects`
     * arrived shifted by `-windowOriginX` (e.g. `[8, 0 - 118, 173]` instead of `[485, 0 - 595, 173]`).
     */
    fun windowToScreen(
        rect: CutoutRect,
        windowOriginX: Int,
        windowOriginY: Int
    ): CutoutRect = rect.translate(dx = windowOriginX, dy = windowOriginY)

    /**
     * Transforms a rectangle defined in natural (0-degree) display coordinates into the
     * rotated display coordinate space (`0`, `90`, `180`, or `270` degrees CCW).
     */
    fun rotateFromNatural(
        rect: CutoutRect,
        rotationDegrees: Int,
        naturalWidthPx: Int,
        naturalHeightPx: Int
    ): CutoutRect = when (((rotationDegrees % 360) + 360) % 360) {
        90 -> CutoutRect(
            leftPx = rect.topPx,
            topPx = naturalWidthPx - rect.rightPx,
            rightPx = rect.bottomPx,
            bottomPx = naturalWidthPx - rect.leftPx
        )

        180 -> CutoutRect(
            leftPx = naturalWidthPx - rect.rightPx,
            topPx = naturalHeightPx - rect.bottomPx,
            rightPx = naturalWidthPx - rect.leftPx,
            bottomPx = naturalHeightPx - rect.topPx
        )

        270 -> CutoutRect(
            leftPx = naturalHeightPx - rect.bottomPx,
            topPx = rect.leftPx,
            rightPx = naturalHeightPx - rect.topPx,
            bottomPx = rect.rightPx
        )

        else -> rect
    }
}

enum class CutoutApertureSource(val label: String) {
    DISPLAY_CUTOUT_PATH("DisplayCutout.getCutoutPath() (API 31+)"),
    BOUNDING_RECT_CIRCLE("DisplayCutout.boundingRects (circular estimate)"),
    FALLBACK_NO_CUTOUT("No top cutout detected (status-bar fallback)")
}

/**
 * Estimated physical camera aperture (circular unless an explicit tight path says otherwise).
 */
data class CameraAperture(
    val rect: CutoutRect,
    val diameterPx: Int,
    val centerXPx: Int,
    val centerYPx: Int,
    val source: CutoutApertureSource,
    val rawBoundingRect: CutoutRect? = null
)

/**
 * Pure geometric snapshot of the display and system safe zones.
 *
 * [cutoutRects] and [cutoutPathRect] are ALWAYS normalized into full-screen display
 * coordinates (`origin = (0, 0)`). [rawCutoutRects] and [rawCutoutPathRect] preserve
 * the original pre-transform values for diagnostics.
 */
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
    val coordinateSpace: String = "FULL_SCREEN_WINDOW_METRICS",
    val windowOriginXPx: Int = 0,
    val windowOriginYPx: Int = 0,
    val rawCutoutRects: List<CutoutRect> = cutoutRects,
    val cutoutPathRect: CutoutRect? = null,
    val rawCutoutPathRect: CutoutRect? = cutoutPathRect,
    val insetsSourceLabel: String = "WindowManager.currentWindowMetrics"
) {
    /**
     * Selects the primary front-camera cutout bounding rect on the top edge
     * (closest to horizontal center) in screen coordinates.
     */
    fun detectTopCameraRect(): CutoutRect? {
        val topCandidates = cutoutRects.filter {
            it.isValid() && it.topPx <= screenHeightPx / 4
        }
        if (topCandidates.isEmpty()) return null
        val screenCenterX = screenWidthPx / 2
        return topCandidates.minByOrNull { abs(it.centerXPx - screenCenterX) }
    }

    /**
     * Estimates the actual circular physical camera aperture without blindly treating
     * a tall top-edge `boundingRectTop` strip (e.g. `[485, 0 - 595, 173]`) as the lens height.
     */
    fun detectTopCameraAperture(): CameraAperture? {
        val topRect = detectTopCameraRect()
        val path = cutoutPathRect?.takeIf { it.isValid() && it.topPx <= screenHeightPx / 4 }

        if (path != null) {
            val w = path.widthPx
            val h = path.heightPx
            val ratio = max(w, h).toFloat() / min(w, h).coerceAtLeast(1).toFloat()
            val isHoleContour = path.topPx > 0 || ratio <= 1.25f
            if (isHoleContour) {
                val diameter = max(w, h)
                val cx = path.centerXPx
                val cy = path.centerYPx
                return CameraAperture(
                    rect = path,
                    diameterPx = diameter,
                    centerXPx = cx,
                    centerYPx = cy,
                    source = CutoutApertureSource.DISPLAY_CUTOUT_PATH,
                    rawBoundingRect = topRect
                )
            }
            // Path is tethered to top=0; fall back to circular estimate using smaller dimension.
            val diameter = min(w, h)
            val cx = path.centerXPx
            val cy = ((path.centerYPx + (path.bottomPx - diameter / 2)) / 2)
                .coerceIn(diameter / 2, max(diameter / 2, path.bottomPx - diameter / 2))
            val half = diameter / 2
            return CameraAperture(
                rect = CutoutRect(cx - half, cy - half, cx + half, cy + half),
                diameterPx = diameter,
                centerXPx = cx,
                centerYPx = cy,
                source = CutoutApertureSource.DISPLAY_CUTOUT_PATH,
                rawBoundingRect = topRect
            )
        }

        if (topRect == null) return null

        val w = topRect.widthPx
        val h = topRect.heightPx
        val isTallTopStrip = topRect.topPx == 0 && h > w
        val diameter = if (isTallTopStrip) min(w, h) else max(w, h)
        val cx = topRect.centerXPx
        val cy = if (isTallTopStrip) {
            // Top-edge boundingRectTop extends to y=0 above the bezel. Place the circular
            // aperture between the strip midpoint and bottom-anchored lens position so it
            // avoids riding the bezel or stretching into a tall oval.
            ((topRect.centerYPx + (topRect.bottomPx - diameter / 2)) / 2)
                .coerceIn(diameter / 2, max(diameter / 2, topRect.bottomPx - diameter / 2))
        } else {
            topRect.centerYPx
        }
        val half = diameter / 2
        return CameraAperture(
            rect = CutoutRect(cx - half, cy - half, cx + half, cy + half),
            diameterPx = diameter,
            centerXPx = cx,
            centerYPx = cy,
            source = CutoutApertureSource.BOUNDING_RECT_CIRCLE,
            rawBoundingRect = topRect
        )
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
    val plannedCenterYPx: Int = yOffsetPx + heightPx / 2,
    val aperture: CameraAperture? = null,
    val cornerRadiusPx: Float = heightPx / 2f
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
    val windowInsetsSource: String = "WindowManager.currentWindowMetrics",
    val aperture: CameraAperture? = null,
    val overlayWindowOriginXPx: Int = 0,
    val overlayWindowOriginYPx: Int = 0
) {
    fun formatPlainText(): String = buildString {
        val activeCenterX = measuredRect?.centerXPx ?: plannedCenterXPx
        val activeCenterY = measuredRect?.centerYPx ?: plannedCenterYPx
        val camCenterX = aperture?.centerXPx ?: cameraRect?.centerXPx
        val camCenterY = aperture?.centerYPx ?: cameraRect?.centerYPx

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
        appendLine("- Coordinate origin (display space): (0, 0) px")
        appendLine("- Source window origin on screen: (${geometry.windowOriginXPx}, ${geometry.windowOriginYPx}) px")
        appendLine("- Overlay view origin on screen: ($overlayWindowOriginXPx, $overlayWindowOriginYPx) px")
        appendLine()
        appendLine("CUTOUT")
        appendLine("- Insets source: $windowInsetsSource")
        appendLine("- DisplayCutout available: ${geometry.displayCutoutAvailable}")
        appendLine(
            "- Raw DisplayCutout.boundingRects: " +
                if (geometry.rawCutoutRects.isEmpty()) "[]"
                else geometry.rawCutoutRects.joinToString(prefix = "[", postfix = "]") { it.toShortString() }
        )
        appendLine(
            "- Transformed boundingRects (screen space): " +
                if (geometry.cutoutRects.isEmpty()) "[]"
                else geometry.cutoutRects.joinToString(prefix = "[", postfix = "]") { it.toShortString() }
        )
        appendLine("- Raw DisplayCutout.getCutoutPath() bounds: ${geometry.rawCutoutPathRect?.toShortString() ?: "unavailable"}")
        appendLine("- Transformed path bounds (screen space): ${geometry.cutoutPathRect?.toShortString() ?: "unavailable"}")
        appendLine("- safeInsetTop: ${geometry.safeInsetTopPx} px")
        appendLine("- statusBarInsetTop: ${geometry.statusBarInsetTopPx} px")
        appendLine("- Aperture source: ${aperture?.source?.label ?: CutoutApertureSource.FALLBACK_NO_CUTOUT.label}")
        appendLine("- Camera bounding rect: ${cameraRect?.toShortString() ?: "none detected"}")
        appendLine("- Estimated circular aperture: ${aperture?.rect?.toShortString() ?: "none detected"}")
        if (camCenterX != null && camCenterY != null) {
            appendLine("- Expected camera centre (X, Y): ($camCenterX, $camCenterY) px")
            appendLine("- Estimated aperture diameter: ${aperture?.diameterPx ?: cameraRect?.widthPx ?: 0} px")
        } else {
            appendLine("- Expected camera centre (X, Y): unavailable")
            appendLine("- Estimated aperture diameter: unavailable")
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
        appendLine("- Idle shape circular (W==H): ${islandMode != OverlayIslandMode.IDLE || layoutParamsWidthPx == layoutParamsHeightPx}")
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
 * Authoritative geometry & mode strategy shared across `:island` and `:app`.
 *
 * Invariants:
 * - Full-screen `(0, 0)` coordinates with `Gravity.TOP | Gravity.START`,
 *   `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` (API 30+), and `fitInsetsTypes = 0`.
 * - ZERO duplicate status-bar inset applied to `yOffsetPx`.
 * - [OverlayIslandMode.IDLE] is ALWAYS a compact circle (`width == height`) centered on
 *   the estimated physical camera aperture (never a tall vertical oval).
 * - [OverlayIslandMode.ACTIVE] and [OverlayIslandMode.EXPANDED] expand horizontally
 *   from the same camera anchor with controlled height and edge clamping.
 */
object CutoutAwareLayoutStrategy {
    private const val EXTRA_CLEARANCE_DP = 8f
    private const val DEFAULT_IDLE_MARGIN_DP = 3f
    private const val HORIZONTAL_MARGIN_DP = 16f
    private const val MAX_WIDTH_DP = 360f
    private const val MIN_WIDTH_DP = 180f
    private const val ACTIVE_MIN_HEIGHT_DP = 38f
    private const val EXPANDED_DEFAULT_HEIGHT_DP = 78f
    private const val EXPANDED_CORNER_RADIUS_DP = 28f

    /**
     * Single authoritative mode resolver shared by `OverlayController` and ViewModel/UI.
     */
    fun resolveMode(hasActiveEvent: Boolean, isExpanded: Boolean): OverlayIslandMode = when {
        !hasActiveEvent -> OverlayIslandMode.IDLE
        isExpanded -> OverlayIslandMode.EXPANDED
        else -> OverlayIslandMode.ACTIVE
    }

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
            isIdleMode = false,
            aperture = snapshot.detectTopCameraAperture()
        )
    }

    /**
     * Full-screen camera-anchored placement for `Gravity.TOP | Gravity.START` with
     * `layoutInDisplayCutoutMode = ALWAYS` (API 30+) and `fitInsetsTypes = 0`.
     */
    fun computeCameraAnchoredPlacement(
        snapshot: DisplayGeometrySnapshot,
        mode: OverlayIslandMode,
        activeWidthDp: Float = 248f,
        extraTopSpacingDp: Float = 0f,
        idleMarginDp: Float = DEFAULT_IDLE_MARGIN_DP,
        expandedHeightDp: Float = EXPANDED_DEFAULT_HEIGHT_DP,
        compactNotificationIconOnly: Boolean = false,
        compactMediaCutoutPair: Boolean = false
    ): OverlayPlacement {
        val safeDensity = snapshot.density.coerceAtLeast(1f)
        val extraOffsetPx = (extraTopSpacingDp.coerceIn(0f, 32f) * safeDensity).roundToInt()
        val marginPx = (idleMarginDp.coerceIn(0f, 12f) * safeDensity).roundToInt()
        val horizontalMarginPx = (HORIZONTAL_MARGIN_DP * safeDensity).roundToInt()

        val aperture = snapshot.detectTopCameraAperture()
        val cameraRect = snapshot.detectTopCameraRect()
        val fallbackCameraDiameter = (28f * safeDensity).roundToInt()

        val anchorCenterX = aperture?.centerXPx ?: (snapshot.screenWidthPx / 2)
        val anchorCenterY = aperture?.centerYPx ?: (snapshot.statusBarHeightPx / 2)
        val apertureDiameterPx = aperture?.diameterPx ?: fallbackCameraDiameter

        // Always strictly circular in IDLE: width == height == aperture diameter + 2 * margin.
        val ringDiameterPx = (apertureDiameterPx + marginPx * 2)
            .coerceIn(1, max(1, min(snapshot.screenWidthPx, snapshot.screenHeightPx)))

        val overlayWidthPx: Int
        val overlayHeightPx: Int
        val xPx: Int
        val yPx: Int
        val cornerRadiusPx: Float

        val maxHorizontalAllowed = max(ringDiameterPx, snapshot.screenWidthPx - horizontalMarginPx * 2)
        val safeMinX = horizontalMarginPx.coerceAtMost(max(0, snapshot.screenWidthPx - ringDiameterPx))

        when (mode) {
            OverlayIslandMode.IDLE -> {
                overlayWidthPx = ringDiameterPx
                overlayHeightPx = ringDiameterPx
                xPx = (anchorCenterX - overlayWidthPx / 2)
                    .coerceIn(0, max(0, snapshot.screenWidthPx - overlayWidthPx))
                yPx = (anchorCenterY - overlayHeightPx / 2 + extraOffsetPx)
                    .coerceIn(0, max(0, snapshot.screenHeightPx - overlayHeightPx))
                cornerRadiusPx = overlayWidthPx / 2f
            }

            OverlayIslandMode.ACTIVE -> {
                if (compactMediaCutoutPair) {
                    // Compact media island: [thumbnail LEFT] [unobstructed camera CENTER] [app icon RIGHT].
                    // No song title, no artist, no waveform, no progress bar, no oversized pill.
                    val slotPx = (24f * safeDensity).roundToInt()
                    val innerGapPx = (8f * safeDensity).roundToInt()
                    val edgePadPx = (6f * safeDensity).roundToInt()
                    val sideWingPx = slotPx + innerGapPx + edgePadPx
                    overlayWidthPx = (ringDiameterPx + sideWingPx * 2)
                        .coerceIn(ringDiameterPx, maxHorizontalAllowed)
                    overlayHeightPx = ringDiameterPx
                    val clampedMinX = safeMinX.coerceAtMost(max(0, snapshot.screenWidthPx - overlayWidthPx))
                    val clampedMaxX = max(clampedMinX, snapshot.screenWidthPx - horizontalMarginPx - overlayWidthPx)
                    // Center symmetrically on the physical camera aperture so it never gets covered.
                    xPx = (anchorCenterX - overlayWidthPx / 2).coerceIn(clampedMinX, clampedMaxX)
                    yPx = (anchorCenterY - ringDiameterPx / 2 + extraOffsetPx)
                        .coerceIn(0, max(0, snapshot.screenHeightPx - overlayHeightPx))
                    cornerRadiusPx = overlayHeightPx / 2f
                } else if (compactNotificationIconOnly) {
                    // Compact notification pill: camera space + ONE small app icon, zero text.
                    val iconSlotPx = (24f * safeDensity).roundToInt()
                    val padPx = (10f * safeDensity).roundToInt()
                    overlayWidthPx = (ringDiameterPx + iconSlotPx + padPx)
                        .coerceIn(ringDiameterPx, maxHorizontalAllowed)
                    overlayHeightPx = ringDiameterPx
                    val clampedMinX = safeMinX.coerceAtMost(max(0, snapshot.screenWidthPx - overlayWidthPx))
                    val clampedMaxX = max(clampedMinX, snapshot.screenWidthPx - horizontalMarginPx - overlayWidthPx)
                    // Keep camera inside the left side of the pill while icon sits neatly beside it.
                    xPx = (anchorCenterX - ringDiameterPx / 2).coerceIn(clampedMinX, clampedMaxX)
                    yPx = (anchorCenterY - ringDiameterPx / 2 + extraOffsetPx)
                        .coerceIn(0, max(0, snapshot.screenHeightPx - overlayHeightPx))
                    cornerRadiusPx = overlayHeightPx / 2f
                } else {
                    val targetWidthPx = (activeWidthDp * safeDensity).roundToInt()
                    overlayWidthPx = targetWidthPx.coerceIn(
                        ringDiameterPx,
                        minOf(maxHorizontalAllowed, (MAX_WIDTH_DP * safeDensity).roundToInt())
                    )
                    overlayHeightPx = max(ringDiameterPx, (ACTIVE_MIN_HEIGHT_DP * safeDensity).roundToInt())
                    val clampedMinX = safeMinX.coerceAtMost(max(0, snapshot.screenWidthPx - overlayWidthPx))
                    val clampedMaxX = max(clampedMinX, snapshot.screenWidthPx - horizontalMarginPx - overlayWidthPx)
                    xPx = (anchorCenterX - overlayWidthPx / 2).coerceIn(clampedMinX, clampedMaxX)
                    yPx = (anchorCenterY - ringDiameterPx / 2 + extraOffsetPx)
                        .coerceIn(0, max(0, snapshot.screenHeightPx - overlayHeightPx))
                    cornerRadiusPx = overlayHeightPx / 2f
                }
            }

            OverlayIslandMode.EXPANDED -> {
                overlayWidthPx = minOf(maxHorizontalAllowed, (MAX_WIDTH_DP * safeDensity).roundToInt())
                    .coerceAtLeast(ringDiameterPx)
                val controlledExpandedHeight = (expandedHeightDp.coerceIn(56f, 128f) * safeDensity).roundToInt()
                val activeHeightPx = max(ringDiameterPx, (ACTIVE_MIN_HEIGHT_DP * safeDensity).roundToInt())
                overlayHeightPx = max(activeHeightPx, controlledExpandedHeight)
                val clampedMinX = safeMinX.coerceAtMost(max(0, snapshot.screenWidthPx - overlayWidthPx))
                val clampedMaxX = max(clampedMinX, snapshot.screenWidthPx - horizontalMarginPx - overlayWidthPx)
                xPx = (anchorCenterX - overlayWidthPx / 2).coerceIn(clampedMinX, clampedMaxX)
                yPx = (anchorCenterY - ringDiameterPx / 2 + extraOffsetPx)
                    .coerceIn(0, max(0, snapshot.screenHeightPx - overlayHeightPx))
                cornerRadiusPx = minOf(overlayHeightPx / 2f, EXPANDED_CORNER_RADIUS_DP * safeDensity)
            }
        }

        val plannedCenterX = xPx + overlayWidthPx / 2
        val plannedCenterY = yPx + overlayHeightPx / 2

        val summary = buildString {
            append(mode.label)
            append(" • ")
            if (aperture != null) {
                append("Camera ($anchorCenterX, $anchorCenterY)px")
            } else {
                append("Fallback status-bar center")
            }
            append(" • TOP|START • 0 inset")
        }

        return OverlayPlacement(
            xOffsetPx = xPx,
            yOffsetPx = yPx,
            maxWidthPx = overlayWidthPx,
            heightPx = overlayHeightPx,
            strategySummary = summary,
            avoidsCutout = aperture == null,
            avoidsStatusIndicators = true,
            gravityLabel = "TOP|START",
            appliedStatusBarInsetPx = 0,
            cameraRect = cameraRect,
            isIdleMode = mode == OverlayIslandMode.IDLE,
            plannedCenterXPx = plannedCenterX,
            plannedCenterYPx = plannedCenterY,
            aperture = aperture,
            cornerRadiusPx = cornerRadiusPx
        )
    }
}
