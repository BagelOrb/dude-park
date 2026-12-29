package com.bagelorb.dudepark.feature.map.parkings

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.feature.map.GeoPoint

/**
 * Brings [map] to where the phone is, close up or, when it [keepsZoom], at the zoom it has; [onLocate] is told that it was asked for.
 * Dragging the map ends the search, and so does another value of [about], which is what the map is about.
 */
@Composable
internal fun MyLocationButton(
    viewModel: MyLocationViewModel,
    map: ParkingMapState,
    modifier: Modifier = Modifier,
    about: Any? = null,
    keepsZoom: Boolean = false,
    onLocate: () -> Unit = {},
) {
    DisposableEffect(viewModel, map) {
        val stop = viewModel::stop
        map.panListeners += stop
        onDispose { map.panListeners -= stop }
    }
    MyLocationButton(viewModel, if (keepsZoom) map::centreOn else map::closeUpOn, modifier, about, onLocate)
}

/**
 * Looks for the phone; [onFound] gets where it is, maybe twice: the newest loc there is and then a new one. The search ends when the button
 * is gone or [about], which is what the map is about, changes. The dot in its circle is missing while the phone is looked for.
 */
@Composable
internal fun MyLocationButton(
    viewModel: MyLocationViewModel,
    onFound: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
    about: Any? = null,
    onLocate: () -> Unit = {},
) {
    val currentOnFound by rememberUpdatedState(onFound)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LocationPermission(state.permissionPromptPending, viewModel::onPermissionPromptShown, viewModel::onPermissionResult)
    LaunchedEffect(viewModel, context) {
        viewModel.answers.collect { answer ->
            when (answer) {
                is MyLocationAnswer.Found -> currentOnFound(GeoPoint(answer.loc.latitude, answer.loc.longitude))
                is MyLocationAnswer.Problem -> Toast.makeText(context, textOf(answer), Toast.LENGTH_LONG).show()
            }
        }
    }
    DisposableEffect(viewModel, about) {
        onDispose { viewModel.stop() }
    }
    val locate = {
        onLocate()
        viewModel.locate()
    }
    FilledTonalIconButton(onClick = locate, modifier) {
        Icon(
            painterResource(if (state.isSearching) R.drawable.ic_location_searching else R.drawable.ic_my_location),
            contentDescription = stringResource(if (state.isSearching) R.string.my_location_searching else R.string.my_location),
        )
    }
}

private fun textOf(problem: MyLocationAnswer.Problem): Int = when (problem) {
    MyLocationAnswer.Problem.DENIED -> R.string.my_location_denied
    MyLocationAnswer.Problem.APPROXIMATE_ONLY -> R.string.gps_status_approximate_only
    MyLocationAnswer.Problem.GPS_OFF -> R.string.my_location_gps_off
    MyLocationAnswer.Problem.NOT_FOUND -> R.string.my_location_not_found
}

/** Where the newest of [locs] is. */
internal fun newestOf(vararg locs: Loc?): GeoPoint? =
    locs.filterNotNull().maxByOrNull { it.time }?.let { GeoPoint(it.latitude, it.longitude) }

/** Shows the system permission dialog when it [isPending]. */
@Composable
internal fun LocationPermission(isPending: Boolean, onShown: () -> Unit, onResult: () -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onResult() }
    LaunchedEffect(isPending) {
        if (!isPending) return@LaunchedEffect
        onShown()
        launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}
