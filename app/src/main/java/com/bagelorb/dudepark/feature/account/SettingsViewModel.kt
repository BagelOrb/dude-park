package com.bagelorb.dudepark.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.settings.CheckResult
import com.bagelorb.dudepark.core.settings.ImportResult
import com.bagelorb.dudepark.core.settings.SettingDef
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One row of the screen: a setting, its current [value] (the type's Kotlin value) and whether that is the default. */
data class SettingRow(val def: SettingDef, val value: Any?, val isDefault: Boolean)

/** The rows of one group of `defaults.json` (a section of the screen), in file order. */
data class SettingsSection(val group: String, val rows: List<SettingRow>)

/** The result of the last save or load, shown once. */
enum class SettingsMessage { Saved, SaveFailed, Loaded, LoadFailed }

data class SettingsUiState(
    val sections: List<SettingsSection>,
    val message: SettingsMessage? = null,
)

/** State and events of the Settings screen (Account › Settings): every setting of the defaults file, grouped, over the [SettingsRepository]. */
class SettingsViewModel(
    private val settings: SettingsRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val message = MutableStateFlow<SettingsMessage?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(settings.settings, message) { current, message ->
        SettingsUiState(sectionsOf(current), message)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsUiState(sectionsOf(settings.settings.value)))

    /** Sets a number or date from the text typed in its dialog; false (nothing changes) if the text is no valid value. */
    fun submit(key: String, text: String): Boolean {
        val checked = checkSettingInput(settings.settings.value.spec.def(key), text) as? CheckResult.Ok ?: return false
        return settings.set(key, checked.value)
    }

    /** Sets a switch or an enum choice. */
    fun setValue(key: String, value: Any?) {
        settings.set(key, value)
    }

    fun reset(key: String) = settings.reset(key)

    fun resetAll() = settings.resetAll()

    /** The file picker for *Save to file…* returned (null: cancelled). */
    fun saveTo(uri: String?) {
        if (uri == null) return
        viewModelScope.launch {
            val saved = withContext(ioDispatcher) { settings.exportTo(uri) }
            message.value = if (saved) SettingsMessage.Saved else SettingsMessage.SaveFailed
        }
    }

    /** The file picker for *Load from file…* returned (null: cancelled). */
    fun loadFrom(uri: String?) {
        if (uri == null) return
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { settings.importFrom(uri) }
            message.value = if (result == ImportResult.Imported) SettingsMessage.Loaded else SettingsMessage.LoadFailed
        }
    }

    fun onMessageShown() = message.update { null }

    private fun sectionsOf(current: Settings): List<SettingsSection> =
        current.spec.defs.groupBy { it.group }.map { (group, defs) ->
            SettingsSection(group, defs.map { SettingRow(it, current.value(it.key), current.isDefault(it.key)) })
        }

    companion object {
        fun factory(settings: SettingsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(settings) }
        }
    }
}
