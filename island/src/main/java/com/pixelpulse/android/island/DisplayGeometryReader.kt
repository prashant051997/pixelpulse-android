package com.pixelpulse.android.island

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import com.pixelpulse.android.core.layout.CutoutRect
import com.pixelpulse.android.core.layout.DisplayGeometrySnapshot

/**
 * Reads runtime display bounds, status bar height, and cutout bounding rects
 * using public Android APIs (never hardcoding Pixel 10 coordinates).
 */
object DisplayGeometryReader {
    fun read(context: Context): DisplayGeometrySnapshot {
        val resources = context.resources
        val density = resources.displayMetrics.density
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val statusBarHeightPx = resources.getIdentifier("status_bar_height", "dimen", "android")
            .takeIf { it > 0 }
            ?.let(resources::getDimensionPixelSize)
            ?: (24f * density).toInt()

        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val bounds = metrics.bounds
            val insets = metrics.windowInsets
            val systemBarsTop = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars()
            ).top.coerceAtLeast(statusBarHeightPx)
            val cutouts = insets.displayCutout?.boundingRects.orEmpty().map { rect ->
                CutoutRect(rect.left, rect.top, rect.right, rect.bottom)
            }
            DisplayGeometrySnapshot(
                screenWidthPx = bounds.width(),
                screenHeightPx = bounds.height(),
                statusBarHeightPx = systemBarsTop,
                density = density,
                cutoutRects = cutouts,
                isLandscape = isLandscape
            )
        } else {
            val dm = resources.displayMetrics
            DisplayGeometrySnapshot(
                screenWidthPx = dm.widthPixels,
                screenHeightPx = dm.heightPixels,
                statusBarHeightPx = statusBarHeightPx,
                density = density,
                cutoutRects = emptyList(),
                isLandscape = isLandscape
            )
        }
    }
}
