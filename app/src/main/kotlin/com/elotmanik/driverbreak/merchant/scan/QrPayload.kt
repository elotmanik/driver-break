package com.elotmanik.driverbreak.merchant.scan

/**
 * The driver's QR code holds only the random token, never the uid or email.
 * The pattern matches `QR_TOKEN_PATTERN` in `functions/src/qrToken.ts`: 32 bytes
 * of base64url, without padding, which is 43 characters. The Cloud Function
 * checks it again. This rejects a code that is not a Driver Break code before
 * the call.
 */
object QrPayload {
    private val TOKEN = Regex("^[A-Za-z0-9_-]{43}$")

    /** The token inside [raw], or null when the scanned text is not one. */
    fun tokenOrNull(raw: String): String? = raw.trim().takeIf { TOKEN.matches(it) }
}
