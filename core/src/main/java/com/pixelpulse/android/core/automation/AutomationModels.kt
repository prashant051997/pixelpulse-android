package com.pixelpulse.android.core.automation

enum class RiskLevel(val label: String) {
    LOW("Low risk"),
    MEDIUM("Moderate risk"),
    HIGH("High impact — always review")
}

enum class ProposalStatus {
    PENDING_APPROVAL,
    APPROVED_EXECUTED,
    DISMISSED,
    BLOCKED_UNSUPPORTED_API
}

data class ProposedAction(
    val actionId: String,
    val label: String,
    val publicApiContract: String,
    val affectedAppOrData: String,
    val riskLevel: RiskLevel
)

data class AutomationProposal(
    val proposalId: String,
    val triggerEventId: String,
    val triggerSummary: String,
    val rationale: String,
    val proposedAction: ProposedAction,
    val createdAtMillis: Long,
    val status: ProposalStatus = ProposalStatus.PENDING_APPROVAL
)

data class ExecutionRecord(
    val proposalId: String,
    val actionLabel: String,
    val status: ProposalStatus,
    val message: String,
    val recordedAtMillis: Long
)
