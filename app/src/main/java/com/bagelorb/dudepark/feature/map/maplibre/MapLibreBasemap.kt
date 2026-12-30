package com.bagelorb.dudepark.feature.map.maplibre

import com.bagelorb.dudepark.feature.map.Basemap
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * The basemap of [map] is its style. Another style takes everything drawn along, so [onStyle] has to draw it again on each. The camera
 * stays, once it was moved. Main thread only.
 */
internal class MapLibreBasemap(
    private val view: MapView,
    private val map: MapLibreMap,
    private val onStyle: (Style) -> Unit,
) : Basemap {
    override var shown: Basemap.Shown? = null
        private set

    // MapLibre keeps trying by itself after a failure, and tells of each. That ends when it is given another style.
    override suspend fun load() = suspendCancellableCoroutine { waiting ->
        var onFailure: MapView.OnDidFailLoadingMapListener? = null
        fun finish() {
            onFailure?.let(view::removeOnDidFailLoadingMapListener)
            onFailure = null
            if (waiting.isActive) waiting.resume(Unit)
        }
        onFailure = MapView.OnDidFailLoadingMapListener { finish() }.also(view::addOnDidFailLoadingMapListener)
        waiting.invokeOnCancellation { onFailure?.let(view::removeOnDidFailLoadingMapListener) }
        set(Style.Builder().fromUri(MapLibreAdapter.STYLE_URL), Basemap.Shown.STREETS, ::finish)
    }

    override fun showEmpty() {
        set(Style.Builder().fromJson(EMPTY_STYLE), Basemap.Shown.EMPTY)
        // MapLibre covers the view until it has drawn a few frames of a style, which an empty one may never need.
        view.foreground = null
    }

    // A style given as text is there, or refused, when `setStyle` returns.
    override fun show(style: String): Boolean {
        set(Style.Builder().fromJson(style), Basemap.Shown.STREETS)
        return shown == Basemap.Shown.STREETS
    }

    private fun set(style: Style.Builder, kind: Basemap.Shown, onLoaded: () -> Unit = {}) = map.setStyle(style) {
        shown = kind
        onStyle(it)
        onLoaded()
    }
}

/** No sources, so nothing to load; the background is that of the streets. */
private const val EMPTY_STYLE =
    """{"version": 8, "sources": {}, "layers": [{"id": "background", "type": "background", "paint": {"background-color": "#f8f4f0"}}]}"""
