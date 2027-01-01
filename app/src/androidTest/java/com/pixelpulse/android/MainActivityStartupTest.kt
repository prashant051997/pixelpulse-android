package com.pixelpulse.android

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Startup smoke test verifying MainActivity launches cleanly through Hilt DI,
 * ViewModel initialization, DisplayGeometryReader, and initial Home composition.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityStartupTest {

    @Test
    fun mainActivityLaunchesToResumedWithoutCrashing() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.onActivity { activity ->
                assertNotNull(activity.window?.decorView)
            }
        }
    }
}
