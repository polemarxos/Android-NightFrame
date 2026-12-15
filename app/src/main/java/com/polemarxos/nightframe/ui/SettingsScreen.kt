package com.polemarxos.nightframe.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
        if (r.values.any { it }) vm.refreshLocation() else vm.say("Location access was not allowed")
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.say("Notifications are off for NightFrame: alerts won't show")
    }
    fun needNotify() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (map) { PickOnMap(vm) { map = false }; return }
    val p = vm.prefs
    @Suppress("UNUSED_EXPRESSION") v

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section("Location") {
            vm.place?.let { pl ->
                Text(pl.name.ifEmpty { "Chosen spot" }, style = MaterialTheme.typography.titleMedium)
                Hint(Locator.coords(pl) + if (pl.elevation > 0) " · ${pl.elevation.toInt()} m" else "")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (Locator.hasPermission(ctx)) vm.refreshLocation()
                    else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }, enabled = !vm.locating) { Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(if (vm.locating) "Locating…" else "My location") }
                OutlinedButton(onClick = { map = true }) { Icon(Icons.Filled.Map, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("On the map") }
            }
            SwitchRow("Follow my location", "Update the place each time the app opens", p.autoLocation) { on ->
                set { p.autoLocation = on }
                if (on && Locator.hasPermission(ctx)) vm.refreshLocation(silent = true)
            }
        }
        Section("Alerts") {
            SwitchRow("Good night for photos", "In the afternoon, when tonight scores ${p.goodScore}+ with the cloud forecast", p.notifyGoodNight) { set { p.notifyGoodNight = it }; if (it) needNotify() }
            if (p.notifyGoodNight) {
                Text("Score that counts as good: ${p.goodScore}", style = MaterialTheme.typography.bodyMedium)
                Slider(p.goodScore.toFloat(), { x -> p.goodScore = (x / 5).toInt() * 5; v++ }, valueRange = 40f..95f, onValueChangeFinished = { set {} })
            }
            SwitchRow("Full moon rise", "Before the full moon rises", p.notifyFullMoon) { set { p.notifyFullMoon = it }; if (it) needNotify() }
            SwitchRow("Eclipses", "The day before and an hour before an eclipse you can see", p.notifyEclipse) { set { p.notifyEclipse = it }; if (it) needNotify() }
            SwitchRow("Meteor showers", "On the evening of a shower's peak", p.notifyMeteors) { set { p.notifyMeteors = it }; if (it) needNotify() }
            SwitchRow("Golden hour", "Before every evening golden hour", p.notifyGolden) { set { p.notifyGolden = it }; if (it) needNotify() }
            Text("Remind me before", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { m -> FilterChip(p.leadMinutes == m, { set { p.leadMinutes = m } }, label = { Text("$m min") }) }
            }
        }
        Section("Home screen widgets") {
            Hint("Long-press your home screen → Widgets → NightFrame. There are two: the Moon phase, and a sky widget with the next full moon, eclipse and tonight's Milky Way.")
        }
        Section("About") {
            LabelRow("Version", Updater.currentVersion)
            SwitchRow("Check for updates", "When the app opens", p.checkUpdates) { set { p.checkUpdates = it } }
            TextButton(onClick = { vm.checkForUpdate(manual = true) }) { Text("Check now") }
            Hint("Sky calculations: Astronomy Engine by Don Cross (MIT licence), accurate to about a minute. Cloud forecast: Open-Meteo.com. Map: © OpenStreetMap contributors. Stars, constellations and Milky Way outline: d3-celestial © 2015 Olaf Frohn (BSD licence).")
        }
    }
}
