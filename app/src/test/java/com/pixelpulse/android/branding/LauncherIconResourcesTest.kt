package com.pixelpulse.android.branding

import android.app.Application
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.pixelpulse.android.R
import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.core.registry.FeatureRegistry
import com.pixelpulse.android.core.registry.FeatureStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies Phase 1 custom launcher icon resources (adaptive + round + monochrome)
 * and honest FeatureRegistry defaults.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LauncherIconResourcesTest {

    @Test
    fun adaptiveLauncherIconsResolveWithAllLayers() {
        val context = ApplicationProvider.getApplicationContext<Application>()

        val standard = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
        assertNotNull("ic_launcher must resolve", standard)
        assertTrue("ic_launcher should be an AdaptiveIconDrawable on API 26+", standard is AdaptiveIconDrawable)
        val adaptiveStandard = standard as AdaptiveIconDrawable
        assertNotNull("ic_launcher foreground layer must exist", adaptiveStandard.foreground)
        assertNotNull("ic_launcher background layer must exist", adaptiveStandard.background)
        assertNotNull("ic_launcher monochrome layer must exist", adaptiveStandard.monochrome)

        val round = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)
        assertNotNull("ic_launcher_round must resolve", round)
        assertTrue("ic_launcher_round should be an AdaptiveIconDrawable on API 26+", round is AdaptiveIconDrawable)
        val adaptiveRound = round as AdaptiveIconDrawable
        assertNotNull("ic_launcher_round foreground layer must exist", adaptiveRound.foreground)
        assertNotNull("ic_launcher_round background layer must exist", adaptiveRound.background)
        assertNotNull("ic_launcher_round monochrome layer must exist", adaptiveRound.monochrome)
    }

    @Test
    fun manifestUsesCustomLauncherAndRoundIconResources() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val appInfo = context.applicationInfo
        assertEquals(R.mipmap.ic_launcher, appInfo.icon)
        // ApplicationInfo.roundIcon is @hide in Android SDK; verify the round resource itself exists cleanly.
        assertTrue(
            context.resources.getResourceName(R.mipmap.ic_launcher_round).endsWith(":mipmap/ic_launcher_round")
        )
    }

    @Test
    fun featureRegistryKeepsTruthfulStatusesAndPrivacySafeDefaults() {
        val notifications = FeatureRegistry.get(FeatureId.NOTIFICATIONS)
        assertFalse("Notifications must default to disabled", notifications.defaultEnabled)
        assertTrue("Notifications must be marked privacy-sensitive", notifications.privacySensitive)
        assertEquals(
            "Implemented notifications must be backed by :island",
            ":island",
            notifications.gradleModule
        )
        assertEquals(
            "Implemented notifications now have ACTIVE status while defaulting OFF",
            FeatureStatus.ACTIVE,
            notifications.status
        )

        val pulseShelf = FeatureRegistry.get(FeatureId.PULSE_SHELF)
        assertEquals(FeatureStatus.DEFERRED, pulseShelf.status)
        assertFalse("Unimplemented PulseShelf must default to disabled", pulseShelf.defaultEnabled)
    }
}
