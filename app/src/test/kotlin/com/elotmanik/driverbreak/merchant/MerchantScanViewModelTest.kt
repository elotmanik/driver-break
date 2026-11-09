package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.merchant.scan.MerchantScanUiState
import com.elotmanik.driverbreak.merchant.scan.MerchantScanViewModel
import com.elotmanik.driverbreak.merchant.scan.VisitScanRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MerchantScanViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeVisitScanRepository()

    @Test
    fun aScannedTokenRecordsTheVisitForThisRestaurant() {
        val viewModel = viewModel()

        viewModel.onCodeScanned("  $TOKEN\n")

        assertEquals(listOf(TOKEN to RESTAURANT), repository.calls)
        assertEquals(MerchantScanUiState.Recorded, viewModel.uiState.value)
    }

    @Test
    fun aCodeThatIsNotADriverBreakCodeIsRejectedBeforeTheCall() {
        val viewModel = viewModel()

        viewModel.onCodeScanned("https://example.test/not-ours")

        assertTrue(repository.calls.isEmpty())
        assertEquals(MerchantScanUiState.Failed(R.string.error_qr_invalid), viewModel.uiState.value)
    }

    @Test
    fun anUnknownTokenShowsWhatTheMerchantCanDo() {
        repository.result = Outcome.Failure(AppError.QR_NOT_FOUND)
        val viewModel = viewModel()

        viewModel.onCodeScanned(TOKEN)

        assertEquals(MerchantScanUiState.Failed(R.string.error_qr_not_found), viewModel.uiState.value)
    }

    @Test
    fun aRestaurantThatIsNotValidatedShowsThat() {
        repository.result = Outcome.Failure(AppError.RESTAURANT_NOT_VALIDATED)
        val viewModel = viewModel()

        viewModel.onCodeScanned(TOKEN)

        assertEquals(MerchantScanUiState.Failed(R.string.error_restaurant_not_validated), viewModel.uiState.value)
    }

    @Test
    fun aSecondCodeWhileTheFirstIsStillInFrameDoesNotRecordAnotherVisit() {
        val viewModel = viewModel()
        viewModel.setCameraActive(true)
        viewModel.onPreviewCode(TOKEN)
        viewModel.onScanAgain()

        repeat(10) { viewModel.onPreviewCode(null) }
        viewModel.onPreviewCode(TOKEN)

        assertEquals(1, repository.calls.size)
        assertEquals(MerchantScanUiState.Scanning, viewModel.uiState.value)
    }

    @Test
    fun theSameCodeCanBeRecordedAgainOnceItLeftTheFrame() {
        val viewModel = viewModel()
        viewModel.setCameraActive(true)
        viewModel.onPreviewCode(TOKEN)
        viewModel.onScanAgain()
        viewModel.onPreviewCode(TOKEN)
        repeat(MerchantScanViewModel.FRAMES_WITHOUT_CODE_BEFORE_NEXT_SCAN) {
            viewModel.onPreviewCode(null)
        }

        viewModel.onPreviewCode(TOKEN)

        assertEquals(2, repository.calls.size)
        assertEquals(MerchantScanUiState.Recorded, viewModel.uiState.value)
    }

    @Test
    fun aDifferentCodeIsRecordedWithoutWaiting() {
        val viewModel = viewModel()
        viewModel.setCameraActive(true)
        viewModel.onPreviewCode(TOKEN)
        viewModel.onScanAgain()

        viewModel.onPreviewCode(OTHER_TOKEN)

        assertEquals(listOf(TOKEN to RESTAURANT, OTHER_TOKEN to RESTAURANT), repository.calls)
    }

    @Test
    fun aFrameAfterTheCameraIsGoneDoesNotRecordAVisit() {
        val viewModel = viewModel()
        viewModel.setCameraActive(true)
        viewModel.setCameraActive(false)

        viewModel.onPreviewCode(TOKEN)

        assertTrue(repository.calls.isEmpty())
        assertEquals(MerchantScanUiState.Scanning, viewModel.uiState.value)
    }

    @Test
    fun openingTheScreenAgainStartsANewSession() {
        val viewModel = viewModel()
        viewModel.onOpen(1)
        viewModel.onCodeScanned(TOKEN)

        viewModel.onOpen(1)
        assertEquals(MerchantScanUiState.Recorded, viewModel.uiState.value)

        viewModel.onOpen(2)
        assertEquals(MerchantScanUiState.Scanning, viewModel.uiState.value)
        viewModel.onCodeScanned(TOKEN)
        assertEquals(2, repository.calls.size)
    }

    @Test
    fun aRejectedCodeStaysInFrameWithoutAnotherCallUntilItLeaves() {
        repository.result = Outcome.Failure(AppError.QR_NOT_FOUND)
        val viewModel = viewModel()
        viewModel.setCameraActive(true)
        viewModel.onPreviewCode(TOKEN)
        viewModel.onScanAgain()
        repeat(10) { viewModel.onPreviewCode(null) }

        viewModel.onPreviewCode(TOKEN)

        assertEquals(1, repository.calls.size)
        assertEquals(MerchantScanUiState.Scanning, viewModel.uiState.value)
        repeat(MerchantScanViewModel.FRAMES_WITHOUT_CODE_BEFORE_NEXT_SCAN) {
            viewModel.onPreviewCode(null)
        }
        repository.result = Outcome.Success("visit-2")
        viewModel.onPreviewCode(TOKEN)
        assertEquals(2, repository.calls.size)
        assertEquals(MerchantScanUiState.Recorded, viewModel.uiState.value)
    }

    @Test
    fun anInvalidCodeIsShownOnceUntilItLeavesTheFrame() {
        val viewModel = viewModel()
        viewModel.setCameraActive(true)
        val menu = "https://menu.example/qr"

        viewModel.onPreviewCode(menu)
        assertEquals(MerchantScanUiState.Failed(R.string.error_qr_invalid), viewModel.uiState.value)
        viewModel.onScanAgain()
        repeat(10) { viewModel.onPreviewCode(null) }
        viewModel.onPreviewCode(menu)
        assertEquals(MerchantScanUiState.Scanning, viewModel.uiState.value)

        repeat(MerchantScanViewModel.FRAMES_WITHOUT_CODE_BEFORE_NEXT_SCAN) {
            viewModel.onPreviewCode(null)
        }
        viewModel.onPreviewCode(menu)
        assertEquals(MerchantScanUiState.Failed(R.string.error_qr_invalid), viewModel.uiState.value)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun aFailedScanCanBeTriedAgain() {
        repository.result = Outcome.Failure(AppError.NETWORK)
        val viewModel = viewModel()
        viewModel.onCodeScanned(TOKEN)
        repository.result = Outcome.Success("visit-2")

        viewModel.onScanAgain()
        viewModel.onCodeScanned(TOKEN)

        assertEquals(MerchantScanUiState.Recorded, viewModel.uiState.value)
        assertEquals(2, repository.calls.size)
    }

    private fun viewModel() = MerchantScanViewModel(repository, RESTAURANT)

    private class FakeVisitScanRepository : VisitScanRepository {
        var result: Outcome<String> = Outcome.Success("visit-1")
        val calls = mutableListOf<Pair<String, String>>()

        override suspend fun scan(qrToken: String, restaurantId: String): Outcome<String> {
            calls += qrToken to restaurantId
            return result
        }
    }

    private companion object {
        const val RESTAURANT = "chez-marco"
        const val TOKEN = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQ"
        const val OTHER_TOKEN = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefg"
    }
}
