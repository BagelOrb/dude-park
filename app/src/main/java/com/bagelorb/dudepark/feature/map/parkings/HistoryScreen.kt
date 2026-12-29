package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.parkings.ParkingFinder
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.parkings.isGuess
import com.bagelorb.dudepark.feature.map.pinLooksOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HistoryUiState(
    /** Null until they have been read. */
    val parkings: List<Parking>? = null,
    /** Which of them are parked now. */
    val parked: Set<ParkingSource> = emptySet(),
    val looks: Map<Transport, PinLook>,
    /** Whether guesses are among the [parkings]; null when there are none. */
    val showsGuesses: Boolean? = null,
)

/** Every parking there ever was, those that are only a guess if the user wants them: at first as on the home screen. */
class HistoryViewModel(parkings: ParkingFinder, settings: SettingsAccess) : ViewModel() {
    private val showsGuesses = MutableStateFlow(settings.settings.value[SettingKeys.PINS_SHOW_GUESSES])

    val uiState: StateFlow<HistoryUiState> =
        combine(parkings.history, parkings.current, settings.settings, showsGuesses) { history, current, now, showsGuesses ->
            val hasGuesses = history.any { it.isGuess }
            HistoryUiState(
                history.filter { showsGuesses || !it.isGuess },
                current.parkings.filter { it.leftMillis == null }.map { it.source }.toSet(), pinLooksOf(now),
                showsGuesses.takeIf { hasGuesses },
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, HistoryUiState(looks = pinLooksOf(settings.settings.value)))

    fun showGuesses(isShown: Boolean) {
        showsGuesses.value = isShown
    }
}

/** The parkings, the newest first; each opens its details. */
@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onParking: (ParkingSource) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HistoryContent(state, onParking, viewModel::showGuesses, modifier)
}

@Composable
internal fun HistoryContent(
    state: HistoryUiState,
    onParking: (ParkingSource) -> Unit,
    onShowGuesses: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val parkings = state.parkings ?: return
    Column(modifier.fillMaxSize()) {
        state.showsGuesses?.let { isShown ->
            FilterChip(
                selected = isShown,
                onClick = { onShowGuesses(!isShown) },
                label = { Text(stringResource(R.string.history_guesses)) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (parkings.isEmpty()) {
            // Then those there are, are hidden.
            val text = if (state.showsGuesses == null) R.string.history_empty else R.string.history_only_guesses
            Text(stringResource(text), Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(parkings) { parking ->
                ListItem(
                    headlineContent = { Text(momentText(parking.timeMillis)) },
                    supportingContent = { Text(nameText(parking) + endText(parking, isParked = parking.source in state.parked)) },
                    leadingContent = { PinBadge(parking.look(state.looks), isFaded = parking.leftMillis != null) },
                    modifier = Modifier.clickable { onParking(parking.source) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun endText(parking: Parking, isParked: Boolean): String {
    val left = parking.leftMillis
    return when {
        isParked -> " · " + stringResource(R.string.history_parked_now)
        left != null -> " · " + stringResource(R.string.history_left, momentText(left))
        else -> ""
    }
}
