package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.location.PlaceAnswer
import com.bagelorb.dudepark.core.location.PlaceFinder
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaceSearchUiState(
    val text: String = "",
    val isSearching: Boolean = false,
    /** What came of the search. The screen should act on it once, then call [PlaceSearchViewModel.onAnswered]. */
    val answer: PlaceAnswer? = null,
)

/** The field above a map that brings it to an address or a named place. */
class PlaceSearchViewModel(private val finder: PlaceFinder, private val settings: SettingsAccess) : ViewModel() {
    /** How wide a map is that shows the surroundings of a place. */
    val mapMeters: Int get() = settings.settings.value[SettingKeys.PINS_ADD_MAP_METERS]

    private val state = MutableStateFlow(PlaceSearchUiState())
    val uiState: StateFlow<PlaceSearchUiState> = state.asStateFlow()

    private var search: Job? = null

    fun edit(text: String) = state.update { it.copy(text = text) }

    /** Looks up the text; a search that still runs is dropped. */
    fun search() {
        stop()
        val text = state.value.text.trim().ifEmpty { return }
        state.update { it.copy(isSearching = true) }
        search = viewModelScope.launch {
            val answer = finder.find(text)
            state.update { it.copy(isSearching = false, answer = answer) }
        }
    }

    /** The user pointed out another place meanwhile, so an answer that comes later must not move the map. */
    fun stop() {
        search?.cancel()
        state.update { it.copy(isSearching = false, answer = null) }
    }

    /** The next one to look for a place begins with an empty field. */
    fun clear() {
        stop()
        edit("")
    }

    fun onAnswered() = state.update { it.copy(answer = null) }
}
