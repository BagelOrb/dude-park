package com.bagelorb.dudepark.core.location

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.bagelorb.dudepark.domain.pins.Place
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** The phone's own address lookup ([Geocoder]), which asks its provider, mostly Google, over the network. */
class GeocoderPlaceFinder(private val context: Context, private val io: CoroutineDispatcher = Dispatchers.IO) : PlaceFinder {
    override suspend fun find(text: String): PlaceAnswer {
        if (!Geocoder.isPresent()) return PlaceAnswer.Unavailable
        val geocoder = Geocoder(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) = continuation.resume(answerOf(addresses))

                    override fun onError(errorMessage: String?) = continuation.resume(PlaceAnswer.Unavailable)
                }
                geocoder.getFromLocationName(text, 1, listener)
            }
        } else {
            withContext(io) {
                try {
                    @Suppress("DEPRECATION") // the one with a listener is of Android 13
                    answerOf(geocoder.getFromLocationName(text, 1).orEmpty())
                } catch (_: IOException) {
                    PlaceAnswer.Unavailable
                }
            }
        }
    }
}

internal fun answerOf(addresses: List<Address>): PlaceAnswer {
    val best = addresses.firstOrNull { it.hasLatitude() && it.hasLongitude() } ?: return PlaceAnswer.NotFound
    return PlaceAnswer.Found(Place(best.latitude, best.longitude), isExact = best.thoroughfare != null)
}
