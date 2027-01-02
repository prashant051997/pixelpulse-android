package com.pixelpulse.android

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpulse.android.automation.AutomationEngine
import com.pixelpulse.android.automation.AutomationState
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.IslandRoutingState
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.island.ActiveMediaState
import com.pixelpulse.android.core.island.TransientNotificationState
import com.pixelpulse.android.core.layout.IslandTapDiagnostics
import com.pixelpulse.android.core.layout.OverlayPlacement
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.media.MediaPlaybackSnapshot
import com.pixelpulse.android.core.media.MediaSessionDiagnostics
import com.pixelpulse.android.core.notifications.NotificationConversationGroup
import com.pixelpulse.android.core.notifications.NotificationLaunchDiagnostics
import com.pixelpulse.android.core.notifications.NotificationOpenSource
import com.pixelpulse.android.core.notifications.NotificationPrivacyPreferences
import com.pixelpulse.android.core.notifications.OpenNotificationResult
import com.pixelpulse.android.core.registry.FeatureFlagRepository
import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.intelligence.ApiKeyStore
import com.pixelpulse.android.intelligence.CloudConsentManager
import com.pixelpulse.android.intelligence.CloudConsentState
import com.pixelpulse.android.intelligence.CloudPayloadPreview
import com.pixelpulse.android.intelligence.ConsentDecisionResult
import com.pixelpulse.android.intelligence.DataCategory
import com.pixelpulse.android.intelligence.GeminiNanoDiagnostics
import com.pixelpulse.android.intelligence.IntelligenceRequest
import com.pixelpulse.android.intelligence.IntelligenceRouter
import com.pixelpulse.android.intelligence.LocalAvailabilityStatus
import com.pixelpulse.android.intelligence.LocalIntelligenceProvider
import com.pixelpulse.android.intelligence.LocalModelState
import com.pixelpulse.android.intelligence.NanoAvailabilityCoordinator
import com.pixelpulse.android.intelligence.NanoCapabilityState
import com.pixelpulse.android.intelligence.NanoCapabilityStatus
import com.pixelpulse.android.intelligence.OnDeviceSummarizationEngine
import com.pixelpulse.android.intelligence.toLocalAvailabilityStatus
import com.pixelpulse.android.island.ActiveMediaSessionMonitor
import com.pixelpulse.android.island.AppearancePreferencesStore
import com.pixelpulse.android.island.DisplayGeometryReader
import com.pixelpulse.android.island.NotificationAccessHelper
import com.pixelpulse.android.island.NotificationIntelligenceRepository
import com.pixelpulse.android.island.OverlayController
import com.pixelpulse.android.island.OverlayInteractionCallbacks
import com.pixelpulse.android.island.OverlayPermissionHelper
import com.pixelpulse.android.island.OverlayRuntimeState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PixelPulseUiState(
    val routingState: IslandRoutingState = IslandRoutingState(),
    val automationState: AutomationState = AutomationState(),
    val overlayState: OverlayRuntimeState = OverlayRuntimeState(),
    val appearance: AppearancePreferences = AppearancePreferences(),
    val geometryPlacement: OverlayPlacement? = null,
    val nanoCapability: NanoCapabilityStatus = NanoCapabilityStatus(
        state = NanoCapabilityState.UNKNOWN,
        detail = "Not checked yet."
    ),
    val geminiDiagnostics: GeminiNanoDiagnostics = GeminiNanoDiagnostics(),
    val lastGeminiRefreshError: String? = null,
    val hasNotificationAccess: Boolean = false,
    val notificationPreferences: NotificationPrivacyPreferences = NotificationPrivacyPreferences(),
    val notificationGroups: List<NotificationConversationGroup> = emptyList(),
    val transientNotifications: TransientNotificationState = TransientNotificationState(),
    val lastNotificationLaunchDiagnostics: NotificationLaunchDiagnostics? = null,
    val lastIslandTapDiagnostics: IslandTapDiagnostics? = null,
    val activeMediaSession: MediaPlaybackSnapshot? = null,
    val activeMediaState: ActiveMediaState = ActiveMediaState(),
    val activeMediaArtwork: Bitmap? = null,
    val mediaDiagnostics: MediaSessionDiagnostics = MediaSessionDiagnostics(),
    val localAiStatus: LocalAvailabilityStatus = LocalAvailabilityStatus(
        state = LocalModelState.NOT_CHECKED,
        detail = "Not checked yet."
    ),
    val cloudConsentState: CloudConsentState = CloudConsentState(),
    val hasStoredApiKey: Boolean = false,
    val featureFlags: Map<FeatureId, Boolean> = emptyMap(),
    val isCheckingLocalAi: Boolean = false,
    val statusBannerMessage: String? = null
)

@HiltViewModel
class PixelPulseViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val featureFlagRepository: FeatureFlagRepository,
    private val eventRouter: EventRouter,
    private val automationEngine: AutomationEngine,
    private val summarizationEngine: OnDeviceSummarizationEngine,
    @Suppress("unused") private val localIntelligenceProvider: LocalIntelligenceProvider,
    private val apiKeyStore: ApiKeyStore,
    private val consentManager: CloudConsentManager,
    private val intelligenceRouter: IntelligenceRouter,
    private val overlayController: OverlayController,
    private val appearanceStore: AppearancePreferencesStore,
    private val notificationRepository: NotificationIntelligenceRepository,
    private val mediaSessionMonitor: ActiveMediaSessionMonitor
) : ViewModel() {

    private val availabilityCoordinator = NanoAvailabilityCoordinator(summarizationEngine)

    private val _uiState = MutableStateFlow(
        PixelPulseUiState(
            featureFlags = featureFlagRepository.flags.value,
            overlayState = overlayController.state.value,
            geometryPlacement = overlayController.state.value.lastPlacement,
            nanoCapability = summarizationEngine.capability.value,
            geminiDiagnostics = summarizationEngine.diagnostics.value,
            localAiStatus = summarizationEngine.capability.value.toLocalAvailabilityStatus(),
            hasNotificationAccess = NotificationAccessHelper.isGranted(context),
            notificationPreferences = notificationRepository.preferences.value,
            notificationGroups = notificationRepository.groups.value,
            transientNotifications = notificationRepository.transientNotifications.value,
            lastNotificationLaunchDiagnostics = notificationRepository.lastLaunchDiagnostics.value,
            lastIslandTapDiagnostics = overlayController.lastTapDiagnostics.value,
            activeMediaSession = mediaSessionMonitor.activeSession.value,
            activeMediaState = mediaSessionMonitor.activeMediaState.value,
            activeMediaArtwork = mediaSessionMonitor.activeArtwork.value,
            mediaDiagnostics = mediaSessionMonitor.mediaDiagnostics.value,
            cloudConsentState = consentManager.state.value
        )
    )
    val uiState: StateFlow<PixelPulseUiState> = _uiState.asStateFlow()

    init {
        overlayController.setInteractionCallbacks(object : OverlayInteractionCallbacks {
            override fun onSetExpanded(expanded: Boolean) {
                eventRouter.setExpanded(expanded)
            }

            override fun onDismissEvent(eventId: String) {
                dismissEvent(eventId)
            }

            override fun onOpenNotification(
                conversationKey: String,
                source: NotificationOpenSource
            ) {
                openOriginalNotification(conversationKey, source, activityContext = null)
            }

            override fun onOpenMediaApp(target: String) {
                openActiveMediaApp(activityContext = null)
            }

            override fun onMediaControl(action: MediaControlAction) {
                sendMediaControl(action)
            }

            override fun onOpenApp() {
                val launchIntent = context.packageManager
                    .getLaunchIntentForPackage(context.packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (launchIntent != null) {
                    runCatching { context.startActivity(launchIntent) }
                }
            }
        })
        observeStreams()
        mediaSessionMonitor.startIfPermitted()
        // Non-blocking background availability probe — never delays startup.
        checkLocalAiAvailability(force = true)
    }

    private fun syncOverlayStates() {
        val current = _uiState.value
        overlayController.updateIslandStates(
            mediaState = current.activeMediaState,
            notificationState = current.transientNotifications,
            isExpanded = current.routingState.isExpanded,
            fallbackEvent = current.routingState.activeEvent
        )
    }

    private fun observeStreams() {
        viewModelScope.launch {
            appearanceStore.preferences.collect { prefs ->
                _uiState.update { it.copy(appearance = prefs) }
                overlayController.applyAppearance(prefs)
            }
        }
        viewModelScope.launch {
            eventRouter.state.collect { routing ->
                _uiState.update { it.copy(routingState = routing) }
                syncOverlayStates()
            }
        }
        viewModelScope.launch {
            automationEngine.state.collect { automation ->
                _uiState.update { it.copy(automationState = automation) }
            }
        }
        viewModelScope.launch {
            overlayController.state.collect { overlay ->
                _uiState.update {
                    it.copy(
                        overlayState = overlay,
                        geometryPlacement = overlay.lastPlacement
                    )
                }
            }
        }
        viewModelScope.launch {
            overlayController.lastTapDiagnostics.collect { diag ->
                _uiState.update { it.copy(lastIslandTapDiagnostics = diag) }
            }
        }
        viewModelScope.launch {
            summarizationEngine.capability.collect { cap ->
                availabilityCoordinator.syncFromEngine(cap)
                _uiState.update {
                    it.copy(
                        nanoCapability = cap,
                        localAiStatus = cap.toLocalAvailabilityStatus()
                    )
                }
            }
        }
        viewModelScope.launch {
            summarizationEngine.diagnostics.collect { diag ->
                _uiState.update { it.copy(geminiDiagnostics = diag) }
            }
        }
        viewModelScope.launch {
            availabilityCoordinator.isChecking.collect { checking ->
                _uiState.update { it.copy(isCheckingLocalAi = checking) }
            }
        }
        viewModelScope.launch {
            availabilityCoordinator.lastRefreshError.collect { err ->
                _uiState.update { it.copy(lastGeminiRefreshError = err) }
            }
        }
        viewModelScope.launch {
            notificationRepository.preferences.collect { prefs ->
                _uiState.update { it.copy(notificationPreferences = prefs) }
            }
        }
        viewModelScope.launch {
            notificationRepository.groups.collect { groups ->
                _uiState.update { it.copy(notificationGroups = groups) }
            }
        }
        viewModelScope.launch {
            notificationRepository.transientNotifications.collect { notifState ->
                _uiState.update { it.copy(transientNotifications = notifState) }
                syncOverlayStates()
            }
        }
        viewModelScope.launch {
            notificationRepository.lastLaunchDiagnostics.collect { diag ->
                _uiState.update { it.copy(lastNotificationLaunchDiagnostics = diag) }
            }
        }
        viewModelScope.launch {
            mediaSessionMonitor.activeSession.collect { session ->
                _uiState.update { it.copy(activeMediaSession = session) }
            }
        }
        viewModelScope.launch {
            mediaSessionMonitor.activeMediaState.collect { mediaState ->
                _uiState.update { it.copy(activeMediaState = mediaState) }
                syncOverlayStates()
            }
        }
        viewModelScope.launch {
            mediaSessionMonitor.activeArtwork.collect { bitmap ->
                _uiState.update { it.copy(activeMediaArtwork = bitmap) }
                overlayController.updateMediaArtwork(bitmap)
            }
        }
        viewModelScope.launch {
            mediaSessionMonitor.mediaDiagnostics.collect { diag ->
                _uiState.update { it.copy(mediaDiagnostics = diag) }
            }
        }
        viewModelScope.launch {
            consentManager.state.collect { consent ->
                _uiState.update { it.copy(cloudConsentState = consent) }
            }
        }
        viewModelScope.launch {
            apiKeyStore.hasKeyFlow.collect { hasKey ->
                _uiState.update { it.copy(hasStoredApiKey = hasKey) }
            }
        }
        viewModelScope.launch {
            featureFlagRepository.flags.collect { flags ->
                _uiState.update { it.copy(featureFlags = flags) }
            }
        }
    }

    fun refreshOverlayPermissionAndGeometry() {
        overlayController.refreshPermission()
        refreshNotificationAccess()
        mediaSessionMonitor.startIfPermitted()
    }

    fun refreshLocalAiIfStale() {
        checkLocalAiAvailability(force = false)
    }

    fun refreshNotificationAccess() {
        val granted = NotificationAccessHelper.isGranted(context)
        _uiState.update { it.copy(hasNotificationAccess = granted) }
        if (!granted && _uiState.value.notificationPreferences.enabled) {
            notificationRepository.updatePreferences { it.copy(enabled = false) }
        }
    }

    fun openNotificationAccessSettings() {
        runCatching {
            context.startActivity(NotificationAccessHelper.buildSettingsIntent())
        }.onFailure {
            showBanner("Couldn't open notification settings on this device.")
        }
    }

    fun setNotificationIntelligenceEnabled(enabled: Boolean) {
        if (enabled && !NotificationAccessHelper.isGranted(context)) {
            openNotificationAccessSettings()
            showBanner("Allow Notification access first.")
            return
        }
        notificationRepository.updatePreferences { it.copy(enabled = enabled) }
    }

    fun updateNotificationPreferences(transform: (NotificationPrivacyPreferences) -> NotificationPrivacyPreferences) {
        notificationRepository.updatePreferences(transform)
    }

    fun togglePackageExclusion(packageName: String, exclude: Boolean) {
        notificationRepository.updatePreferences { current ->
            val updated = if (exclude) current.excludedPackages + packageName else current.excludedPackages - packageName
            current.copy(excludedPackages = updated)
        }
    }

    fun openOriginalNotification(
        conversationKey: String,
        source: NotificationOpenSource = NotificationOpenSource.OTHER,
        activityContext: Activity? = null
    ) {
        when (val result = notificationRepository.openOriginalNotification(conversationKey, source, activityContext)) {
            OpenNotificationResult.Opened -> Unit
            OpenNotificationResult.MissingIntent -> {
                showBanner("Original notification link isn't available.")
            }
            OpenNotificationResult.CanceledIntent -> {
                showBanner("Original notification expired or was canceled.")
            }
            is OpenNotificationResult.LaunchFailed -> {
                showBanner(
                    if (result.reason.contains("SecurityException", ignoreCase = true)) {
                        "Android blocked opening this app (${result.reason}). Check Developer tools diagnostics."
                    } else {
                        "Couldn't open the originating app (${result.reason})."
                    }
                )
            }
        }
    }

    fun copyNotificationLaunchDiagnostics(): String {
        val report = _uiState.value.lastNotificationLaunchDiagnostics?.formatPlainText()
            ?: "No notification open attempts recorded yet."
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("PixelPulse Notification Launch Diagnostics", report))
        showBanner("Notification launch diagnostics copied.")
        return report
    }

    fun copyIslandTapDiagnostics(): String {
        val report = _uiState.value.lastIslandTapDiagnostics?.formatPlainText()
            ?: "No island tap attempts recorded yet."
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("PixelPulse Island Diagnostics", report))
        showBanner("Island diagnostics copied.")
        return report
    }

    fun copyMediaDiagnostics(): String {
        mediaSessionMonitor.refreshDiagnostics()
        val report = mediaSessionMonitor.mediaDiagnostics.value.formatPlainText()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("PixelPulse Media Diagnostics", report))
        showBanner("Media diagnostics copied.")
        return report
    }

    fun copyGeminiDiagnostics(): String {
        val report = summarizationEngine.diagnostics.value.formatPlainText()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("PixelPulse Gemini Diagnostics", report))
        showBanner("Gemini diagnostics copied.")
        return report
    }

    fun sendMediaControl(action: MediaControlAction) {
        if (!mediaSessionMonitor.sendControl(action)) {
            showBanner("This media session doesn't expose that control right now.")
        }
    }

    fun openActiveMediaApp(activityContext: Activity? = null) {
        when (val result = mediaSessionMonitor.openActiveMediaApp(activityContext)) {
            OpenNotificationResult.Opened -> Unit
            OpenNotificationResult.MissingIntent -> showBanner("Active media app didn't provide an open link.")
            OpenNotificationResult.CanceledIntent -> showBanner("Media app link expired.")
            is OpenNotificationResult.LaunchFailed -> showBanner("Couldn't open media app (${result.reason}).")
        }
    }

    fun dismissNotificationGroup(conversationKey: String) {
        val result = notificationRepository.dismissGroupLocally(conversationKey)
        if (!result.removedLocally) return
        showBanner(
            if (result.cancelledInSystem) {
                "Notification dismissed."
            } else {
                "Removed from PixelPulse."
            }
        )
    }

    fun requestSummaryForGroup(conversationKey: String) {
        notificationRepository.requestSummaryForGroup(conversationKey)
    }

    fun refreshCameraDiagnostics() {
        overlayController.refreshDiagnostics()
        showBanner("Camera alignment diagnostics refreshed.")
    }

    fun copyCameraDiagnostics(): String {
        overlayController.refreshDiagnostics()
        val report = overlayController.state.value.diagnostics?.formatPlainText()
            ?: buildString {
                val snapshot = DisplayGeometryReader.read(context)
                appendLine("PixelPulse Camera Alignment Diagnostics")
                appendLine("Screen: ${snapshot.screenWidthPx}x${snapshot.screenHeightPx} px")
                appendLine("Cutout available: ${snapshot.displayCutoutAvailable}")
            }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText("PixelPulse Camera Alignment Diagnostics", report)
        clipboard.setPrimaryClip(clip)
        showBanner("Camera alignment diagnostics copied to clipboard.")
        return report
    }

    fun updateAppearance(transform: (AppearancePreferences) -> AppearancePreferences) {
        viewModelScope.launch {
            appearanceStore.update(transform)
        }
    }

    fun resetAppearance() {
        viewModelScope.launch {
            appearanceStore.update { AppearancePreferences() }
            showBanner("Appearance reset to default.")
        }
    }

    fun toggleIslandExpanded() {
        eventRouter.setExpanded(!eventRouter.state.value.isExpanded)
    }

    fun dismissEvent(eventId: String) {
        val activeNotif = _uiState.value.routingState.activeEvent as? PulseEvent.Notification
        val matchingKey = when {
            activeNotif != null && activeNotif.id == eventId && activeNotif.conversationKey != null -> {
                activeNotif.conversationKey
            }
            eventId.startsWith("ntf-") -> {
                val candidate = eventId.removePrefix("ntf-")
                candidate.takeIf { key -> _uiState.value.notificationGroups.any { it.conversationKey == key } }
            }
            else -> null
        }
        if (matchingKey != null) {
            dismissNotificationGroup(matchingKey)
        } else {
            eventRouter.dismiss(eventId)
        }
    }

    fun clearAllEvents() {
        eventRouter.clearAll()
        showBanner("Cleared simulated events.")
    }

    fun simulateCharging(batteryPercent: Int, isFastCharging: Boolean) {
        val event = PulseEvent.Charging(
            id = "chg-${UUID.randomUUID().toString().take(6)}",
            title = if (isFastCharging) "Fast charging" else "Charging",
            subtitle = "Simulated • $batteryPercent%",
            batteryPercent = batteryPercent,
            isFastCharging = isFastCharging,
            timestampMillis = System.currentTimeMillis()
        )
        dispatchSimulatedEvent(event)
    }

    fun simulateNotification() {
        val event = PulseEvent.Notification(
            id = "ntf-${UUID.randomUUID().toString().take(6)}",
            appName = "Messages",
            title = "New message",
            subtitle = "Hidden for privacy",
            previewRedacted = true,
            timestampMillis = System.currentTimeMillis()
        )
        dispatchSimulatedEvent(event)
    }

    fun simulateMedia() {
        val event = PulseEvent.Media(
            id = "med-${UUID.randomUUID().toString().take(6)}",
            title = "Midnight Echoes",
            subtitle = "Simulated playback",
            artist = "Glass Harbor",
            isPlaying = true,
            progressFraction = 0.42f,
            timestampMillis = System.currentTimeMillis()
        )
        dispatchSimulatedEvent(event)
    }

    fun simulateTimer() {
        val event = PulseEvent.Timer(
            id = "tmr-${UUID.randomUUID().toString().take(6)}",
            title = "Focus timer",
            subtitle = "Simulated • 4:30 remaining",
            remainingSeconds = 270,
            totalSeconds = 600,
            timestampMillis = System.currentTimeMillis()
        )
        dispatchSimulatedEvent(event)
    }

    private fun dispatchSimulatedEvent(event: PulseEvent) {
        eventRouter.submit(event)
        automationEngine.evaluateEvent(event)
        showBanner("Added ${event.title} preview.")
    }

    fun approveProposal(proposalId: String) {
        automationEngine.approveAndExecute(proposalId) { proposal ->
            runCatching {
                when (proposal.proposedAction.actionId) {
                    "open_battery_settings" -> {
                        val intent = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        "Opened Battery Saver settings."
                    }

                    "open_sound_settings" -> {
                        val intent = Intent(Settings.ACTION_SOUND_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        "Opened Sound settings."
                    }

                    "dismiss_preview_locally", "open_alarm_settings" -> {
                        eventRouter.dismiss(proposal.triggerEventId)
                        "Cleared local preview."
                    }

                    else -> error("Action not available.")
                }
            }
        }?.let { record ->
            showBanner(record.message)
        }
    }

    fun dismissProposal(proposalId: String) {
        automationEngine.dismissProposal(proposalId)
        showBanner("Suggestion dismissed.")
    }

    fun setOverlayMasterSwitch(enabled: Boolean): Boolean {
        val applied = overlayController.setMasterSwitchEnabled(enabled)
        if (enabled && !applied) {
            showBanner("Allow display over other apps first.")
        }
        return applied
    }

    fun openOverlayPermissionSettings() {
        runCatching {
            context.startActivity(OverlayPermissionHelper.buildManageOverlayIntent(context))
        }.onFailure {
            showBanner("Couldn't open system settings on this device.")
        }
    }

    fun checkLocalAiAvailability(force: Boolean = true) {
        viewModelScope.launch {
            val fresh = availabilityCoordinator.check(force = force) ?: return@launch
            _uiState.update {
                it.copy(
                    nanoCapability = fresh,
                    localAiStatus = fresh.toLocalAvailabilityStatus()
                )
            }
        }
    }

    fun downloadNanoModel() {
        viewModelScope.launch {
            val result = try {
                summarizationEngine.downloadModel()
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                NanoCapabilityStatus(
                    state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
                    detail = "Couldn't download on-device model right now (${t.javaClass.simpleName})."
                )
            }
            availabilityCoordinator.syncFromEngine(result)
            _uiState.update {
                it.copy(
                    nanoCapability = result,
                    localAiStatus = result.toLocalAvailabilityStatus()
                )
            }
            showBanner(result.detail)
        }
    }

    fun setCloudAiEnabled(enabled: Boolean) {
        consentManager.setCloudEnabled(enabled)
        showBanner(
            if (enabled) {
                "Optional cloud AI is on. You'll still approve each request."
            } else {
                "Cloud AI is off. Everything stays on your phone."
            }
        )
    }

    fun saveApiKey(rawKey: String) {
        viewModelScope.launch {
            runCatching {
                apiKeyStore.saveKey(rawKey)
            }.onSuccess {
                showBanner("API key saved securely.")
            }.onFailure {
                showBanner("Couldn't save API key.")
            }
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            apiKeyStore.clearKey()
            showBanner("API key removed.")
        }
    }

    fun triggerConsentPreviewDemo() {
        val sampleRequest = IntelligenceRequest(
            requestId = "demo-${UUID.randomUUID().toString().take(8)}",
            prompt = "Summarize: Your delivery arrives at 5 PM. Verification code is 482910.",
            declaredCategory = DataCategory.NOTIFICATION_CONTENT
        )
        intelligenceRouter.prepareCloudConsentPreview(sampleRequest)
    }

    fun approvePendingCloudPreview(
        preview: CloudPayloadPreview,
        sensitiveDataConfirmed: Boolean
    ) {
        when (val decision = consentManager.approvePreview(preview, sensitiveDataConfirmed)) {
            is ConsentDecisionResult.Approved -> {
                showBanner("Approved for preview only. Nothing was sent over the network.")
            }

            is ConsentDecisionResult.Rejected -> {
                showBanner(decision.reason)
            }
        }
    }

    fun denyPendingCloudPreview(preview: CloudPayloadPreview) {
        consentManager.denyPreview(preview)
        showBanner("Kept on your phone. Nothing was uploaded.")
    }

    fun toggleFeatureFlag(id: FeatureId, enabled: Boolean) {
        val updated = featureFlagRepository.setEnabled(id, enabled)
        if (!updated) {
            showBanner("This core feature stays on.")
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    private fun showBanner(message: String) {
        _uiState.update { it.copy(statusBannerMessage = message) }
    }

    override fun onCleared() {
        // Do NOT close the @Singleton summarizationEngine / localIntelligenceProvider here:
        // it is shared with NotificationIntelligenceRepository and recreated ViewModels.
        overlayController.stopCleanly()
        super.onCleared()
    }
}
