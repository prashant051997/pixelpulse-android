package com.pixelpulse.android.island

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayGeometryReaderTest {

    @Test
    fun mapsAllAndroidSurfaceRotationConstantsToDegrees() {
        assertEquals(0, DisplayGeometryReader.rotationConstantToDegrees(Surface.ROTATION_0))
        assertEquals(90, DisplayGeometryReader.rotationConstantToDegrees(Surface.ROTATION_90))
        assertEquals(180, DisplayGeometryReader.rotationConstantToDegrees(Surface.ROTATION_180))
        assertEquals(270, DisplayGeometryReader.rotationConstantToDegrees(Surface.ROTATION_270))
        assertEquals(0, DisplayGeometryReader.rotationConstantToDegrees(-1))
    }
}
