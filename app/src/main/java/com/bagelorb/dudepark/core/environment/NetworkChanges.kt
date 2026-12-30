package com.bagelorb.dudepark.core.environment

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Whether the phone has a network now. */
fun hasNetwork(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java).activeNetwork != null

/** Emits each time the phone gets another network than it had, or one after none; not for the one it has at the start. */
fun networkChanges(context: Context): Flow<Unit> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    var current = manager.activeNetwork
    val callback = object : ConnectivityManager.NetworkCallback() {
        // Also called for the network there is when this is registered.
        override fun onAvailable(network: Network) {
            if (network != current) trySend(Unit)
            current = network
        }

        override fun onLost(network: Network) {
            current = null
        }
    }
    val isWatching = try {
        manager.registerDefaultNetworkCallback(callback)
        true
    } catch (expected: SecurityException) {
        false // a bug of Android 11, which some phones have: then no change is noticed
    }
    awaitClose { if (isWatching) manager.unregisterNetworkCallback(callback) }
}
