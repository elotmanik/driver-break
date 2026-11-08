package com.elotmanik.driverbreak.driver.search

import com.elotmanik.driverbreak.core.data.AppError
import com.elotmanik.driverbreak.core.data.Outcome
import com.elotmanik.driverbreak.core.data.firebaseCall
import com.elotmanik.driverbreak.core.firebase.FirestoreCollections
import com.elotmanik.driverbreak.core.firebase.RestaurantFields
import com.elotmanik.driverbreak.core.model.Restaurant
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Finds the nearest validated partner with an active offer, 200 to 500 meters away. */
interface PartnerSearchRepository {
    /**
     * [Outcome.Success] with null means the query worked and nobody is in range.
     * The position is used for the query only. It is not stored or logged.
     */
    suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?>
}

class FirestorePartnerSearchRepository(
    private val firestore: FirebaseFirestore,
) : PartnerSearchRepository {

    private val search = PartnerSearch { start, end ->
        firestore.collection(FirestoreCollections.RESTAURANTS)
            .whereEqualTo(RestaurantFields.VALIDATED, true)
            .whereEqualTo(RestaurantFields.OFFER_ACTIVE, true)
            .whereGreaterThanOrEqualTo(RestaurantFields.LOCATION_GEOHASH_PATH, start)
            .whereLessThanOrEqualTo(RestaurantFields.LOCATION_GEOHASH_PATH, end)
            .get()
            .await()
            .documents
            .mapNotNull { snapshot -> snapshot.data?.let(Restaurant::fromFirestore) }
    }

    override suspend fun findNearestPartner(latitude: Double, longitude: Double): Outcome<PartnerMatch?> {
        val outcome = withTimeoutOrNull(SEARCH_TIMEOUT_MILLIS) {
            firebaseCall { search.findNearest(latitude, longitude) }
        }
        return outcome ?: Outcome.Failure(AppError.NETWORK)
    }

    private companion object {
        const val SEARCH_TIMEOUT_MILLIS = 15_000L
    }
}
