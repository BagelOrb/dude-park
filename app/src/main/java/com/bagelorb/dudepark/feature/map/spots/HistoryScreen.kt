package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.spots.SpotFinder
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.pinLooksOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HistoryUiState(
    /** Null until they have been read. */
    val spots: List<ParkingSpot>? = null,
    /** Which of them are parked now. */
    val parked: Set<SpotSource> = emptySet(),
    val looks: Map<Transport, PinLook>,
)

/** Every parking spot there ever was. */
class HistoryViewModel(spots: SpotFinder, settings: SettingsAccess) : ViewModel() {
    val uiState: StateFlow<HistoryUiState> = combine(spots.history, spots.current, settings.settings) { history, current, now ->
        HistoryUiState(history, current.parked.map { it.source }.toSet(), pinLooksOf(now))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HistoryUiState(looks = pinLooksOf(settings.settings.value)))
}

/** The parking spots, the newest first; each opens its details. */
@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onSpot: (SpotSource) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HistoryContent(state, onSpot, modifier)
}

@Composable
internal fun HistoryContent(state: HistoryUiState, onSpot: (SpotSource) -> Unit, modifier: Modifier = Modifier) {
    val spots = state.spots ?: return
    if (spots.isEmpty()) {
        Text(stringResource(R.string.history_empty), modifier.padding(16.dp))
        return
    }
    LazyColumn(modifier.fillMaxSize()) {
        items(spots) { spot ->
            val look = spot.look(state.looks)
            ListItem(
                headlineContent = { Text(momentText(spot.timeMillis)) },
                supportingContent = { Text(stringResource(kindOf(spot)) + endText(spot, isParked = spot.source in state.parked)) },
                leadingContent = { Icon(painterResource(look.icon.drawable), contentDescription = null, tint = Color(look.color.argb)) },
                modifier = Modifier.clickable { onSpot(spot.source) },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun endText(spot: ParkingSpot, isParked: Boolean): String {
    val left = spot.leftMillis
    return when {
        isParked -> " · " + stringResource(R.string.history_parked_now)
        left != null -> " · " + stringResource(R.string.history_left, momentText(left))
        else -> ""
    }
}
