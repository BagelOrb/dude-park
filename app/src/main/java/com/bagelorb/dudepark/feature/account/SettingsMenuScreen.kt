package com.bagelorb.dudepark.feature.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.ui.SubScreen

/** Where the settings menu leads. */
class SettingsMenuLinks(
    val onParking: () -> Unit,
    val onTracking: () -> Unit,
    val onData: () -> Unit,
    val onAdvanced: () -> Unit,
    val onAbout: () -> Unit,
)

/** The settings: a menu of what they are about. What concerns all of them at once is in the overflow menu. */
@Composable
fun SettingsMenuScreen(viewModel: SettingsViewModel, links: SettingsMenuLinks, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val message = state.message?.let { stringResource(it.textRes()) }
    LaunchedEffect(state.message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            viewModel.onMessageShown()
        }
    }
    SubScreen(stringResource(R.string.settings_title), onBack, actions = { AllSettingsMenu(viewModel) }, { SnackbarHost(snackbar) }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            LinkEntry(R.string.settings_page_parking, R.string.settings_page_parking_summary, links.onParking)
            LinkEntry(R.string.settings_page_tracking, R.string.settings_page_tracking_summary, links.onTracking)
            LinkEntry(R.string.settings_page_data, R.string.settings_page_data_summary, links.onData)
            LinkEntry(R.string.settings_page_advanced, R.string.settings_page_advanced_summary, links.onAdvanced)
            LinkEntry(R.string.account_menu_about, R.string.settings_page_about_summary, links.onAbout)
        }
    }
}

/** Reset all, save to a file, load from a file. */
@Composable
private fun AllSettingsMenu(viewModel: SettingsViewModel) {
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        viewModel.saveTo(it?.toString())
    }
    val loadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { viewModel.loadFrom(it?.toString()) }
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.settings_menu))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            @Composable
            fun entry(text: Int, onClick: () -> Unit) = DropdownMenuItem(text = { Text(stringResource(text)) }, onClick = {
                isOpen = false
                onClick()
            })
            entry(R.string.settings_reset_all, viewModel::resetAll)
            entry(R.string.settings_save_to_file) { saveLauncher.launch(SETTINGS_FILE_NAME) }
            entry(R.string.settings_load_from_file) { loadLauncher.launch(arrayOf("*/*")) }
        }
    }
}

private const val SETTINGS_FILE_NAME = "dudepark-settings.json"

private fun SettingsMessage.textRes() = when (this) {
    SettingsMessage.Saved -> R.string.settings_saved
    SettingsMessage.SaveFailed -> R.string.settings_save_failed
    SettingsMessage.Loaded -> R.string.settings_loaded
    SettingsMessage.LoadFailed -> R.string.settings_load_failed
}

/** Where developer mode leads. */
class DeveloperLinks(
    val onRawData: () -> Unit,
    val onMapSettings: () -> Unit,
    val onGpsCheck: () -> Unit,
    val onBattery: () -> Unit,
)

/** What developer mode adds above the advanced settings; nothing while it is off. */
@Composable
fun DeveloperEntries(state: SettingsUiState, links: DeveloperLinks) {
    val isOn = state.sections.flatMap { it.rows }.any { it.def.key == SettingKeys.DEVELOPER_MODE.name && it.value == true }
    if (!isOn) return
    Column {
        LinkEntry(R.string.settings_open_raw_data, R.string.settings_open_raw_data_summary, links.onRawData)
        LinkEntry(R.string.settings_page_map, R.string.settings_page_map_summary, links.onMapSettings)
        LinkEntry(R.string.home_open_gps_check, R.string.settings_open_gps_check_summary, links.onGpsCheck)
        LinkEntry(R.string.battery_title, R.string.battery_summary, links.onBattery)
    }
}

@Composable
private fun LinkEntry(title: Int, summary: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider()
}
