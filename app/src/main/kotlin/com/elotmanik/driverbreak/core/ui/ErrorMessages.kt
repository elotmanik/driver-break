package com.elotmanik.driverbreak.core.ui

import androidx.annotation.StringRes
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError

/** The message to show for an error, or null when nothing should be shown. */
@StringRes
fun AppError.messageRes(): Int? = when (this) {
    AppError.CANCELLED -> null
    AppError.INVALID_CREDENTIALS -> R.string.error_invalid_credentials
    AppError.EMAIL_ALREADY_USED -> R.string.error_email_already_used
    AppError.WEAK_PASSWORD -> R.string.error_weak_password
    AppError.INVALID_EMAIL -> R.string.error_invalid_email
    AppError.GOOGLE_SIGN_IN_UNAVAILABLE -> R.string.error_google_unavailable
    AppError.NETWORK -> R.string.error_network
    AppError.PERMISSION_DENIED -> R.string.error_permission_denied
    AppError.INVALID_PROFILE -> R.string.error_invalid_profile
    AppError.QR_NOT_FOUND -> R.string.error_qr_not_found
    AppError.QR_INVALID -> R.string.error_qr_invalid
    AppError.RESTAURANT_NOT_VALIDATED -> R.string.error_restaurant_not_validated
    AppError.TOO_SOON -> R.string.error_too_soon
    AppError.OFFER_TEXT_TOO_LONG -> R.string.error_offer_too_long
    AppError.UNKNOWN -> R.string.error_unknown
}
