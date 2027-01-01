package com.pixelpulse.android.core

import com.pixelpulse.android.core.layout.CutoutApertureSource
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.CutoutCoordinateTransform
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot
import com.pixelpulse.android.core.layout.OverlayIslandMode
import com.pixelpulse.android.core.layout.CameraAlignmentDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 regression tests for coordinate transforms, display rotation,
 * circular idle sizing, horizontal expansion anchoring, and diagnostics output.
 */
class CutoutGeometryTest {

    @Test
    fun windowToScreenTransformFixesObservedPixel10Offset() {
        // Observed physical Pixel 10 diagnostics:
        // Overlay sat at centerX=540 with width=126 -> window origin x=477, y=0.
        // Window-local rootWindowInsets reported [8, 0 - 118, 173].
        val rawWindowLocal = CutoutRect(leftPx = 8, topPx = 0, rightPx = 118, bottomPx = 173)
        val screenRect = CutoutCoordinateTransform.windowToScreen(
            rect = rawWindowLocal,
            windowOriginX = 477,
            windowOriginY = 0
        )

        assertEquals(CutoutRect(485, 0, 595, 173), screenRect)
        assertEquals(540, screenRect.centerXPx)
        assertEquals(110, screenRect.widthPx)
    }

    @Test
    fun tallTopBoundingRectProducesCircularIdleNotElongatedOval() {
        val screenRect = CutoutRect(leftPx = 485, topPx = 0, rightPx = 595, bottomPx = 173)
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 136,
            density = 2.625f,
            cutoutRects = listOf(screenRect),
            rawCutoutRects = listOf(CutoutRect(8, 0, 118, 173)),
            windowOriginXPx = 477,
            windowOriginYPx = 0,
            densityDpi = 420
        )

        val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.IDLE,
            idleMarginDp = 3f
        )

        val aperture = assertNotNullAndReturn(placement.aperture)
        assertEquals(CutoutApertureSource.BOUNDING_RECT_CIRCLE, aperture.source)
        assertEquals(110, aperture.diameterPx)
        assertEquals(540, aperture.centerXPx)
        // Idle shape must be strictly circular (W == H), not 126x189!
        assertEquals(placement.maxWidthPx, placement.heightPx)
        assertTrue(placement.maxWidthPx < 173)
        assertEquals(540, placement.plannedCenterXPx)
        assertEquals("TOP|START", placement.gravityLabel)
        assertEquals(0, placement.appliedStatusBarInsetPx)
    }

    @Test
    fun cutoutPathTakesPrecedenceOverTallBoundingRect() {
        val tallBoundingRect = CutoutRect(leftPx = 485, topPx = 0, rightPx = 595, bottomPx = 173)
        val tightHolePath = CutoutRect(leftPx = 502, topPx = 46, rightPx = 578, bottomPx = 122)
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 136,
            density = 2.625f,
            cutoutRects = listOf(tallBoundingRect),
            cutoutPathRect = tightHolePath
        )

        val aperture = assertNotNullAndReturn(snapshot.detectTopCameraAperture())
        assertEquals(CutoutApertureSource.DISPLAY_CUTOUT_PATH, aperture.source)
        assertEquals(76, aperture.diameterPx)
        assertEquals(540, aperture.centerXPx)
        assertEquals(84, aperture.centerYPx)

        val idle = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = OverlayIslandMode.IDLE,
            idleMarginDp = 2f
        )
        assertEquals(idle.maxWidthPx, idle.heightPx)
        assertEquals(540, idle.plannedCenterXPx)
        assertEquals(84, idle.plannedCenterYPx)
    }

    @Test
    fun expandedPillGrowsHorizontallyFromCameraAnchorWithControlledHeight() {
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 136,
            density = 2.625f,
            cutoutRects = listOf(CutoutRect(485, 0, 595, 173)),
            cutoutPathRect = CutoutRect(502, 46, 578, 122)
        )

        val idle = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(snapshot, OverlayIslandMode.IDLE)
        val active = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(snapshot, OverlayIslandMode.ACTIVE)
        val expanded = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(snapshot, OverlayIslandMode.EXPANDED)

        assertTrue(active.maxWidthPx > idle.maxWidthPx)
        assertTrue(expanded.maxWidthPx > active.maxWidthPx)
        assertEquals(540, idle.plannedCenterXPx)
        assertEquals(540, active.plannedCenterXPx)
        assertEquals(540, expanded.plannedCenterXPx)
        assertTrue("Expanded pill must stay wider than it is tall", expanded.maxWidthPx > expanded.heightPx * 3)
        assertTrue("Corner radius should stay consistent and positive", expanded.cornerRadiusPx > 0f)
    }

    @Test
    fun landscapeEdgeAnchorClampsHorizontallyWithinScreenBounds() {
        val landscapeSnapshot = DisplayGeometrySnapshot(
            screenWidthPx = 2424,
            screenHeightPx = 1080,
            statusBarHeightPx = 72,
            density = 2.625f,
            isLandscape = true,
            displayRotationDegrees = 90,
            cutoutRects = listOf(CutoutRect(40, 40, 120, 120))
        )

        val expanded = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = landscapeSnapshot,
            mode = OverlayIslandMode.EXPANDED
        )

        assertTrue(expanded.xOffsetPx >= 0)
        assertTrue(expanded.xOffsetPx + expanded.maxWidthPx <= landscapeSnapshot.screenWidthPx)
        assertTrue(expanded.yOffsetPx >= 0)
        assertTrue(expanded.yOffsetPx + expanded.heightPx <= landscapeSnapshot.screenHeightPx)
    }

    @Test
    fun rotateFromNaturalHandlesAllSupportedDisplayRotations() {
        val naturalW = 1080
        val naturalH = 2424
        val naturalHole = CutoutRect(leftPx = 500, topPx = 40, rightPx = 580, bottomPx = 120)

        assertEquals(
            naturalHole,
            CutoutCoordinateTransform.rotateFromNatural(naturalHole, 0, naturalW, naturalH)
        )

        val r90 = CutoutCoordinateTransform.rotateFromNatural(naturalHole, 90, naturalW, naturalH)
        assertEquals(80, r90.widthPx)
        assertEquals(80, r90.heightPx)
        assertEquals(40, r90.leftPx)
        assertEquals(500, r90.topPx)

        val r180 = CutoutCoordinateTransform.rotateFromNatural(naturalHole, 180, naturalW, naturalH)
        assertEquals(540, r180.centerXPx)
        assertEquals(naturalH - 80, r180.centerYPx)

        val r270 = CutoutCoordinateTransform.rotateFromNatural(naturalHole, 270, naturalW, naturalH)
        assertEquals(naturalH - 120, r270.leftPx)
        assertEquals(500, r270.topPx)
    }

    @Test
    fun resolveModeActsAsSingleAuthoritativeDecision() {
        assertEquals(OverlayIslandMode.IDLE, CutoutAwareLayoutStrategy.resolveMode(hasActiveEvent = false, isExpanded = false))
        assertEquals(OverlayIslandMode.IDLE, CutoutAwareLayoutStrategy.resolveMode(hasActiveEvent = false, isExpanded = true))
        assertEquals(OverlayIslandMode.ACTIVE, CutoutAwareLayoutStrategy.resolveMode(hasActiveEvent = true, isExpanded = false))
        assertEquals(OverlayIslandMode.EXPANDED, CutoutAwareLayoutStrategy.resolveMode(hasActiveEvent = true, isExpanded = true))
    }

    @Test
    fun diagnosticsPlainTextIncludesRawTransformedOriginsAndApertureSource() {
        val snapshot = DisplayGeometrySnapshot(
            screenWidthPx = 1080,
            screenHeightPx = 2424,
            statusBarHeightPx = 136,
            density = 2.625f,
            cutoutRects = listOf(CutoutRect(485, 0, 595, 173)),
            rawCutoutRects = listOf(CutoutRect(8, 0, 118, 173)),
            cutoutPathRect = CutoutRect(502, 46, 578, 122),
            rawCutoutPathRect = CutoutRect(25, 46, 101, 122),
            windowOriginXPx = 477,
            windowOriginYPx = 0
        )
        val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(snapshot, OverlayIslandMode.IDLE)
        val diag = CameraAlignmentDiagnostics(
            geometry = snapshot,
            cameraRect = placement.cameraRect,
            islandMode = OverlayIslandMode.IDLE,
            overlayAttached = true,
            layoutParamsWidthPx = placement.maxWidthPx,
            layoutParamsHeightPx = placement.heightPx,
            gravityLabel = placement.gravityLabel,
            layoutParamsX = placement.xOffsetPx,
            layoutParamsY = placement.yOffsetPx,
            appliedStatusBarInsetPx = 0,
            cutoutLayoutModeLabel = "LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS",
            fitInsetsTypesLabel = "0 (none)",
            plannedCenterXPx = placement.plannedCenterXPx,
            plannedCenterYPx = placement.plannedCenterYPx,
            measuredRect = CutoutRect(
                placement.xOffsetPx,
                placement.yOffsetPx,
                placement.xOffsetPx + placement.maxWidthPx,
                placement.yOffsetPx + placement.heightPx
            ),
            aperture = placement.aperture,
            overlayWindowOriginXPx = placement.xOffsetPx,
            overlayWindowOriginYPx = placement.yOffsetPx
        )

        val text = diag.formatPlainText()
        assertTrue(text.contains("Raw DisplayCutout.boundingRects"))
        assertTrue(text.contains("Transformed boundingRects (screen space)"))
        assertTrue(text.contains("Raw DisplayCutout.getCutoutPath() bounds"))
        assertTrue(text.contains("Aperture source: DisplayCutout.getCutoutPath() (API 31+)"))
        assertTrue(text.contains("Overlay view origin on screen"))
        assertTrue(text.contains("Idle shape circular (W==H): true"))
        assertTrue(text.contains("Expected camera centre (X, Y): (540, 84) px"))
        assertFalse(text.contains("Delta (overlay centre - camera centre): (dx=477"))
    }

    private fun <T : Any> assertNotNullAndReturn(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
