package com.bagelorb.dudepark.feature.map

import androidx.compose.runtime.staticCompositionLocalOf
import com.bagelorb.dudepark.core.settings.SettingKey
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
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

/**
 * Where the streets come from when they weren't there at first: [download] gets their style, or null, as when the server is silent for
 * longer than the time it is given.
 */
class BasemapServer(
    /** Each time the phone gets another network than it had, or one after none. */
    val networkChanges: Flow<Unit>,
    private val settings: SettingsAccess,
    private val isOnline: () -> Boolean,
    private val download: suspend (Duration) -> String?,
) {
    /** Whether a map waited for it in vain and none has had its streets since. Main thread only. */
    private var isSlow = false

    /**
     * How long a map stays blank for the streets. Without a network MapLibre doesn't say that they can't be had, so then, as when the
     * server [is slow][isSlow], it is only as long as it takes to read what the phone kept.
     */
    val patience: Duration
        get() = secondsOf(
            if (isSlow || !isOnline()) SettingKeys.MAP_STREETS_BRIEF_PATIENCE_SECONDS else SettingKeys.MAP_STREETS_PATIENCE_SECONDS,
        )

    internal fun onWaitedInVain() {
        if (isOnline()) isSlow = true // else it says nothing about the server
    }

    internal fun onStreets() {
        isSlow = false
    }

    /** The time between two attempts while the network stays the same. */
    val retryInterval: Duration get() = secondsOf(SettingKeys.MAP_STREETS_RETRY_SECONDS)

    suspend fun style(): String? = download(secondsOf(SettingKeys.MAP_STREETS_TIMEOUT_SECONDS))

    private fun secondsOf(key: SettingKey<Int>) = Duration.ofSeconds(settings.settings.value[key].toLong())
}

/** The [BasemapServer] of all maps. */
val LocalBasemapServer = staticCompositionLocalOf<BasemapServer> { error("No basemap server provided") }

/**
 * Gives [map] its streets, and until then the empty basemap, so that what is drawn on it shows. [server] is asked beside the map, which
 * therefore keeps all it shows until the streets are there. Returns when they are; to go on after a cancellation, call it again.
 */
suspend fun bringStreets(map: Basemap, server: BasemapServer) {
    if (map.shown == null) {
        withTimeoutOrNull(server.patience.toMillis()) { map.load() } ?: server.onWaitedInVain()
        if (map.shown == null) map.showEmpty()
    }
    if (map.shown == Basemap.Shown.EMPTY) server.styles().first { style -> map.show(style).also { isRead -> if (!isRead) map.showEmpty() } }
    server.onStreets()
}

/** The answers of the server, asked now, at each change of the network, which ends an attempt that is going on, and each interval. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun BasemapServer.styles(): Flow<String> = networkChanges.onStart { emit(Unit) }.transformLatest {
    while (true) {
        style()?.let { emit(it) }
        delay(retryInterval.toMillis())
    }
}
