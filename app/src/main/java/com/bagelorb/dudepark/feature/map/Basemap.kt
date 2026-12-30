package com.bagelorb.dudepark.feature.map

import androidx.compose.runtime.staticCompositionLocalOf
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import java.time.Duration
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What lies under everything the app draws on a map: the streets, or an empty one while those can't be had. */
interface Basemap {
    /** Null until there is one; nothing can be drawn before that. */
    val shown: Shown?

    /** Loads the streets, from what the phone kept of them or from the server. Returns once they are [shown] or that failed. */
    suspend fun load()

    /** Puts the empty one from the app in place of what there is, which always works, also when a [load] is still going on. */
    fun showEmpty()

    /** Puts the streets of [style] in place of what there is, at once, and tells whether they could be read. */
    fun show(style: String): Boolean

    enum class Shown { EMPTY, STREETS }
}

/** Where the streets come from when they weren't there at first: [download] gets their style, or null, within the time it is given. */
class BasemapServer(
    /** Each time the phone gets another network than it had, or one after none. */
    val networkChanges: Flow<Unit>,
    private val settings: SettingsAccess,
    private val download: suspend (Duration) -> String?,
) {
    /** How long a map stays blank for the streets. */
    val patience: Duration get() = seconds(settings.settings.value[SettingKeys.MAP_STREETS_PATIENCE_SECONDS])

    /** The time between two attempts while the network stays the same. */
    val retryInterval: Duration get() = seconds(settings.settings.value[SettingKeys.MAP_STREETS_RETRY_SECONDS])

    suspend fun style(): String? = download(retryInterval)

    private fun seconds(count: Int) = Duration.ofSeconds(count.toLong())
}

/** The [BasemapServer] of all maps. */
val LocalBasemapServer = staticCompositionLocalOf<BasemapServer> { error("No basemap server provided") }

/**
 * Gives [map] its streets, and until then the empty basemap, so that what is drawn on it shows. [server] is asked beside the map, which
 * therefore keeps all it shows until the streets are there. Returns when they are; to go on after a cancellation, call it again.
 */
suspend fun bringStreets(map: Basemap, server: BasemapServer) {
    if (map.shown == null) {
        withTimeoutOrNull(server.patience.toMillis()) { map.load() }
        if (map.shown == null) map.showEmpty()
    }
    if (map.shown == Basemap.Shown.STREETS) return
    coroutineScope {
        // One that comes during an attempt still counts: the attempt may have been on the network from before.
        val changes = Channel<Unit>(Channel.CONFLATED)
        val watch = launch { server.networkChanges.collect { changes.trySend(Unit) } }
        while (!map.takesStreetsOf(server)) withTimeoutOrNull(server.retryInterval.toMillis()) { changes.receive() }
        watch.cancel()
    }
}

private suspend fun Basemap.takesStreetsOf(server: BasemapServer): Boolean {
    val style = server.style() ?: return false
    return show(style).also { isRead -> if (!isRead) showEmpty() }
}
