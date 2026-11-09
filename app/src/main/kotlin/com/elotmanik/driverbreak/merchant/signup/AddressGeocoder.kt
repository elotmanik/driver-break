package com.elotmanik.driverbreak.merchant.signup

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume

/** The position of an address. */
sealed interface GeocodeResult {
    data class Found(val latitude: Double, val longitude: Double) : GeocodeResult

    /** The geocoder answered, but knows no such address. */
    data object NotFound : GeocodeResult

    /** No geocoder on the phone, no network or no answer in time. */
    data object Unavailable : GeocodeResult
}

/** Turns the address the merchant typed into the position drivers search on. */
interface AddressGeocoder {
    suspend fun locate(address: String): GeocodeResult
}

/** [Geocoder], which needs the network and a geocoding service on the phone. */
class AndroidAddressGeocoder(private val context: Context) : AddressGeocoder {

    override suspend fun locate(address: String): GeocodeResult {
        if (!Geocoder.isPresent()) return GeocodeResult.Unavailable
        val geocoder = Geocoder(context, Locale.getDefault())
        return withTimeoutOrNull(TIMEOUT_MILLIS) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                locateAsync(geocoder, address)
            } else {
                locateBlocking(geocoder, address)
            }
        } ?: GeocodeResult.Unavailable
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun locateAsync(geocoder: Geocoder, address: String): GeocodeResult =
        suspendCancellableCoroutine { continuation ->
            geocoder.getFromLocationName(
                address,
                MAX_RESULTS,
                object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (continuation.isActive) continuation.resume(resultOf(addresses))
                    }

                    override fun onError(errorMessage: String?) {
                        if (continuation.isActive) continuation.resume(GeocodeResult.Unavailable)
                    }
                },
            )
        }

    @Suppress("DEPRECATION")
    private suspend fun locateBlocking(geocoder: Geocoder, address: String): GeocodeResult =
        withContext(Dispatchers.IO) {
            try {
                resultOf(geocoder.getFromLocationName(address, MAX_RESULTS).orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                GeocodeResult.Unavailable
            } catch (e: IllegalArgumentException) {
                GeocodeResult.NotFound
            }
        }

    private fun resultOf(addresses: List<Address>): GeocodeResult =
        addresses.firstOrNull { it.hasLatitude() && it.hasLongitude() }
            ?.let { GeocodeResult.Found(it.latitude, it.longitude) }
            ?: GeocodeResult.NotFound

    private companion object {
        const val MAX_RESULTS = 1
        const val TIMEOUT_MILLIS = 15_000L
    }
}
