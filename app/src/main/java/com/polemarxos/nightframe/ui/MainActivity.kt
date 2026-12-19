package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.polemarxos.nightframe.data.Locator
import com.polemarxos.nightframe.update.Updater
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            vm.start()
            intent?.getStringExtra(EXTRA_TAB)?.let { t -> Tab.entries.firstOrNull { it.name == t }?.let(vm::openTab) }
        }
        setContent { MaterialTheme(colorScheme = AppColors) { androidx.compose.runtime.key(vm.languageVersion) { App(vm) } } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_TAB)?.let { t -> Tab.entries.firstOrNull { it.name == t }?.let(vm::openTab) }
    }

    override fun onResume() {
        super.onResume()
        // A new day since the app was last opened: move "today" along
        if (vm.place != null && vm.date.isBefore(LocalDate.now(vm.zone)) && !vm.previewOnly) vm.pickDate(LocalDate.now(vm.zone))
    }

    companion object { const val EXTRA_TAB = "tab" }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: AppViewModel) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { for (m in vm.messages) snack.showSnackbar(m) }
    LaunchedEffect(Unit) { vm.checkForUpdate(manual = false) }
    BackHandler(enabled = vm.showSettings || vm.showAr) { if (vm.showAr) vm.showAr = false else vm.showSettings = false }

    if (vm.showAr) { ArScreen(vm); return }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (vm.showSettings) tr("Settings") else when (vm.tab) {
                            Tab.Tonight -> "NightFrame"; Tab.Moon -> tr("Moon"); Tab.MilkyWay -> tr("Milky Way"); Tab.Events -> tr("Sky events"); Tab.Planner -> tr("Planner")
                        })
                        if (!vm.showSettings) vm.place?.let { p ->
                            Text(p.name.ifEmpty { Locator.coords(p) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = { if (vm.showSettings) IconButton(onClick = { vm.showSettings = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back")) } },
                actions = { if (!vm.showSettings) IconButton(onClick = { vm.showSettings = true }) { Icon(Icons.Filled.Settings, tr("Settings")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            )
        },
        bottomBar = {
            if (!vm.showSettings && vm.place != null) BottomBar(listOf(
                NavEntry(tr("Tonight"), Icons.Filled.NightsStay, vm.tab == Tab.Tonight) { vm.openTab(Tab.Tonight) },
                NavEntry(tr("Moon"), Icons.Filled.DarkMode, vm.tab == Tab.Moon) { vm.openTab(Tab.Moon) },
                NavEntry(tr("Milky Way"), Icons.Filled.AutoAwesome, vm.tab == Tab.MilkyWay) { vm.openTab(Tab.MilkyWay) },
                NavEntry(tr("Events"), Icons.Filled.Event, vm.tab == Tab.Events) { vm.openTab(Tab.Events) },
                // AR: opens the sky finder full screen, on what this page is about (else the last target)
                NavEntry(tr("AR"), Icons.Filled.Explore, vm.showAr) {
                    vm.openFinder(when (vm.tab) { Tab.Moon -> FindTarget.Moon; Tab.MilkyWay -> FindTarget.MilkyWay; else -> vm.arTarget })
                },
                NavEntry(tr("Plan"), Icons.Filled.Map, vm.tab == Tab.Planner) { vm.openTab(Tab.Planner) },
            ))
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when {
                vm.showSettings -> SettingsScreen(vm)
                vm.place == null -> Welcome(vm)
                else -> {
                    if (vm.tab in setOf(Tab.Tonight, Tab.MilkyWay, Tab.Planner)) DateBar(vm)
                    when (vm.tab) {
                        Tab.Tonight -> TonightScreen(vm)
                        Tab.Moon -> MoonScreen(vm)
                        Tab.MilkyWay -> MilkyWayScreen(vm)
                        Tab.Events -> EventsScreen(vm)
                        Tab.Planner -> PlannerScreen(vm)
                    }
                }
            }
        }
    }

    vm.update?.let { u -> UpdateDialog(vm, u) }
}

private class NavEntry(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val selected: Boolean, val onClick: () -> Unit)

/** Six tabs: a compact bar without the standard side padding; all labels share one size, the largest at which every one fits. */
@Composable
private fun BottomBar(items: List<NavEntry>) {
    val cs = MaterialTheme.colorScheme
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    Surface(color = cs.surfaceContainerLow) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding()) {
            val base = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            val room = with(density) { (maxWidth / items.size - 6.dp).toPx() }
            val widest = items.maxOf { measurer.measure(it.label, base, maxLines = 1, softWrap = false).size.width }.toFloat()
            val size = base.fontSize * (room / widest).coerceAtMost(1f)
            Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEach { e ->
                    Column(Modifier.weight(1f).fillMaxHeight().clickable(role = androidx.compose.ui.semantics.Role.Tab, onClick = e.onClick),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(52.dp, 30.dp).background(if (e.selected) cs.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(15.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(e.icon, null, tint = if (e.selected) cs.onSecondaryContainer else cs.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(e.label, color = if (e.selected) cs.onSurface else cs.onSurfaceVariant, style = base.copy(fontSize = size,
                            fontWeight = if (e.selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium),
                            maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}


/** Previous day · date (tap for a calendar) · next day; "Today" when another day is shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateBar(vm: AppViewModel) {
    var pick by remember { mutableStateOf(false) }
    val today = LocalDate.now(vm.zone)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.pickDate(vm.date.minusDays(1)) }) { Icon(Icons.Filled.ChevronLeft, tr("Previous day")) }
            TextButton(onClick = { pick = true }, Modifier.weight(1f)) {
                FitText(if (vm.date == today) tr("Tonight · {0}", Fmt.shortDate(vm.date)) else Fmt.date(vm.date),
                    MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center))
            }
            if (vm.date != today) TextButton(onClick = { vm.pickDate(today) }) { Text(tr("Today")) }
            IconButton(onClick = { vm.pickDate(vm.date.plusDays(1)) }) { Icon(Icons.Filled.ChevronRight, tr("Next day")) }
        }
    }
    if (pick) {
        val state = rememberDatePickerState(initialSelectedDateMillis = vm.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pick = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { vm.pickDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    pick = false
                }) { Text(tr("OK")) }
            },
            dismissButton = { TextButton(onClick = { pick = false }) { Text(tr("Cancel")) } },
        ) { DatePicker(state) }
    }
}

/** First start: ask for the location, or let the user pick a spot on the map. */
@Composable
private fun Welcome(vm: AppViewModel) {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) vm.refreshLocation() else vm.say(tr("Without location access you can pick your spot on the map."))
    }
    var map by remember { mutableStateOf(false) }
    if (map) { PickOnMap(vm) { map = false }; return }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        MoonPicture(120.0, 120.dp)
        Text(tr("Welcome to NightFrame"), style = MaterialTheme.typography.headlineSmall)
        Text(
            tr("Plan your night shots: the Milky Way core, the Moon and its phases, golden and blue hour, eclipses, meteor showers and planets. Everything is calculated on your phone for where you are."),
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, enabled = !vm.locating) {
            Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp)); Spacer(Modifier.size(8.dp)); Text(tr("Use my location"))
        }
        OutlinedButton(onClick = { map = true }) { Icon(Icons.Filled.Map, null, Modifier.size(18.dp)); Spacer(Modifier.size(8.dp)); Text(tr("Pick a spot on the map")) }
        if (vm.locating) { LinearProgressIndicator(Modifier.fillMaxWidth()); Hint(tr("Finding your location…")) }
        Box(Modifier.height(8.dp))
        Hint(tr("Your location stays on the phone. Only the cloud forecast (Open-Meteo) and the map tiles (OpenStreetMap) use the internet."))
    }
}

@Composable
private fun UpdateDialog(vm: AppViewModel, u: Updater.Update) {
    val p = vm.updateProgress
    AlertDialog(
        onDismissRequest = { if (p == null) vm.update = null },
        title = { Text(tr("NightFrame {0} is available", u.version)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(u.notes)
                if (p != null) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.installUpdate() }, enabled = p == null) { Text(tr("Update now")) } },
        dismissButton = { TextButton(onClick = { vm.update = null }, enabled = p == null) { Text(tr("Later")) } },
    )
}
