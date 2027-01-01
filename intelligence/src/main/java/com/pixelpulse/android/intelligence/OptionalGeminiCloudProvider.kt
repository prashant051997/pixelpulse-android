package com.pixelpulse.android.intelligence

import com.pixelpulse.android.core.logging.PrivacyLogger
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Optional Gemini cloud provider (disabled by default).
 *
 * Security & privacy design:
 * - Zero hardcoded API keys.
 * - API key is passed exclusively via the `x-goog-api-key` header (never in URLs or logs).
 * - Only runs when invoked through [IntelligenceRouter.routeToCloudWithConsent] with a
 *   valid single-use approval ticket bound to the exact payload SHA-256 digest.
 */
class OptionalGeminiCloudProvider(
    private val apiKeyStore: ApiKeyStore,
    private val modelId: String = DEFAULT_MODEL_ID
) : GeminiCloudProvider {

    override val providerName: String = "Gemini Cloud API (Optional)"

    override suspend fun isConfigured(): Boolean = apiKeyStore.hasKey()

    override suspend fun generateWithApprovedConsent(
        request: IntelligenceRequest,
        ticket: ConsentApprovalTicket
    ): IntelligenceResult {
        val apiKey = apiKeyStore.readKeyOrNull()
        if (apiKey.isNullOrBlank()) {
            return IntelligenceResult.Error(
                providerLabel = providerName,
                message = "No user-supplied Gemini API key is stored in Android Keystore."
            )
        }

        val expectedHash = CloudConsentManager.sha256Hex(request.prompt)
        if (ticket.payloadSha256 != expectedHash || ticket.requestId != request.requestId) {
            return IntelligenceResult.Error(
                providerLabel = providerName,
                message = "Consent ticket mismatch — cloud request refused."
            )
        }

        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val endpoint = URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
                )
                connection = (endpoint.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                }

                val body = JSONObject().apply {
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", request.prompt))
                            )
                        )
                    )
                }.toString()

                connection.outputStream.use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream?.use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
                }.orEmpty()

                if (code !in 200..299) {
                    PrivacyLogger.w(TAG, "Gemini cloud call failed with HTTP $code")
                    return@withContext IntelligenceResult.Error(
                        providerLabel = providerName,
                        message = "Gemini API returned HTTP $code."
                    )
                }

                val parsedText = extractCandidateText(responseText)
                if (parsedText.isNullOrBlank()) {
                    IntelligenceResult.Error(
                        providerLabel = providerName,
                        message = "Gemini API returned no text candidates."
                    )
                } else {
                    IntelligenceResult.Success(
                        text = parsedText,
                        providerLabel = providerName,
                        processedOnDevice = false
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                PrivacyLogger.e(TAG, "Gemini cloud call failed: ${t.javaClass.simpleName}")
                IntelligenceResult.Error(
                    providerLabel = providerName,
                    message = "Cloud request failed (${t.javaClass.simpleName})."
                )
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun extractCandidateText(json: String): String? = runCatching {
        val root = JSONObject(json)
        val candidates = root.optJSONArray("candidates") ?: return null
        val first = candidates.optJSONObject(0) ?: return null
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return null
        parts.optJSONObject(0)?.optString("text")
    }.getOrNull()

    companion object {
        private const val TAG = "OptionalGeminiCloud"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 20_000
        const val DEFAULT_MODEL_ID = "gemini-2.5-flash"
    }
}
