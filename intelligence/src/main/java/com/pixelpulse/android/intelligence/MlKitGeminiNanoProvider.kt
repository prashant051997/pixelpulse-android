package com.pixelpulse.android.intelligence

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.pixelpulse.android.core.logging.PrivacyLogger
import kotlinx.coroutines.CancellationException

/**
 * On-device provider backed by the official ML Kit GenAI Prompt API (AICore / Gemini Nano).
 *
 * Runtime availability is NEVER assumed based on device model (including Pixel 10).
 * Feature status, AICore installation, model download state, and API errors are all
 * checked dynamically at runtime.
 *
 * Note: ML Kit GenAI API Additional Terms of Service apply to using `com.google.mlkit:genai-prompt`.
 */
class MlKitGeminiNanoProvider : LocalIntelligenceProvider {
    override val providerName: String = "ML Kit GenAI (Gemini Nano)"

    @Volatile
    private var client: GenerativeModel? = null

    private fun getOrCreateClient(): GenerativeModel? {
        client?.let { return it }
        return try {
            Generation.getClient().also { client = it }
        } catch (t: Throwable) {
            PrivacyLogger.w(TAG, "Unable to initialize ML Kit GenAI client: ${t.javaClass.simpleName}")
            null
        }
    }

    override suspend fun checkAvailability(): LocalAvailabilityStatus {
        val model = getOrCreateClient() ?: return LocalAvailabilityStatus(
            state = LocalModelState.UNAVAILABLE,
            detail = "ML Kit GenAI client could not initialize on this device or build environment."
        )

        return try {
            when (model.checkStatus()) {
                FeatureStatus.AVAILABLE -> LocalAvailabilityStatus(
                    state = LocalModelState.AVAILABLE,
                    detail = "AICore reports Gemini Nano Prompt API is ready on-device."
                )

                FeatureStatus.DOWNLOADABLE -> LocalAvailabilityStatus(
                    state = LocalModelState.DOWNLOADABLE,
                    detail = "Device supports Gemini Nano, but model assets are not downloaded yet."
                )

                FeatureStatus.DOWNLOADING -> LocalAvailabilityStatus(
                    state = LocalModelState.DOWNLOADING,
                    detail = "Android AICore is currently downloading Gemini Nano model assets."
                )

                FeatureStatus.UNAVAILABLE -> LocalAvailabilityStatus(
                    state = LocalModelState.UNAVAILABLE,
                    detail = "AICore reports Prompt API is unavailable on this device/runtime."
                )

                else -> LocalAvailabilityStatus(
                    state = LocalModelState.UNAVAILABLE,
                    detail = "AICore returned an unrecognized feature status."
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            PrivacyLogger.w(TAG, "ML Kit checkStatus failed: ${t.javaClass.simpleName}")
            LocalAvailabilityStatus(
                state = LocalModelState.CHECK_FAILED,
                detail = "Runtime check failed (${t.javaClass.simpleName}). Device may lack AICore support."
            )
        }
    }

    override suspend fun generate(request: IntelligenceRequest): IntelligenceResult {
        val status = checkAvailability()
        if (status.state != LocalModelState.AVAILABLE) {
            return IntelligenceResult.LocalUnavailable(
                status = status,
                message = "On-device Gemini Nano is not available (${status.state.displayName})."
            )
        }

        val model = getOrCreateClient() ?: return IntelligenceResult.LocalUnavailable(
            status = status,
            message = "On-device model client is unavailable."
        )

        return try {
            val response = model.generateContent(request.prompt)
            val text = response.candidates.firstOrNull()?.text.orEmpty()
            if (text.isBlank()) {
                IntelligenceResult.Error(
                    providerLabel = providerName,
                    message = "On-device model returned an empty response."
                )
            } else {
                IntelligenceResult.Success(
                    text = text,
                    providerLabel = providerName,
                    processedOnDevice = true
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            PrivacyLogger.e(TAG, "On-device generation failed: ${t.javaClass.simpleName}")
            IntelligenceResult.Error(
                providerLabel = providerName,
                message = "On-device inference failed (${t.javaClass.simpleName}). No cloud fallback was used."
            )
        }
    }

    override fun close() {
        try {
            client?.close()
        } catch (t: Throwable) {
            PrivacyLogger.w(TAG, "Error closing ML Kit GenAI client: ${t.javaClass.simpleName}")
        } finally {
            client = null
        }
    }

    private companion object {
        const val TAG = "MlKitGeminiNano"
    }
}
