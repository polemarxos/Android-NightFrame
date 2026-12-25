package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.polemarxos.nightframe.data.Locator
import com.polemarxos.nightframe.notify.Alerts
import com.polemarxos.nightframe.update.Updater

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    var map by remember { mutableStateOf(false) }
    // Re-read the prefs after a change
    var v by remember { mutableIntStateOf(0) }
    fun set(block: () -> Unit) { block(); v++; if (!vm.previewOnly) Alerts.schedule(ctx) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) vm.refreshLocation() else vm.say(tr("Location access was not allowed"))
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.say(tr("Notifications are off for NightFrame: alerts won't show"))
    }
    fun needNotify() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (map) { PickOnMap(vm) { map = false }; return }
    val p = vm.prefs
    @Suppress("UNUSED_EXPRESSION") v

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section(tr("Location")) {
            vm.place?.let { pl ->
                Text(pl.name.ifEmpty { tr("Chosen spot") }, style = MaterialTheme.typography.titleMedium)
                Hint(Locator.coords(pl) + if (pl.elevation > 0) " · ${pl.elevation.toInt()} m" else "")
            }
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (Locator.hasPermission(ctx)) vm.refreshLocation()
                    else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }, enabled = !vm.locating) { Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(if (vm.locating) tr("Locating…") else tr("My location")) }
                OutlinedButton(onClick = { map = true }) { Icon(Icons.Filled.Map, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(tr("On the map")) }
            }
            SwitchRow(tr("Follow my location"), tr("Update the place each time the app opens"), p.autoLocation) { on ->
                set { p.autoLocation = on }
                if (on && Locator.hasPermission(ctx)) vm.refreshLocation(silent = true)
            }
        }
        Section(tr("Alerts")) {
            SwitchRow(tr("Good night for photos"), tr("In the afternoon, when tonight scores {0}+ with the cloud forecast", p.goodScore), p.notifyGoodNight) { set { p.notifyGoodNight = it }; if (it) needNotify() }
            if (p.notifyGoodNight) {
                Text(tr("Score that counts as good: {0}", p.goodScore), style = MaterialTheme.typography.bodyMedium)
                Slider(p.goodScore.toFloat(), { x -> p.goodScore = (x / 5).toInt() * 5; v++ }, valueRange = 40f..95f, onValueChangeFinished = { set {} })
            }
            SwitchRow(tr("Full moon rise"), tr("Before the full moon rises"), p.notifyFullMoon) { set { p.notifyFullMoon = it }; if (it) needNotify() }
            SwitchRow(tr("Eclipses"), tr("The day before and an hour before an eclipse you can see"), p.notifyEclipse) { set { p.notifyEclipse = it }; if (it) needNotify() }
            SwitchRow(tr("Meteor showers"), tr("On the evening of a shower's peak"), p.notifyMeteors) { set { p.notifyMeteors = it }; if (it) needNotify() }
            SwitchRow(tr("Golden hour"), tr("Before every evening golden hour"), p.notifyGolden) { set { p.notifyGolden = it }; if (it) needNotify() }
            Text(tr("Remind me before"), style = MaterialTheme.typography.bodyMedium)
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { m -> FilterChip(p.leadMinutes == m, { set { p.leadMinutes = m } }, label = { Text(tr("{0} min", m)) }) }
            }
        }
        Section(tr("Home screen widgets")) {
            val placed = remember(v) {
                runCatching {
                    val mgr = android.appwidget.AppWidgetManager.getInstance(ctx)
                    com.polemarxos.nightframe.widget.Widgets.providers.flatMap { (kind, cls) ->
                        mgr.getAppWidgetIds(android.content.ComponentName(ctx, cls)).map { kind to it }
                    }
                }.getOrDefault(emptyList())
            }
            Hint(tr("Long-press your home screen → Widgets → NightFrame. Choose the Moon phase, Tonight's sky, Eclipses & events or Full moon & eclipse, and resize them to the size you like."))
            if (placed.isNotEmpty()) BackgroundRefreshHint()
            if (placed.isNotEmpty()) Hint(tr("Change the colours, transparency and content of each widget:"))
            val counts = HashMap<com.polemarxos.nightframe.widget.Widgets.Kind, Int>()
            placed.forEach { (kind, id) ->
                val n = counts.merge(kind, 1, Int::plus) ?: 1
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(WidgetPreview.name(kind) + if (placed.count { it.first == kind } > 1) " $n" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    OutlinedButton(onClick = {
                        ctx.startActivity(android.content.Intent(ctx, WidgetConfigActivity::class.java)
                            .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                    }) { Text(tr("Customise")) }
                }
            }
        }
        Section(tr("Language")) {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to tr("Phone's language"), "en" to "English", "el" to "Ελληνικά").forEach { (code, name) ->
                    FilterChip(p.language == code, { if (p.language != code) { p.language = code; v++; vm.changeLanguage(code) } }, label = { Text(name) })
                }
            }
        }
        Section(tr("About")) {
            LabelRow(tr("Version"), Updater.currentVersion)
            SwitchRow(tr("Check for updates"), tr("When the app opens"), p.checkUpdates) { set { p.checkUpdates = it } }
            TextButton(onClick = { vm.checkForUpdate(manual = true) }) { Text(tr("Check now")) }
            Hint(tr("Sky calculations: Astronomy Engine by Don Cross (MIT licence), accurate to about a minute. Cloud forecast: Open-Meteo.com. Map: © OpenStreetMap contributors. Stars, constellations and Milky Way outline: d3-celestial © 2015 Olaf Frohn (BSD licence)."))
        }
    }
}
