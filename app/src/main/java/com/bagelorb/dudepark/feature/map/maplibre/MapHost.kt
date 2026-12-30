package com.bagelorb.dudepark.feature.map.maplibre

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bagelorb.dudepark.feature.map.Basemap
import com.bagelorb.dudepark.feature.map.LocalBasemapServer
import com.bagelorb.dudepark.feature.map.bringStreets
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** The screen's handle on its `MapView` and, once they are loaded, its map and style. */
class MapHost internal constructor(internal val view: MapView) {
    internal var map by mutableStateOf<MapLibreMap?>(null)

    /** Another one, with nothing drawn on it yet, when the streets take the place of the empty basemap. */
    internal var style by mutableStateOf<Style?>(null)

    /** What lies under what is drawn; null until there is a [style]. */
    var basemap by mutableStateOf<Basemap.Shown?>(null)
        internal set

    /** Whether the view has a size: the camera can't be fitted before that. */
    internal var laidOut by mutableStateOf(false)

    /** The frames that the map still has to draw to take on the size of its view. */
    internal val resizeFrames = ResizeFrames()

    /** Called while the map is still there, before it is paused and, when it is left, destroyed. */
    internal var beforePause: () -> Unit = {}

    /** Has the map draw a frame, if it is there. */
    internal fun repaint() {
        if (!view.isDestroyed) map?.triggerRepaint()
    }
}

/** The [MapHost] of this composition; its view follows the lifecycle and is released when it leaves the composition. */
@Composable
fun rememberMapHost(): MapHost {
    val context = LocalContext.current
    val host = remember {
        MapLibre.getInstance(context)
        MapHost(MapView(context)).also { created ->
            created.view.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                created.laidOut = view.width > 0 && view.height > 0
                if (created.resizeFrames.onSize(view.width, view.height)) created.repaint()
            }
            created.view.addOnDidFinishRenderingFrameListener { _: Boolean, _: Double, _: Double ->
                if (created.resizeFrames.onFrame()) created.repaint()
            }
        }
    }
    MapViewLifecycle(host)
    return host
}

/** What a map gets when it is loaded: its layers, and what fingers do on it. The raw data and the parkings each have their own. */
internal interface MapContent {
    fun onMapLoaded(view: MapView, map: MapLibreMap)

    /** Adds the (empty) sources and layers. */
    fun onStyleLoaded(style: Style, context: Context)
}

/**
 * The raw data's map: the track with its [gestures] and layers, its logo and attribution [ornamentsLift] pixels up. Compose it before the
 * effects that use [host].
 */
@Composable
fun MapHostEffects(host: MapHost, gestures: MapGestures, ornamentsLift: Int = 0) {
    val tapRadiusPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }
    val content = object : MapContent {
        override fun onMapLoaded(view: MapView, map: MapLibreMap) = installGestures(view, map, tapRadiusPx, gestures)

        override fun onStyleLoaded(style: Style, context: Context) {
            MapLibreAdapter.addLayers(style, context)
            ParkPinLayer.add(style)
        }
    }
    MapContentEffects(host, content, ornamentsLift)
}

/**
 * Keeps the map's ornaments clear of the system bars and of a sheet that covers the bottom [ornamentsLift] pixels, and loads the map
 * once, with the [content] of that moment.
 */
@Composable
internal fun MapContentEffects(host: MapHost, content: MapContent, ornamentsLift: Int = 0) {
    // Edge-to-edge: the MapView sits under the status bar, so keep its compass clear of it (the control bar covers the navigation bar).
    val context = LocalContext.current
    val map = host.map
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars
    val layoutDirection = LocalLayoutDirection.current
    LaunchedEffect(map, bars, density, layoutDirection, ornamentsLift) {
        val readyMap = map ?: return@LaunchedEffect
        with(density) {
            val left = bars.getLeft(this, layoutDirection)
            val top = bars.getTop(this)
            val right = bars.getRight(this, layoutDirection)
            // The bars below the map cover the system navigation bar, so it is not under the map.
            val bottom = ornamentsLift
            val margin = MAP_CONTROL_MARGIN.roundToPx()
            val attributionStart = ATTRIBUTION_START_MARGIN.roundToPx()
            readyMap.uiSettings.setLogoMargins(left + margin, 0, 0, bottom + margin)
            readyMap.uiSettings.setAttributionMargins(left + attributionStart, 0, 0, bottom + margin)
            readyMap.uiSettings.setCompassMargins(0, top + margin, right + margin, 0)
        }
    }

    LaunchedEffect(host.view) {
        host.view.getMapAsync { loaded ->
            loaded.uiSettings.isAttributionEnabled = true
            loaded.uiSettings.isLogoEnabled = true
            content.onMapLoaded(host.view, loaded)
            host.map = loaded
        }
    }

    val server = LocalBasemapServer.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(map, server, lifecycle) {
        val readyMap = map ?: return@LaunchedEffect
        val basemap = MapLibreBasemap(host, readyMap) { loadedStyle ->
            content.onStyleLoaded(loadedStyle, context)
            host.style = loadedStyle
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { bringStreets(basemap, server) }
    }
}

/** The map itself. */
@Composable
fun MapHostView(host: MapHost, modifier: Modifier = Modifier) {
    AndroidView(factory = { host.view }, modifier = modifier)
}

/** Forwards the lifecycle of the host to [mapView], as MapLibre requires, and releases it when it leaves the composition. */
@Composable
private fun MapViewLifecycle(host: MapHost) {
    val mapView = host.view
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    DisposableEffect(lifecycle, mapView) {
        val forwarder = MapViewForwarder(mapView) { host.beforePause() }
        val observer = LifecycleEventObserver { _, event -> forwarder.onEvent(event) }
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            override fun onLowMemory() = mapView.onLowMemory()

            @Deprecated("Superseded by onLowMemory for our purposes")
            override fun onTrimMemory(level: Int) = Unit
        }
        lifecycle.addObserver(observer)
        context.registerComponentCallbacks(callbacks)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterComponentCallbacks(callbacks)
            forwarder.release()
        }
    }
}

/**
 * Calls the [MapView] lifecycle methods in order, each at most once per cycle, so [release] can finish a
 * lifecycle that the composition left before the owner did (e.g. a screen popped from the back stack).
 */
private class MapViewForwarder(private val mapView: MapView, private val beforePause: () -> Unit) {
    private var created = false
    private var started = false
    private var resumed = false

    fun onEvent(event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_CREATE -> if (!created) {
                mapView.onCreate(null as Bundle?)
                created = true
            }
            Lifecycle.Event.ON_START -> if (!started) {
                mapView.onStart()
                started = true
            }
            Lifecycle.Event.ON_RESUME -> if (!resumed) {
                mapView.onResume()
                resumed = true
            }
            Lifecycle.Event.ON_PAUSE -> pause()
            Lifecycle.Event.ON_STOP -> stop()
            Lifecycle.Event.ON_DESTROY -> release()
            else -> Unit
        }
    }

    fun release() {
        pause()
        stop()
        if (created) {
            mapView.onDestroy()
            created = false
        }
    }

    private fun pause() {
        if (resumed) {
            beforePause()
            mapView.onPause()
            resumed = false
        }
    }

    private fun stop() {
        if (started) {
            mapView.onStop()
            started = false
        }
    }
}

private val MAP_CONTROL_MARGIN = 8.dp

/** Room for the logo that MapLibre puts left of the attribution button. */
private val ATTRIBUTION_START_MARGIN = 92.dp
