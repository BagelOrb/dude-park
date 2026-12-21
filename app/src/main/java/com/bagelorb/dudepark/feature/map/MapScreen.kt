package com.bagelorb.dudepark.feature.map

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.RectF
import android.os.Bundle
import android.text.format.DateUtils
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.Card
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.ActivityLegend
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.mostLikelyText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Formatter
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** The map screen: wires [MapViewModel] to [MapContent]. */
@Composable
fun MapScreen(viewModel: MapViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = FilterActions(
        onTimeFilterChange = viewModel::setTimeFilter,
        onHideInaccurateChange = viewModel::setHideInaccurate,
        onMergeStationaryChange = viewModel::setMergeStationary,
        onSignificanceChange = viewModel::setSignificance,
        onAccuracyLimitChange = viewModel::setAccuracyLimit,
    )
    MapContent(state.features, state.filters, state.logIsEmpty, viewModel::today, actions, modifier)
}

/** What the Filters sheet can change. */
class FilterActions(
    val onTimeFilterChange: (TimeFilter) -> Unit,
    val onHideInaccurateChange: (Boolean) -> Unit,
    val onMergeStationaryChange: (Boolean) -> Unit,
    /** The significance level in percent. */
    val onSignificanceChange: (Double) -> Unit,
    val onAccuracyLimitChange: (Int) -> Unit,
)

/** The map with the location log on it, the tap card and the empty-state message. */
@Composable
fun MapContent(
    features: MapFeatures?,
    filters: MapFilters,
    logIsEmpty: Boolean,
    today: () -> LocalDate,
    actions: FilterActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context)
    }
    MapViewLifecycle(mapView)

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var selected by remember { mutableStateOf<FixPoint?>(null) }
    var showFilters by remember { mutableStateOf(false) }
    // The time filter the camera was last fitted for, and whether the camera was ever set (to the default view for an empty log).
    var cameraPlacedFor by remember { mutableStateOf<TimeFilter?>(null) }
    var cameraSet by remember { mutableStateOf(false) }
    val currentFeatures by rememberUpdatedState(features)
    val dark = isSystemInDarkTheme()
    val tapRadiusPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }

    // Edge-to-edge: the MapView sits under the status bar, so keep its compass clear of it (the bottom bar covers the navigation bar).
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars
    val layoutDirection = LocalLayoutDirection.current
    LaunchedEffect(map, bars, density, layoutDirection) {
        val readyMap = map ?: return@LaunchedEffect
        with(density) {
            val left = bars.getLeft(this, layoutDirection)
            val top = bars.getTop(this)
            val right = bars.getRight(this, layoutDirection)
            // The bottom bar sits below the map, so the system navigation bar is not under it.
            val bottom = 0
            val margin = MAP_CONTROL_MARGIN.roundToPx()
            val attributionStart = ATTRIBUTION_START_MARGIN.roundToPx()
            readyMap.uiSettings.setLogoMargins(left + margin, 0, 0, bottom + margin)
            readyMap.uiSettings.setAttributionMargins(left + attributionStart, 0, 0, bottom + margin)
            readyMap.uiSettings.setCompassMargins(0, top + margin, right + margin, 0)
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { loaded ->
            loaded.uiSettings.isAttributionEnabled = true
            loaded.uiSettings.isLogoEnabled = true
            loaded.addOnMapClickListener { latLng ->
                val screen = loaded.projection.toScreenLocation(latLng)
                val area = RectF(screen.x - tapRadiusPx, screen.y - tapRadiusPx, screen.x + tapRadiusPx, screen.y + tapRadiusPx)
                val tapped = loaded.queryRenderedFeatures(area, MapLibreAdapter.DOTS_LAYER).firstOrNull()
                    ?.getNumberProperty(MapLibreAdapter.INDEX_PROPERTY)?.toInt()
                selected = tapped?.let { currentFeatures?.points?.getOrNull(it) }
                tapped != null
            }
            loaded.setStyle(Style.Builder().fromUri(MapLibreAdapter.STYLE_URL)) { loadedStyle ->
                MapLibreAdapter.addLayers(loadedStyle)
                style = loadedStyle
            }
            map = loaded
        }
    }

    // New data goes into the existing sources; the camera is fitted once per time filter (to the first features of its window,
    // which is why the state carries them together), so panning isn't undone by every new fix. A window without fixes leaves the camera alone.
    LaunchedEffect(map, style, features, dark) {
        val readyMap = map
        val readyStyle = style
        if (readyMap == null || readyStyle == null || features == null) return@LaunchedEffect
        MapLibreAdapter.update(readyStyle, features, dark)
        when (cameraAction(cameraPlacedFor, filters.time, features.camera, cameraSet)) {
            CameraAction.Fit -> {
                readyMap.moveCamera(MapLibreAdapter.cameraUpdate(features.camera))
                cameraPlacedFor = filters.time
                cameraSet = true
            }
            CameraAction.ShowDefault -> {
                readyMap.moveCamera(MapLibreAdapter.cameraUpdate(features.camera))
                cameraSet = true
            }
            CameraAction.Keep -> Unit
        }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        if (features != null && features.points.isEmpty()) {
            Card(Modifier.align(Alignment.Center).padding(16.dp)) {
                Text(stringResource(if (logIsEmpty) R.string.map_empty else R.string.map_empty_range), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        // Filters button and tap card share one column at the top, so they never overlap; the top keeps the attribution at the bottom free,
        // and the end padding keeps the compass free.
        Column(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 16.dp, top = 16.dp, end = 72.dp).fillMaxWidth()) {
            FilledTonalButton(onClick = { showFilters = true }) { Text(stringResource(R.string.map_filters, timeFilterShortLabel(filters.time))) }
            selected?.let { TapCard(it, Modifier.padding(top = 8.dp).fillMaxWidth()) }
        }
    }

    if (showFilters) {
        FiltersSheet(filters, today, actions, onDismiss = { showFilters = false })
    }
}

/** The card for a tapped point: a fix's time, or a stationary period's span and fix count; accuracy and the activity estimate at its (start) time. */
@Composable
private fun TapCard(point: FixPoint, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            val period = point.period
            if (period == null) {
                Text(stringResource(R.string.map_fix_time, TIME_FORMAT.format(point.time)), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(
                    stringResource(R.string.map_period_time, TIME_FORMAT.format(point.time), TIME_FORMAT.format(period.endTime)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                val fixes = stringResource(R.string.map_period_fixes, period.fixCount)
                val text = if (period.outlierCount > 0) {
                    stringResource(R.string.map_period_fixes_with_outliers, fixes, pluralStringResource(R.plurals.map_period_outliers, period.outlierCount, period.outlierCount))
                } else {
                    fixes
                }
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            val accuracy = point.accuracyMeters
                ?.let { stringResource(R.string.gps_accuracy, it) }
                ?: stringResource(R.string.gps_accuracy_unknown)
            Text(stringResource(R.string.home_latest_accuracy, accuracy), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.map_activity_class, stringResource(point.activityClass.label())), style = MaterialTheme.typography.bodyMedium)
            point.activity?.mostLikelyText()?.let {
                val label = if (period == null) R.string.map_fix_activity else R.string.map_period_activity
                Text(stringResource(label, it), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** The Filters bottom sheet of explore mode. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FiltersSheet(
    filters: MapFilters,
    today: () -> LocalDate,
    actions: FilterActions,
    onDismiss: () -> Unit,
) {
    val onTimeFilterChange = actions.onTimeFilterChange
    var showDatePicker by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.map_filters_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.map_time_range_title),
                Modifier.padding(top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TIME_PRESETS.forEach { (preset, label) ->
                    FilterChip(selected = filters.time == preset, onClick = { onTimeFilterChange(preset) }, label = { Text(stringResource(label)) })
                }
                FilterChip(
                    selected = filters.time is TimeFilter.Custom,
                    onClick = { showDatePicker = true },
                    label = { Text(if (filters.time is TimeFilter.Custom) timeFilterShortLabel(filters.time) else stringResource(R.string.map_time_custom)) },
                )
            }
            Text(
                stringResource(R.string.map_legend_title),
                Modifier.padding(top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            ActivityLegend()
            SwitchRow(R.string.map_filter_hide_inaccurate, filters.hideInaccurate, actions.onHideInaccurateChange)
            SwitchRow(R.string.map_filter_merge_stationary, filters.mergeStationary, actions.onMergeStationaryChange)
            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(stringResource(R.string.map_filter_advanced) + if (showAdvanced) " ▲" else " ▼")
            }
            if (showAdvanced) {
                ChipRow(R.string.map_filter_significance, SIGNIFICANCE_LEVELS, filters.significancePercent, actions.onSignificanceChange) {
                    stringResource(R.string.map_filter_percent, formatNumber(it))
                }
                ChipRow(R.string.map_filter_accuracy_limit, ACCURACY_LIMITS, filters.accuracyLimitMeters, actions.onAccuracyLimitChange) {
                    stringResource(R.string.map_filter_metres, it)
                }
            }
        }
    }
    if (showDatePicker) {
        CustomRangeDialog(
            initial = filters.time as? TimeFilter.Custom,
            today = today(),
            onConfirm = {
                onTimeFilterChange(it)
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
}

@Composable
private fun SwitchRow(label: Int, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * A titled row of [FilterChip]s, one per preset in [options]. A [selected] value that is no preset (set in the Settings screen)
 * shows as an extra selected "Custom: …" chip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(title: Int, options: List<T>, selected: T, onSelect: (T) -> Unit, label: @Composable (T) -> String) {
    Text(stringResource(title), Modifier.padding(top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
        if (selected !in options) {
            FilterChip(selected = true, onClick = {}, label = { Text(stringResource(R.string.map_filter_custom_value, label(selected))) })
        }
    }
}

/** The quick picks of the Filters sheet (percent, metres); a free number is edited in Settings. */
private val SIGNIFICANCE_LEVELS = listOf(1.0, 5.0, 10.0)
private val ACCURACY_LIMITS = listOf(20, 50, 100, 200)

/** The date-range picker; confirming needs both days. Days after today can't be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomRangeDialog(initial: TimeFilter.Custom?, today: LocalDate, onConfirm: (TimeFilter.Custom) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.first?.toUtcMillis(),
        initialSelectedEndDateMillis = initial?.last?.toUtcMillis(),
        selectableDates = object : SelectableDates {
            // The picker works in UTC midnights: convert to the calendar day, then compare with today in the device zone.
            override fun isSelectableDate(utcTimeMillis: Long) = !utcTimeMillis.toUtcDate().isAfter(today)

            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    val first = state.selectedStartDateMillis?.toUtcDate()
    val last = state.selectedEndDateMillis?.toUtcDate()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { if (first != null && last != null) onConfirm(TimeFilter.Custom(first, last)) }, enabled = first != null && last != null) {
                Text(stringResource(R.string.map_time_custom_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.map_time_custom_cancel)) } },
    ) {
        DateRangePicker(state, Modifier.weight(1f, fill = false))
    }
}

private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private val TIME_PRESETS = listOf(
    TimeFilter.Today to R.string.map_time_today,
    TimeFilter.Last24Hours to R.string.map_time_last_24_hours,
    TimeFilter.Last7Days to R.string.map_time_last_7_days,
    TimeFilter.All to R.string.map_time_all,
)

/** The short name of a time filter for the Filters button; a custom range as a localized short date range (one date when it is one day). */
@Composable
private fun timeFilterShortLabel(filter: TimeFilter): String = when (filter) {
    TimeFilter.Today -> stringResource(R.string.map_time_today_short)
    TimeFilter.Last24Hours -> stringResource(R.string.map_time_last_24_hours_short)
    TimeFilter.Last7Days -> stringResource(R.string.map_time_last_7_days_short)
    TimeFilter.All -> stringResource(R.string.map_time_all_short)
    is TimeFilter.Custom -> DateUtils.formatDateRange(
        LocalContext.current,
        Formatter(),
        filter.first.toUtcMillis(),
        filter.last.toUtcMillis(),
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH,
        "UTC",
    ).toString()
}

/** Forwards the lifecycle of the host to [mapView], as MapLibre requires, and releases it when it leaves the composition. */
@Composable
private fun MapViewLifecycle(mapView: MapView) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    DisposableEffect(lifecycle, mapView) {
        val forwarder = MapViewForwarder(mapView)
        val observer = LifecycleEventObserver { _, event -> forwarder.onEvent(event) }
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            override fun onLowMemory() = mapView.onLowMemory()

            @Deprecated("Superseded by onLowMemory for our purposes")
            override fun onTrimMemory(level: Int) = Unit
        }
        lifecycle.addObserver(observer)
        context.registerComponentCallbacks(callbacks)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterComponentCallbacks(callbacks)
            forwarder.release()
        }
    }
}

/**
 * Calls the [MapView] lifecycle methods in order, each at most once per cycle, so [release] can finish a
 * lifecycle that the composition left before the owner did (e.g. a screen popped from the back stack).
 */
private class MapViewForwarder(private val mapView: MapView) {
    private var created = false
    private var started = false
    private var resumed = false

    fun onEvent(event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_CREATE -> if (!created) {
                mapView.onCreate(null as Bundle?)
                created = true
            }
            Lifecycle.Event.ON_START -> if (!started) {
                mapView.onStart()
                started = true
            }
            Lifecycle.Event.ON_RESUME -> if (!resumed) {
                mapView.onResume()
                resumed = true
            }
            Lifecycle.Event.ON_PAUSE -> pause()
            Lifecycle.Event.ON_STOP -> stop()
            Lifecycle.Event.ON_DESTROY -> release()
            else -> Unit
        }
    }

    fun release() {
        pause()
        stop()
        if (created) {
            mapView.onDestroy()
            created = false
        }
    }

    private fun pause() {
        if (resumed) {
            mapView.onPause()
            resumed = false
        }
    }

    private fun stop() {
        if (started) {
            mapView.onStop()
            started = false
        }
    }
}

private val TAP_RADIUS = 24.dp
private val MAP_CONTROL_MARGIN = 8.dp

/** Room for the logo that MapLibre puts left of the attribution button. */
private val ATTRIBUTION_START_MARGIN = 92.dp

private val TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
