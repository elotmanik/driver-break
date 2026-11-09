package com.elotmanik.driverbreak.merchant

import com.elotmanik.driverbreak.R
import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.AuthUser
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.model.Restaurant
import com.elotmanik.driverbreak.core.model.RestaurantLocation
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardRepository
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardUiState
import com.elotmanik.driverbreak.merchant.dashboard.MerchantDashboardViewModel
import com.elotmanik.driverbreak.merchant.dashboard.MerchantOfferLimits
import com.elotmanik.driverbreak.merchant.dashboard.MerchantRestaurantsState
import com.elotmanik.driverbreak.merchant.dashboard.VisitCountUi
import com.elotmanik.driverbreak.testing.FakeAuthRepository
import com.elotmanik.driverbreak.testing.MainDispatcherRule
import com.google.firebase.firestore.GeoPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MerchantDashboardViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val auth = FakeAuthRepository(AuthUser("merchant", "marco@example.com", displayName = "Marco"))
    private val repository = FakeMerchantDashboardRepository()

    @Test
    fun noRestaurantShowsTheEmptyDashboard() {
        repository.emit(MerchantRestaurantsState.Empty)

        val state = viewModel().uiState.value

        assertTrue(state is MerchantDashboardUiState.NoRestaurant)
    }

    @Test
    fun showsTheOfferAndTheVisitCount() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        repository.counts[restaurant.id] = Outcome.Success(3)

        val card = ready(viewModel()).restaurants.single()

        assertEquals("Chez Marco", card.name)
        assertTrue(card.offerActive)
        assertEquals("café offert", card.draftOfferText)
        assertEquals(VisitCountUi.Ready(3), card.visitCount)
        assertEquals(1, repository.countCalls)
    }

    @Test
    fun aLaterSnapshotDoesNotCountVisitsAgain() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant.copy(offerActive = false))))

        val card = ready(viewModel).restaurants.single()
        assertFalse(card.offerActive)
        assertEquals(1, repository.countCalls)
    }

    @Test
    fun turningTheOfferOffSavesIt() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        viewModel.onOfferActiveChange(restaurant.id, false)

        assertEquals(listOf(restaurant.id to false), repository.activeWrites)
        assertFalse(ready(viewModel).restaurants.single().offerActive)
    }

    @Test
    fun aFailedToggleRevertsAndSaysWhatToDo() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        repository.activeResult = Outcome.Failure(AppError.NETWORK)
        val viewModel = viewModel()

        viewModel.onOfferActiveChange(restaurant.id, false)

        val state = ready(viewModel)
        assertTrue(state.restaurants.single().offerActive)
        assertEquals(R.string.error_network, state.errorRes)
    }

    @Test
    fun editingTheOfferLineDoesNotWriteUntilSave() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        viewModel.onOfferTextChange(restaurant.id, "sandwich offert")

        assertTrue(repository.textWrites.isEmpty())
        assertEquals("sandwich offert", ready(viewModel).restaurants.single().draftOfferText)
        assertTrue(ready(viewModel).restaurants.single().offerTextChanged)
    }

    @Test
    fun savingTheOfferLineTrimsAndStoresIt() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        viewModel.onOfferTextChange(restaurant.id, "  sandwich offert  ")
        viewModel.onSaveOfferText(restaurant.id)

        assertEquals(listOf(restaurant.id to "sandwich offert"), repository.textWrites)
        val card = ready(viewModel).restaurants.single()
        assertEquals("sandwich offert", card.draftOfferText)
        assertEquals("sandwich offert", card.savedOfferText)
        assertFalse(card.offerTextChanged)
    }

    @Test
    fun savingAnUnchangedOfferLineDoesNotWrite() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        viewModel.onSaveOfferText(restaurant.id)

        assertTrue(repository.textWrites.isEmpty())
    }

    @Test
    fun aFailedSaveKeepsTheDraft() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        repository.textResult = Outcome.Failure(AppError.PERMISSION_DENIED)
        val viewModel = viewModel()

        viewModel.onOfferTextChange(restaurant.id, "autre offre")
        viewModel.onSaveOfferText(restaurant.id)

        val state = ready(viewModel)
        assertEquals("autre offre", state.restaurants.single().draftOfferText)
        assertEquals("café offert", state.restaurants.single().savedOfferText)
        assertEquals(R.string.error_permission_denied, state.errorRes)
    }

    @Test
    fun pastedLineBreaksBecomeSpacesInTheDraft() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        viewModel.onOfferTextChange(restaurant.id, "sandwich\noffert")

        assertEquals("sandwich offert", ready(viewModel).restaurants.single().draftOfferText)
    }

    @Test
    fun visitCountReloadsWhenTheScreenIsVisibleAgain() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        repository.counts[restaurant.id] = Outcome.Success(1)
        val viewModel = viewModel()

        repository.counts[restaurant.id] = Outcome.Success(5)
        viewModel.onScreenVisible()

        assertEquals(2, repository.countCalls)
        assertEquals(VisitCountUi.Ready(5), ready(viewModel).restaurants.single().visitCount)
    }

    @Test
    fun offerLineIsCappedAtTheRuleLimit() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        viewModel.onOfferTextChange(restaurant.id, "a".repeat(MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH + 40))

        assertEquals(
            MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH,
            ready(viewModel).restaurants.single().draftOfferText.length,
        )
    }

    @Test
    fun anUnsavedDraftSurvivesASnapshot() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()
        viewModel.onOfferTextChange(restaurant.id, "brouillon")

        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant.copy(offerActive = false))))

        val card = ready(viewModel).restaurants.single()
        assertEquals("brouillon", card.draftOfferText)
        assertFalse(card.offerActive)
    }

    @Test
    fun clearingTheOfferLineSavesAnEmptyLine() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        val viewModel = viewModel()

        viewModel.onOfferTextChange(restaurant.id, "   ")
        viewModel.onSaveOfferText(restaurant.id)

        assertEquals(listOf(restaurant.id to ""), repository.textWrites)
    }

    @Test
    fun visitCountFailureCanBeRetried() {
        val restaurant = restaurant()
        repository.emit(MerchantRestaurantsState.Loaded(listOf(restaurant)))
        repository.counts[restaurant.id] = Outcome.Failure(AppError.NETWORK)
        val viewModel = viewModel()

        assertTrue(ready(viewModel).restaurants.single().visitCount is VisitCountUi.Failed)

        repository.counts[restaurant.id] = Outcome.Success(4)
        viewModel.onRetryVisitCount(restaurant.id)

        assertEquals(VisitCountUi.Ready(4), ready(viewModel).restaurants.single().visitCount)
    }

    @Test
    fun eachRestaurantKeepsItsOwnVisitCount() {
        val own = restaurant(id = "own", name = "Chez Marco")
        val other = restaurant(id = "other", name = "Autre")
        repository.counts[own.id] = Outcome.Success(2)
        repository.counts[other.id] = Outcome.Success(9)
        repository.emit(MerchantRestaurantsState.Loaded(listOf(other, own)))

        val cards = ready(viewModel()).restaurants

        assertEquals(listOf("Autre", "Chez Marco"), cards.map { it.name })
        assertEquals(VisitCountUi.Ready(9), cards[0].visitCount)
        assertEquals(VisitCountUi.Ready(2), cards[1].visitCount)
    }

    @Test
    fun aSignedOutSessionFailsClosed() {
        auth.signOut()

        val state = viewModel().uiState.value

        assertTrue(state is MerchantDashboardUiState.Failed)
    }

    private fun viewModel() = MerchantDashboardViewModel(auth, repository)

    private fun ready(viewModel: MerchantDashboardViewModel): MerchantDashboardUiState.Ready =
        viewModel.uiState.value as MerchantDashboardUiState.Ready

    private fun restaurant(
        id: String = "r1",
        name: String = "Chez Marco",
        offerText: String = "café offert",
        offerActive: Boolean = true,
    ) = Restaurant(
        id = id,
        ownerUid = "merchant",
        name = name,
        address = "1 rue du Test",
        location = RestaurantLocation(GeoPoint(48.85, 2.35), "u09tvw0f"),
        parkingInfo = "stationnement souvent disponible",
        offerText = offerText,
        offerActive = offerActive,
        validated = true,
        createdAt = null,
    )

    private class FakeMerchantDashboardRepository : MerchantDashboardRepository {
        private val states = MutableStateFlow<MerchantRestaurantsState>(MerchantRestaurantsState.Loading)
        var activeResult: Outcome<Unit> = Outcome.Success(Unit)
        var textResult: Outcome<Unit> = Outcome.Success(Unit)
        val activeWrites = mutableListOf<Pair<String, Boolean>>()
        val textWrites = mutableListOf<Pair<String, String>>()
        val counts = mutableMapOf<String, Outcome<Long>>()
        var countCalls = 0

        fun emit(state: MerchantRestaurantsState) {
            states.value = state
        }

        override fun observeRestaurants(ownerUid: String): Flow<MerchantRestaurantsState> = states

        override suspend fun setOfferActive(restaurantId: String, active: Boolean): Outcome<Unit> {
            activeWrites += restaurantId to active
            return activeResult
        }

        override suspend fun setOfferText(restaurantId: String, offerText: String): Outcome<Unit> {
            textWrites += restaurantId to offerText
            return textResult
        }

        override suspend fun countVisits(restaurantId: String): Outcome<Long> {
            countCalls += 1
            return counts[restaurantId] ?: Outcome.Success(0)
        }
    }
}
