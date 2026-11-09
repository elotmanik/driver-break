package com.elotmanik.driverbreak.merchant.scan

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.ui.appViewModelFactory
import com.elotmanik.driverbreak.core.ui.messageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface MerchantScanUiState {
    /** The camera is looking for a QR code. */
    data object Scanning : MerchantScanUiState

    data object Submitting : MerchantScanUiState

    data object Recorded : MerchantScanUiState

    data class Failed(@param:StringRes val errorRes: Int) : MerchantScanUiState
}

/**
 * One scan session for one restaurant. The camera reports every frame. A code
 * that was just recorded is ignored until it has been seen again and then left
 * the frame, so the same QR still in view does not create a second visit.
 * Empty frames while the camera starts do not count. A code submitted by the
 * debug injector is a deliberate scan and is not held back.
 */
class MerchantScanViewModel(
    private val repository: VisitScanRepository,
    private val restaurantId: String,
) : ViewModel() {

    private val _uiState = MutableStateFlow<MerchantScanUiState>(MerchantScanUiState.Scanning)
    val uiState: StateFlow<MerchantScanUiState> = _uiState.asStateFlow()

    private var openedSession = UNOPENED
    private var acceptingCamera = false
    private var heldToken: String? = null
    private var sawHeldTokenAgain = false
    private var framesWithoutCode = 0

    /** Starts a fresh session. The same [sessionKey] (a rotation) keeps the result on screen. */
    fun onOpen(sessionKey: Int) {
        if (sessionKey == openedSession) return
        openedSession = sessionKey
        heldToken = null
        sawHeldTokenAgain = false
        framesWithoutCode = 0
        _uiState.value = MerchantScanUiState.Scanning
    }

    /** The camera preview is on screen and its frames should be read. */
    fun setCameraActive(active: Boolean) {
        acceptingCamera = active
        if (!active) framesWithoutCode = 0
    }

    /**
     * One camera frame. [raw] is null when the frame has no QR code. Ignored
     * once the preview is gone, so a late frame cannot record a visit.
     *
     * Empty frames before the held token is seen again do not clear it. The
     * camera's first frames are often empty, and those must not turn the code
     * still in view into a second visit.
     */
    fun onPreviewCode(raw: String?) {
        if (!acceptingCamera) return
        val token = raw?.let(QrPayload::tokenOrNull)
        if (token == null) {
            if (!raw.isNullOrBlank() && _uiState.value == MerchantScanUiState.Scanning) {
                _uiState.value = MerchantScanUiState.Failed(R.string.error_qr_invalid)
                return
            }
            if (_uiState.value == MerchantScanUiState.Scanning && sawHeldTokenAgain) {
                framesWithoutCode++
                if (framesWithoutCode >= FRAMES_WITHOUT_CODE_BEFORE_NEXT_SCAN) {
                    heldToken = null
                    sawHeldTokenAgain = false
                }
            }
            return
        }
        framesWithoutCode = 0
        if (token == heldToken) {
            sawHeldTokenAgain = true
            return
        }
        submit(token)
    }

    /** A code the merchant meant to submit, including the debug test injector. */
    fun onCodeScanned(raw: String) {
        val token = QrPayload.tokenOrNull(raw)
        if (token == null) {
            if (_uiState.value == MerchantScanUiState.Scanning) {
                _uiState.value = MerchantScanUiState.Failed(R.string.error_qr_invalid)
            }
            return
        }
        submit(token)
    }

    fun onScanAgain() {
        framesWithoutCode = 0
        sawHeldTokenAgain = false
        _uiState.value = MerchantScanUiState.Scanning
    }

    private fun submit(token: String) {
        if (_uiState.value != MerchantScanUiState.Scanning) return
        _uiState.value = MerchantScanUiState.Submitting
        viewModelScope.launch {
            _uiState.value = when (val result = repository.scan(token, restaurantId)) {
                is Outcome.Success -> {
                    heldToken = token
                    sawHeldTokenAgain = false
                    framesWithoutCode = 0
                    MerchantScanUiState.Recorded
                }
                is Outcome.Failure -> {
                    heldToken = null
                    sawHeldTokenAgain = false
                    MerchantScanUiState.Failed(result.error.messageRes() ?: R.string.error_unknown)
                }
            }
        }
    }

    companion object {
        /** Frames with no code before the same token can be recorded again. */
        const val FRAMES_WITHOUT_CODE_BEFORE_NEXT_SCAN = 5

        private const val UNOPENED = Int.MIN_VALUE

        fun factory(restaurantId: String) = appViewModelFactory { container ->
            MerchantScanViewModel(container.visitScanRepository, restaurantId)
        }
    }
}
