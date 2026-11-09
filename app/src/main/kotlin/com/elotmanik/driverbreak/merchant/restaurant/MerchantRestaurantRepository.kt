package com.elotmanik.driverbreak.merchant.restaurant

import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.firebaseCall
import com.elotmanik.driverbreak.core.firebase.FirestoreCollections
import com.elotmanik.driverbreak.core.firebase.RestaurantFields
import com.elotmanik.driverbreak.core.geo.Geo
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** What the merchant enters at sign-up, with the position found from the address. */
data class RestaurantDraft(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val parkingInfo: String,
    val offerText: String,
    val offerActive: Boolean,
)

/** Creates the merchant's restaurant. The dashboard's repository reads it back. */
interface MerchantRestaurantRepository {
    /** A new document ID. The sign-up keeps it, so a retry writes the same restaurant. */
    fun newRestaurantId(): String

    /** Creates the restaurant. It always starts with `validated` false; only the admin changes it. */
    suspend fun createRestaurant(restaurantId: String, ownerUid: String, draft: RestaurantDraft): Outcome<Unit>
}

class FirestoreMerchantRestaurantRepository(
    private val firestore: FirebaseFirestore,
) : MerchantRestaurantRepository {

    private val restaurants get() = firestore.collection(FirestoreCollections.RESTAURANTS)

    override fun newRestaurantId(): String = restaurants.document().id

    override suspend fun createRestaurant(
        restaurantId: String,
        ownerUid: String,
        draft: RestaurantDraft,
    ): Outcome<Unit> =
        // Offline, the write stays queued and await() never returns. The listener
        // already shows the queued restaurant, and it syncs once back online.
        withTimeoutOrNull(CREATE_TIMEOUT_MILLIS) {
            firebaseCall {
                restaurants.document(restaurantId).set(restaurantDocument(restaurantId, ownerUid, draft)).await()
                Unit
            }
        } ?: Outcome.Failure(AppError.NETWORK)

    private companion object {
        const val CREATE_TIMEOUT_MILLIS = 15_000L
    }
}

/** Every field the rules require on create, with `validated` false. */
internal fun restaurantDocument(restaurantId: String, ownerUid: String, draft: RestaurantDraft): Map<String, Any> =
    mapOf(
        RestaurantFields.ID to restaurantId,
        RestaurantFields.OWNER_UID to ownerUid,
        RestaurantFields.NAME to draft.name,
        RestaurantFields.ADDRESS to draft.address,
        RestaurantFields.LOCATION to mapOf(
            RestaurantFields.LOCATION_GEOPOINT to GeoPoint(draft.latitude, draft.longitude),
            RestaurantFields.LOCATION_GEOHASH to Geo.geohashForLocation(draft.latitude, draft.longitude),
        ),
        RestaurantFields.PARKING_INFO to draft.parkingInfo,
        RestaurantFields.OFFER_TEXT to draft.offerText,
        RestaurantFields.OFFER_ACTIVE to draft.offerActive,
        RestaurantFields.VALIDATED to false,
        RestaurantFields.CREATED_AT to FieldValue.serverTimestamp(),
    )
