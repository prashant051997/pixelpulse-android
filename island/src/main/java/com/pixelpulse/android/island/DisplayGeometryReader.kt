package com.pixelpulse.android.island

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.DisplayCutout
import android.view.Surface
import android.view.WindowInsets
import android.view.WindowManager
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot

/**
 * Reads runtime display bounds, density, rotation, status bar inset, and DisplayCutout
 * bounding rects using public Android APIs (never hardcoding Pixel 10 coordinates).
 *
 * Safe for both visual (`Activity` / `WindowContext`) and non-visual (`Application`) contexts:
 * - Always resolves the default display and its rotation via [DisplayManager.getDisplay]
 *   instead of calling `context.display` or `windowManager.defaultDisplay` on a non-visual
 *   `Application` context (which throws `UnsupportedOperationException` on Android 11+ / Pixel 10).
 * - On API 30+, derives a display-associated context via [Context.createDisplayContext]
 *   before querying [WindowManager.getCurrentWindowMetrics] when [context] is non-visual.
 */
object DisplayGeometryReader {

    fun read(
        context: Context,
        overrideWindowInsets: WindowInsets? = null
    ): DisplayGeometrySnapshot {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val defaultDisplay: Display? = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val rotationDegrees = rotationConstantToDegrees(defaultDisplay?.rotation ?: Surface.ROTATION_0)

        val metricsContext: Context = resolveDisplayContext(context, defaultDisplay)
        val resources = metricsContext.resources
        val dm = resources.displayMetrics
        val density = dm.density
        val densityDpi = dm.densityDpi
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val statusBarFallbackPx = resources.getIdentifier("status_bar_height", "dimen", "android")
            .takeIf { it > 0 }
            ?.let(resources::getDimensionPixelSize)
            ?: (24f * density).toInt()

        val windowManager = metricsContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && windowManager != null) {
            val metrics = windowManager.currentWindowMetrics
            val bounds = metrics.bounds
            val insets = overrideWindowInsets ?: metrics.windowInsets
            val statusBarInsetTop = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars()
            ).top
            val cutout: DisplayCutout? = insets.displayCutout
            val cutoutRects = cutout?.boundingRects.orEmpty().map { rect ->
                CutoutRect(rect.left, rect.top, rect.right, rect.bottom)
            }
            DisplayGeometrySnapshot(
                screenWidthPx = bounds.width(),
                screenHeightPx = bounds.height(),
                statusBarHeightPx = statusBarInsetTop.takeIf { it > 0 } ?: statusBarFallbackPx,
                density = density,
                densityDpi = densityDpi,
                displayRotationDegrees = rotationDegrees,
                windowMetricsLeftPx = bounds.left,
                windowMetricsTopPx = bounds.top,
                windowMetricsRightPx = bounds.right,
                windowMetricsBottomPx = bounds.bottom,
                displayCutoutAvailable = cutout != null,
                safeInsetTopPx = cutout?.safeInsetTop ?: 0,
                safeInsetBottomPx = cutout?.safeInsetBottom ?: 0,
                safeInsetLeftPx = cutout?.safeInsetLeft ?: 0,
                safeInsetRightPx = cutout?.safeInsetRight ?: 0,
                statusBarInsetTopPx = statusBarInsetTop,
                cutoutRects = cutoutRects,
                isLandscape = isLandscape,
                coordinateSpace = "FULL_SCREEN_WINDOW_METRICS (fitInsetsTypes=0)"
            )
        } else {
            @Suppress("DEPRECATION")
            val cutout: DisplayCutout? = overrideWindowInsets?.displayCutout
            val cutoutRects = cutout?.boundingRects.orEmpty().map { rect ->
                CutoutRect(rect.left, rect.top, rect.right, rect.bottom)
            }
            DisplayGeometrySnapshot(
                screenWidthPx = dm.widthPixels,
                screenHeightPx = dm.heightPixels,
                statusBarHeightPx = statusBarFallbackPx,
                density = density,
                densityDpi = densityDpi,
                displayRotationDegrees = rotationDegrees,
                windowMetricsLeftPx = 0,
                windowMetricsTopPx = 0,
                windowMetricsRightPx = dm.widthPixels,
                windowMetricsBottomPx = dm.heightPixels,
                displayCutoutAvailable = cutout != null,
                safeInsetTopPx = cutout?.safeInsetTop ?: 0,
                safeInsetBottomPx = cutout?.safeInsetBottom ?: 0,
                safeInsetLeftPx = cutout?.safeInsetLeft ?: 0,
                safeInsetRightPx = cutout?.safeInsetRight ?: 0,
                statusBarInsetTopPx = statusBarFallbackPx,
                cutoutRects = cutoutRects,
                isLandscape = isLandscape,
                coordinateSpace = "DISPLAY_METRICS_API_29 (SHORT_EDGES)"
            )
        }
    }

    internal fun rotationConstantToDegrees(rotation: Int): Int = when (rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    private fun resolveDisplayContext(context: Context, defaultDisplay: Display?): Context {
        if (context is Activity) return context
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context.isUiContext) return context
        return if (defaultDisplay != null) {
            context.createDisplayContext(defaultDisplay)
        } else {
            context
        }
    }
}
