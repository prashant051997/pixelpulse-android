package com.pixelpulse.android.automation

import com.pixelpulse.android.core.automation.AutomationProposal
import com.pixelpulse.android.core.automation.ExecutionRecord
import com.pixelpulse.android.core.automation.ProposalStatus
import com.pixelpulse.android.core.automation.ProposedAction
import com.pixelpulse.android.core.automation.RiskLevel
import com.pixelpulse.android.core.events.PulseEvent
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AutomationState(
    val pendingProposals: List<AutomationProposal> = emptyList(),
    val executionHistory: List<ExecutionRecord> = emptyList()
)

fun interface ApprovedActionExecutor {
    fun execute(proposal: AutomationProposal): Result<String>
}

/**
 * Proposal/approval automation engine.
 *
 * Non-negotiable policy:
 * - Detects eligible events and generates transparent proposals explaining *why*
 *   they were suggested, the exact public API contract, and affected app/data.
 * - Never executes consequential actions automatically.
 * - Runs an action only inside [approveAndExecute], recording minimal local status.
 */
class AutomationEngine(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val maxHistorySize: Int = 25
) {
    private val _state = MutableStateFlow(AutomationState())
    val state: StateFlow<AutomationState> = _state.asStateFlow()

    fun evaluateEvent(event: PulseEvent): AutomationProposal? {
        val proposal = when (event) {
            is PulseEvent.Charging -> if (event.batteryPercent <= 25 || event.isFastCharging) {
                AutomationProposal(
                    proposalId = idGenerator(),
                    triggerEventId = event.id,
                    triggerSummary = "Charging event (${event.batteryPercent}%${if (event.isFastCharging) ", fast" else ""})",
                    rationale = if (event.batteryPercent <= 25) {
                        "Battery is low while plugged in; quick access to Battery Settings can help verify charging or saver options."
                    } else {
                        "Fast charging session detected; you may want to inspect battery status in system settings."
                    },
                    proposedAction = ProposedAction(
                        actionId = "open_battery_settings",
                        label = "Open Battery Saver Settings",
                        publicApiContract = "android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS",
                        affectedAppOrData = "Android System Settings (no personal data shared)",
                        riskLevel = RiskLevel.LOW
                    ),
                    createdAtMillis = clock()
                )
            } else {
                null
            }

            is PulseEvent.Notification -> AutomationProposal(
                proposalId = idGenerator(),
                triggerEventId = event.id,
                triggerSummary = "Simulated notification from ${event.appName}",
                rationale = "Notification preview arrived. No message content is read by automation or sent to cloud AI.",
                proposedAction = ProposedAction(
                    actionId = "dismiss_preview_locally",
                    label = "Clear Island Preview",
                    publicApiContract = "In-app EventRouter.dismiss(eventId)",
                    affectedAppOrData = "Local PixelPulse preview state only (${event.appName} notification untouched)",
                    riskLevel = RiskLevel.LOW
                ),
                createdAtMillis = clock()
            )

            is PulseEvent.Media -> if (event.isPlaying) {
                AutomationProposal(
                    proposalId = idGenerator(),
                    triggerEventId = event.id,
                    triggerSummary = "Media playing: ${event.title}",
                    rationale = "Audio playback is active; you can open system sound settings if you want to check output volume.",
                    proposedAction = ProposedAction(
                        actionId = "open_sound_settings",
                        label = "Open Sound Settings",
                        publicApiContract = "android.provider.Settings.ACTION_SOUND_SETTINGS",
                        affectedAppOrData = "Android System Sound Settings (no media history uploaded)",
                        riskLevel = RiskLevel.LOW
                    ),
                    createdAtMillis = clock()
                )
            } else {
                null
            }

            is PulseEvent.Timer -> AutomationProposal(
                proposalId = idGenerator(),
                triggerEventId = event.id,
                triggerSummary = "Timer active: ${event.title} (${event.remainingSeconds}s left)",
                rationale = "Urgent countdown event is visible on the Island; you can open the system Clock screen when ready.",
                proposedAction = ProposedAction(
                    actionId = "open_alarm_settings",
                    label = "Acknowledge Timer in Island",
                    publicApiContract = "In-app EventRouter.dismiss(eventId) (no alarm modification)",
                    affectedAppOrData = "Local PixelPulse timer preview only",
                    riskLevel = RiskLevel.LOW
                ),
                createdAtMillis = clock()
            )
        }

        if (proposal != null) {
            _state.update { current ->
                // Avoid flooding duplicate proposals for the same trigger action.
                val filtered = current.pendingProposals.filterNot {
                    it.proposedAction.actionId == proposal.proposedAction.actionId &&
                        it.triggerEventId == proposal.triggerEventId
                }
                current.copy(pendingProposals = listOf(proposal) + filtered)
            }
        }
        return proposal
    }

    fun approveAndExecute(
        proposalId: String,
        executor: ApprovedActionExecutor
    ): ExecutionRecord? {
        val proposal = _state.value.pendingProposals.firstOrNull { it.proposalId == proposalId }
            ?: return null

        val result = executor.execute(proposal)
        val record = result.fold(
            onSuccess = { msg ->
                ExecutionRecord(
                    proposalId = proposal.proposalId,
                    actionLabel = proposal.proposedAction.label,
                    status = ProposalStatus.APPROVED_EXECUTED,
                    message = msg,
                    recordedAtMillis = clock()
                )
            },
            onFailure = { error ->
                ExecutionRecord(
                    proposalId = proposal.proposalId,
                    actionLabel = proposal.proposedAction.label,
                    status = ProposalStatus.BLOCKED_UNSUPPORTED_API,
                    message = "Could not execute via public API: ${error.message ?: error.javaClass.simpleName}",
                    recordedAtMillis = clock()
                )
            }
        )

        _state.update { current ->
            current.copy(
                pendingProposals = current.pendingProposals.filterNot { it.proposalId == proposalId },
                executionHistory = (listOf(record) + current.executionHistory).take(maxHistorySize)
            )
        }
        return record
    }

    fun dismissProposal(proposalId: String) {
        val proposal = _state.value.pendingProposals.firstOrNull { it.proposalId == proposalId }
            ?: return
        val record = ExecutionRecord(
            proposalId = proposal.proposalId,
            actionLabel = proposal.proposedAction.label,
            status = ProposalStatus.DISMISSED,
            message = "Dismissed by user without executing.",
            recordedAtMillis = clock()
        )
        _state.update { current ->
            current.copy(
                pendingProposals = current.pendingProposals.filterNot { it.proposalId == proposalId },
                executionHistory = (listOf(record) + current.executionHistory).take(maxHistorySize)
            )
        }
    }

    fun clearHistory() {
        _state.update { it.copy(executionHistory = emptyList()) }
    }
}
