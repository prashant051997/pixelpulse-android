package com.pixelpulse.android.core.logging

import android.util.Log

/**
 * Privacy-safe logging helper that redacts API keys, bearer tokens, and OTP-like codes.
 * Never logs raw user notification, clipboard, or screen content.
 */
object PrivacyLogger {
    private val keyPattern = Regex("""AIza[0-9A-Za-z\-_]{20,}""")
    private val bearerPattern = Regex("""(?i)bearer\s+[0-9A-Za-z\-._~+/]+=*""")
    private val otpPattern = Regex("""\b\d{4,8}\b""")

    fun sanitize(message: String): String =
        message
            .replace(keyPattern, "[REDACTED_API_KEY]")
            .replace(bearerPattern, "Bearer [REDACTED]")

    fun sanitizeSensitivePreview(message: String): String =
        sanitize(message).replace(otpPattern, "[REDACTED_CODE]")

    fun d(tag: String, message: String) {
        Log.d(tag, sanitize(message))
    }

    fun w(tag: String, message: String) {
        Log.w(tag, sanitize(message))
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        val safeMessage = sanitize(message)
        if (throwable != null) {
            Log.e(tag, safeMessage, throwable)
        } else {
            Log.e(tag, safeMessage)
        }
    }
}
