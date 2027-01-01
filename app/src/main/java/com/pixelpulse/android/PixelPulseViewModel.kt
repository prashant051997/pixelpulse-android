package com.pixelpulse.android

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixelpulse.android.automation.AutomationEngine
import com.pixelpulse.android.automation.AutomationState
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.events.IslandRoutingState
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.layout.CutoutAwareLayoutStrategy
import com.pixelpulse.android.core.layout.OverlayPlacement
import com.pixelpulse.android.core.registry.FeatureFlagRepository
import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.intelligence.ApiKeyStore
import com.pixelpulse.android.intelligence.CloudConsentManager
import com.pixelpulse.android.intelligence.CloudConsentState
import com.pixelpulse.android.intelligence.CloudPayloadPreview
import com.pixelpulse.android.intelligence.ConsentDecisionResult
import com.pixelpulse.android.intelligence.DataCategory
import com.pixelpulse.android.intelligence.IntelligenceRequest
import com.pixelpulse.android.intelligence.IntelligenceRouter
import com.pixelpulse.android.intelligence.LocalAvailabilityStatus
import com.pixelpulse.android.intelligence.LocalIntelligenceProvider
import com.pixelpulse.android.intelligence.LocalModelState
import com.pixelpulse.android.island.AppearancePreferencesStore
import com.pixelpulse.android.island.DisplayGeometryReader
import com.pixelpulse.android.island.OverlayController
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
    @ApplicationContext private val context: Context,
    private val featureFlagRepository: FeatureFlagRepository,
    private val eventRouter: EventRouter,
    private val automationEngine: AutomationEngine,
    private val localIntelligenceProvider: LocalIntelligenceProvider,
    private val apiKeyStore: ApiKeyStore,
    private val consentManager: CloudConsentManager,
    private val intelligenceRouter: IntelligenceRouter,
    private val overlayController: OverlayController,
    private val appearanceStore: AppearancePreferencesStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PixelPulseUiState(
            featureFlags = featureFlagRepository.flags.value,
            overlayState = overlayController.state.value,
            cloudConsentState = consentManager.state.value
        )
    )
    val uiState: StateFlow<PixelPulseUiState> = _uiState.asStateFlow()

    init {
        refreshGeometry()
        observeStreams()
    }

    private fun observeStreams() {
        viewModelScope.launch {
            appearanceStore.preferences.collect { prefs ->
                _uiState.update { it.copy(appearance = prefs) }
                overlayController.applyAppearance(prefs)
                refreshGeometry()
            }
        }
        viewModelScope.launch {
            eventRouter.state.collect { routing ->
                _uiState.update { it.copy(routingState = routing) }
                overlayController.updateEvent(routing.activeEvent, routing.isExpanded)
            }
        }
        viewModelScope.launch {
            automationEngine.state.collect { automation ->
                _uiState.update { it.copy(automationState = automation) }
            }
        }
        viewModelScope.launch {
            overlayController.state.collect { overlay ->
                _uiState.update { it.copy(overlayState = overlay) }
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
        refreshGeometry()
    }

    fun refreshCameraDiagnostics() {
        overlayController.refreshDiagnostics()
        refreshGeometry()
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

    private fun refreshGeometry() {
        val snapshot = DisplayGeometryReader.read(context)
        val appearance = _uiState.value.appearance
        val mode = when {
            _uiState.value.routingState.activeEvent == null ->
                com.pixelpulse.android.core.layout.OverlayIslandMode.IDLE
            _uiState.value.routingState.isExpanded ->
                com.pixelpulse.android.core.layout.OverlayIslandMode.EXPANDED
            else ->
                com.pixelpulse.android.core.layout.OverlayIslandMode.ACTIVE
        }
        val placement = CutoutAwareLayoutStrategy.computeCameraAnchoredPlacement(
            snapshot = snapshot,
            mode = mode,
            activeWidthDp = appearance.islandSize.widthDp,
            extraTopSpacingDp = appearance.extraTopSpacingDp
        )
        _uiState.update { it.copy(geometryPlacement = placement) }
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
        eventRouter.dismiss(eventId)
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
        refreshGeometry()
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

    fun checkLocalAiAvailability() {
        if (_uiState.value.isCheckingLocalAi) return
        _uiState.update { it.copy(isCheckingLocalAi = true) }
        viewModelScope.launch {
            val status = intelligenceRouter.inspectLocalAvailability()
            _uiState.update {
                it.copy(
                    localAiStatus = status,
                    isCheckingLocalAi = false
                )
            }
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
        localIntelligenceProvider.close()
        overlayController.stopCleanly()
        super.onCleared()
    }
}
