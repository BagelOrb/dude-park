package com.bagelorb.dudepark.feature.map.parkings

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.location.PlaceAnswer

/**
 * Looks up an address or a named place, to lie over [map]. It says when there is no such place; going to the one that is found is up to
 * the screen. Dragging the map ends the search.
 */
@Composable
internal fun PlaceSearchField(viewModel: PlaceSearchViewModel, map: ParkingMapState, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    LaunchedEffect(state.answer) {
        val problem = when (state.answer) {
            PlaceAnswer.NotFound -> R.string.place_search_not_found
            PlaceAnswer.Unavailable -> R.string.place_search_unavailable
            is PlaceAnswer.Found, null -> return@LaunchedEffect
        }
        Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
        viewModel.onAnswered()
    }
    DisposableEffect(viewModel, map) {
        val stop = viewModel::stop
        map.panListeners += stop
        onDispose { map.panListeners -= stop }
    }
    val search = {
        focus.clearFocus() // closes the keyboard, which leaves little of the map
        onSearch()
        viewModel.search()
    }
    TextField(
        value = state.text,
        onValueChange = viewModel::edit,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.place_search_hint), maxLines = 1) },
        leadingIcon = { IconButton(onClick = search) { Icon(Icons.Filled.Search, stringResource(R.string.place_search)) } },
        trailingIcon = {
            if (state.isSearching) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else if (state.text.isNotEmpty()) {
                IconButton(onClick = { viewModel.edit("") }) { Icon(Icons.Filled.Close, stringResource(R.string.place_search_clear)) }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }),
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
    )
}
