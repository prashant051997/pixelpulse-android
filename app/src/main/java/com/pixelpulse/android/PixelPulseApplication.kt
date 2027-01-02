package com.pixelpulse.android

import android.app.Application
import com.pixelpulse.android.island.ActiveMediaSessionMonitor
import com.pixelpulse.android.island.NotificationIntelligenceRepository
import com.pixelpulse.android.island.PulseNotificationListenerService
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PixelPulseApplication : Application() {

    @Inject
    lateinit var notificationRepository: NotificationIntelligenceRepository

    @Inject
    lateinit var mediaSessionMonitor: ActiveMediaSessionMonitor

    override fun onCreate() {
        super.onCreate()
        PulseNotificationListenerService.bind(notificationRepository)
        PulseNotificationListenerService.bindMediaMonitor(mediaSessionMonitor)
        mediaSessionMonitor.startIfPermitted()
    }
}
