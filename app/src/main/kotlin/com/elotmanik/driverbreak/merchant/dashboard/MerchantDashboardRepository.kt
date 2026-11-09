package com.elotmanik.driverbreak.merchant.dashboard

import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.firebaseCall
import com.elotmanik.driverbreak.core.data.toAppError
import com.elotmanik.driverbreak.core.firebase.FirestoreCollections
import com.elotmanik.driverbreak.core.firebase.RestaurantFields
import com.elotmanik.driverbreak.core.firebase.VisitFields
import com.elotmanik.driverbreak.core.model.Restaurant
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Restaurants the signed-in merchant owns. An empty result is trusted only once the server confirms it. */
sealed interface MerchantRestaurantsState {
    data object Loading : MerchantRestaurantsState

    data object Empty : MerchantRestaurantsState

    data class Loaded(val restaurants: List<Restaurant>) : MerchantRestaurantsState

    data class Failed(val error: AppError) : MerchantRestaurantsState
}

/** Offer line length enforced by `validRestaurantFields` in firestore.rules. */
object MerchantOfferLimits {
    const val MAX_OFFER_TEXT_LENGTH = 200
}

/**
 * The merchant's restaurants and the visit count for each one.
 *
 * Visit reads: a merchant may read visits only for a restaurant they own
 * (`firestore.rules`, `visits`). Firestore applies that rule to count queries
 * as well as document reads, so the rules cannot allow the count and refuse
 * the documents. The dashboard asks only for the count, filtered by
 * `restaurantId`, and does not download the visit documents.
 */
interface MerchantDashboardRepository {
    fun observeRestaurants(ownerUid: String): Flow<MerchantRestaurantsState>

    suspend fun setOfferActive(restaurantId: String, active: Boolean): Outcome<Unit>

    suspend fun setOfferText(restaurantId: String, offerText: String): Outcome<Unit>

    suspend fun countVisits(restaurantId: String): Outcome<Long>
}

class FirestoreMerchantDashboardRepository(
    private val firestore: FirebaseFirestore,
) : MerchantDashboardRepository {

    override fun observeRestaurants(ownerUid: String): Flow<MerchantRestaurantsState> = callbackFlow {
        trySend(MerchantRestaurantsState.Loading)
        val registration = firestore.collection(FirestoreCollections.RESTAURANTS)
            .whereEqualTo(RestaurantFields.OWNER_UID, ownerUid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                val state = when {
                    error != null -> MerchantRestaurantsState.Failed(error.toAppError())
                    snapshot == null -> MerchantRestaurantsState.Loading
                    else -> restaurantsStateOf(
                        documents = snapshot.documents.map { it.data },
                        fromCache = snapshot.metadata.isFromCache,
                    )
                }
                trySend(state)
            }
        awaitClose { registration.remove() }
    }

    override suspend fun setOfferActive(restaurantId: String, active: Boolean): Outcome<Unit> =
        timedWrite {
            firestore.collection(FirestoreCollections.RESTAURANTS).document(restaurantId)
                .update(RestaurantFields.OFFER_ACTIVE, active)
                .await()
        }

    override suspend fun setOfferText(restaurantId: String, offerText: String): Outcome<Unit> {
        val text = when (val normalized = normalizeOfferText(offerText)) {
            is Outcome.Success -> normalized.value
            is Outcome.Failure -> return normalized
        }
        return timedWrite {
            firestore.collection(FirestoreCollections.RESTAURANTS).document(restaurantId)
                .update(RestaurantFields.OFFER_TEXT, text)
                .await()
        }
    }

    override suspend fun countVisits(restaurantId: String): Outcome<Long> =
        withTimeoutOrNull(WRITE_TIMEOUT_MILLIS) {
            firebaseCall {
                firestore.collection(FirestoreCollections.VISITS)
                    .whereEqualTo(VisitFields.RESTAURANT_ID, restaurantId)
                    .count()
                    .get(AggregateSource.SERVER)
                    .await()
                    .count
            }
        } ?: Outcome.Failure(AppError.NETWORK)

    /**
     * Offline, Firestore queues the update and [await] does not return. Stop
     * waiting and report [AppError.NETWORK]. The queued write can still sync
     * when the connection returns, and the restaurant listener then shows it.
     * Until that snapshot arrives, the screen drops its optimistic value, so
     * the offer can look unchanged and then update on its own.
     */
    private suspend fun timedWrite(block: suspend () -> Unit): Outcome<Unit> =
        withTimeoutOrNull(WRITE_TIMEOUT_MILLIS) { firebaseCall { block() } }
            ?: Outcome.Failure(AppError.NETWORK)

    private companion object {
        const val WRITE_TIMEOUT_MILLIS = 15_000L
    }
}

/**
 * Maps a restaurants query to a [MerchantRestaurantsState]. An empty cache is
 * not "no restaurant": the server may still hold one, so the state stays
 * [MerchantRestaurantsState.Loading] until the server answers.
 */
internal fun restaurantsStateOf(
    documents: List<Map<String, Any?>?>,
    fromCache: Boolean,
): MerchantRestaurantsState {
    if (documents.isEmpty()) {
        return if (fromCache) MerchantRestaurantsState.Loading else MerchantRestaurantsState.Empty
    }
    val restaurants = documents.map { data ->
        data?.let(Restaurant::fromFirestore) ?: return MerchantRestaurantsState.Failed(AppError.UNKNOWN)
    }
    return MerchantRestaurantsState.Loaded(restaurants)
}

private val OFFER_LINE_BREAK = Regex("\\R")

/** One visible line: pasted breaks become spaces. The draft is not trimmed, so a trailing space can still be typed. */
internal fun offerTextDraft(raw: String): String =
    singleOfferLine(raw).takeOfferLine(MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH)

/** Trims the offer line. Rejects a line the security rules would deny. */
internal fun normalizeOfferText(raw: String): Outcome<String> {
    val text = singleOfferLine(raw).trim()
    if (text.length > MerchantOfferLimits.MAX_OFFER_TEXT_LENGTH) {
        return Outcome.Failure(AppError.OFFER_TEXT_TOO_LONG)
    }
    return Outcome.Success(text)
}

private fun singleOfferLine(raw: String): String = raw.replace(OFFER_LINE_BREAK, " ")

/**
 * Keeps at most [maxLength] UTF-16 code units, and never ends on the first half
 * of an emoji. [String.take] can split a surrogate pair.
 */
private fun String.takeOfferLine(maxLength: Int): String {
    if (length <= maxLength) return this
    val end = if (Character.isHighSurrogate(this[maxLength - 1])) maxLength - 1 else maxLength
    return substring(0, end)
}
