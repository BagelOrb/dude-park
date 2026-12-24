package com.bagelorb.dudepark.feature.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.settings.CheckResult
import com.bagelorb.dudepark.core.settings.SettingDef
import com.bagelorb.dudepark.core.settings.SettingType
import com.bagelorb.dudepark.core.settings.settingOptionStringName
import com.bagelorb.dudepark.core.settings.settingStringName
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.stringByName
import java.time.LocalDate

/** Account › Settings: wires [SettingsViewModel] and the two file pickers to [SettingsContent]. */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        viewModel.saveTo(it?.toString())
    }
    val loadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { viewModel.loadFrom(it?.toString()) }
    val actions = SettingsActions(
        onSubmit = viewModel::submit,
        onSetValue = viewModel::setValue,
        onReset = viewModel::reset,
        onResetAll = viewModel::resetAll,
        onSaveToFile = { saveLauncher.launch(SETTINGS_FILE_NAME) },
        onLoadFromFile = { loadLauncher.launch(arrayOf("*/*")) },
        onMessageShown = viewModel::onMessageShown,
    )
    SettingsContent(state, actions, modifier)
}

/** What the Settings screen does. */
class SettingsActions(
    val onSubmit: (key: String, text: String) -> Boolean,
    val onSetValue: (key: String, value: Any?) -> Unit,
    val onReset: (key: String) -> Unit,
    val onResetAll: () -> Unit,
    val onSaveToFile: () -> Unit,
    val onLoadFromFile: () -> Unit,
    val onMessageShown: () -> Unit,
)

private const val SETTINGS_FILE_NAME = "dudepark-settings.json"

@Composable
fun SettingsContent(state: SettingsUiState, actions: SettingsActions, modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    val messageText = state.message?.let { stringResource(it.textRes()) }
    LaunchedEffect(state.message) {
        if (messageText != null) {
            snackbar.showSnackbar(messageText)
            actions.onMessageShown()
        }
    }
    var editing by remember { mutableStateOf<SettingRow?>(null) }
    var openGroups by remember { mutableStateOf(emptySet<String>()) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { SettingsTopBar(actions) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            state.sections.forEach { section ->
                val collapsible = section.group in ADVANCED_GROUPS
                val open = section.group in openGroups
                item(key = "header-${section.group}") {
                    SectionHeader(section.group, collapsible, open) {
                        openGroups = if (open) openGroups - section.group else openGroups + section.group
                    }
                }
                if (!collapsible || open) {
                    items(section.rows, key = { it.def.key }) { row ->
                        SettingItem(row, onClick = { editing = row }, onSwitch = { actions.onSetValue(row.def.key, it) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    editing?.let { row ->
        // Look the row up again: the dialog shows the value as it is now.
        val current = state.sections.flatMap { it.rows }.firstOrNull { it.def.key == row.def.key } ?: row
        EditDialog(current, actions, onClose = { editing = null })
    }
}

/** The title with the menu: reset all, save to a file, load from a file. */
@Composable
private fun SettingsTopBar(actions: SettingsActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.settings_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.settings_menu))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                @Composable
                fun entry(text: Int, onClick: () -> Unit) = DropdownMenuItem(text = { Text(stringResource(text)) }, onClick = {
                    menuOpen = false
                    onClick()
                })
                entry(R.string.settings_reset_all, actions.onResetAll)
                entry(R.string.settings_save_to_file, actions.onSaveToFile)
                entry(R.string.settings_load_from_file, actions.onLoadFromFile)
            }
        }
    }
}

/** The dialog that changes [row]'s value, by its type; a boolean has its switch and no dialog. */
@Composable
private fun EditDialog(row: SettingRow, actions: SettingsActions, onClose: () -> Unit) {
    val key = row.def.key
    when (row.def.type) {
        SettingType.Enum -> EnumDialog(row, onSelect = {
            actions.onSetValue(key, it)
            onClose()
        }, onDismiss = onClose)
        SettingType.Bool -> onClose()
        else -> NumberDialog(
            row,
            onSave = { text -> actions.onSubmit(key, text).also { if (it) onClose() } },
            onReset = {
                actions.onReset(key)
                onClose()
            },
            onDismiss = onClose,
        )
    }
}

/** The sections that are advanced and start collapsed. */
private val ADVANCED_GROUPS = setOf("detection", "classification")

private fun SettingsMessage.textRes() = when (this) {
    SettingsMessage.Saved -> R.string.settings_saved
    SettingsMessage.SaveFailed -> R.string.settings_save_failed
    SettingsMessage.Loaded -> R.string.settings_loaded
    SettingsMessage.LoadFailed -> R.string.settings_load_failed
}

@Composable
private fun SectionHeader(group: String, collapsible: Boolean, open: Boolean, onToggle: () -> Unit) {
    val title = stringByName("settings_section_$group")
    Text(
        text = if (collapsible) title + if (open) " ▲" else " ▼" else title,
        modifier = Modifier.fillMaxWidth().then(if (collapsible) Modifier.clickable(onClick = onToggle) else Modifier).padding(16.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** One row: title, summary, current value with its unit, a dot when it differs from the default, and a switch for a boolean. */
@Composable
private fun SettingItem(row: SettingRow, onClick: () -> Unit, onSwitch: (Boolean) -> Unit) {
    val def = row.def
    val changedText = stringResource(R.string.settings_changed_marker)
    ListItem(
        headlineContent = { Text(stringByName(settingStringName(def.key, "title"))) },
        supportingContent = {
            Column {
                Text(stringByName(settingStringName(def.key, "summary")), style = MaterialTheme.typography.bodySmall)
                if (def.type != SettingType.Bool) Text(valueText(def, row.value), style = MaterialTheme.typography.bodyMedium)
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!row.isDefault) {
                    val dot = Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    Box(dot.semantics { contentDescription = changedText })
                }
                if (def.type == SettingType.Bool) {
                    Switch(checked = row.value as Boolean, onCheckedChange = onSwitch, modifier = Modifier.padding(start = 12.dp))
                }
            }
        },
        modifier = Modifier.clickable { if (def.type == SettingType.Bool) onSwitch(!(row.value as Boolean)) else onClick() },
    )
}

/** The value as shown: a number with its unit, a date or "not set", the label of an enum option. */
@Composable
private fun valueText(def: SettingDef, value: Any?): String = when (def.type) {
    SettingType.Int, SettingType.Double -> numberWithUnit(def, value)
    SettingType.Date -> (value as LocalDate?)?.toString() ?: stringResource(R.string.settings_value_not_set)
    SettingType.Enum -> stringByName(settingOptionStringName(def.key, value as String))
    SettingType.Bool -> value.toString()
}

@Composable
private fun numberWithUnit(def: SettingDef, value: Any?): String {
    val number = if (value is Double) formatNumber(value) else value.toString()
    return def.unit?.let { stringResource(R.string.settings_value_with_unit, number, it) } ?: number
}

@Composable
private fun NumberDialog(row: SettingRow, onSave: (String) -> Boolean, onReset: () -> Unit, onDismiss: () -> Unit) {
    val def = row.def
    var text by remember(def.key) { mutableStateOf(editText(row.value)) }
    val valid = checkSettingInput(def, text) is CheckResult.Ok
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringByName(settingStringName(def.key, "title"))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = when (def.type) {
                            SettingType.Int -> KeyboardType.Number
                            SettingType.Double -> KeyboardType.Decimal
                            else -> KeyboardType.Text
                        },
                    ),
                    suffix = def.unit?.let { { Text(it) } },
                    supportingText = {
                        val range = rangeText(def)
                        Text(
                            if (valid || def.type == SettingType.Date) {
                                range
                            } else {
                                stringResource(R.string.settings_invalid_value) + " " + range
                            },
                        )
                    },
                )
                val default = editText(def.default).ifEmpty { stringResource(R.string.settings_value_not_set) }
                Text(stringResource(R.string.settings_default_value, default), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onReset, enabled = !row.isDefault) { Text(stringResource(R.string.settings_reset_to_default)) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }, enabled = valid) { Text(stringResource(R.string.settings_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

/** The range of a number setting (with its unit), or the date format hint. */
@Composable
private fun rangeText(def: SettingDef): String {
    val min = def.min
    val max = def.max
    return when {
        def.type == SettingType.Date -> stringResource(R.string.settings_date_hint)
        min == null || max == null -> ""
        def.unit != null -> stringResource(R.string.settings_range_with_unit, formatNumber(min), formatNumber(max), def.unit)
        else -> stringResource(R.string.settings_range, formatNumber(min), formatNumber(max))
    }
}

private fun editText(value: Any?): String = when (value) {
    null -> ""
    is Double -> formatNumber(value)
    else -> value.toString()
}

@Composable
private fun EnumDialog(row: SettingRow, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val def = row.def
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringByName(settingStringName(def.key, "title"))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                def.options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = option == row.value, onClick = { onSelect(option) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == row.value, onClick = null)
                        PinOptionPreview(def.key, option, Modifier.padding(start = 12.dp))
                        Text(stringByName(settingOptionStringName(def.key, option)), Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}
