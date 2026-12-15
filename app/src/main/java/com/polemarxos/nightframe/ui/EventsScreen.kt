package com.polemarxos.nightframe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.polemarxos.nightframe.astro.Eclipse
import com.polemarxos.nightframe.astro.ShowerPeak
import com.polemarxos.nightframe.astro.Visibility
import io.github.cosinekitty.astronomy.EclipseKind
import java.util.Locale

@Composable
fun EventsScreen(vm: AppViewModel) {
    var onlyVisible by rememberSaveable { mutableStateOf(false) }
    var show by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Eclipses", "Meteors", "Planets").forEachIndexed { i, s -> FilterChip(show == i, { show = i }, label = { Text(s) }) }
        }
        if (vm.eventsLoading && vm.eclipses.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        val now = Fmt.now()
        when (show) {
            0 -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(onlyVisible, { onlyVisible = !onlyVisible }, label = { Text("Only visible from here") })
                }
                val list = vm.eclipses.filter { (it.penumbralEnd ?: it.partialEnd ?: it.peak) > now && (!onlyVisible || it.visibility != Visibility.None) }
                if (list.isEmpty() && !vm.eventsLoading) Hint("No eclipses in the next 10 years match.")
                list.forEach { EclipseCard(vm, it) }
                Hint("Never look at the Sun without certified eclipse glasses or a solar filter, also during a partial eclipse.")
            }
            1 -> {
                vm.showers.filter { it.peak > now - 86_400_000L }.forEach { ShowerCard(it) }
                Hint("Meteors per hour: what you could see at the peak from a dark site, with the radiant's height and the moonlight counted in.")
            }
            else -> {
                Section("Planets on ${Fmt.shortDate(vm.date)}") {
                    vm.planets.forEach { p ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Dot(planetColor(p.target), 10.dp); Spacer(Modifier.width(8.dp))
                                Text(p.target.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                Tag(if (p.visible) "Visible" else "Not visible", if (p.visible) Good else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Hint("Rises ${Fmt.time(p.rise)} · sets ${Fmt.time(p.set)} · magnitude ${String.format(Locale.US, "%.1f", p.magnitude)} · in ${p.constellation}")
                            if (p.visible) Hint("Highest in a dark sky at ${Fmt.time(p.bestMs)}: ${Fmt.deg(p.bestAlt)} high, ${Fmt.dir(p.bestAz)}")
                        }
                    }
                }
                Section("Close pairings (next 4 months)") {
                    val list = vm.conjunctions.filter { it.ms > now }
                    if (list.isEmpty()) Hint("None found.")
                    list.forEach { c ->
                        LabelRow("${c.a.label} & ${c.b.label}", "${Fmt.day(c.ms)} · ${String.format(Locale.US, "%.1f", c.separation)}°",
                            if (c.visible) Blue else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Hint("Grey ones happen in daylight or too low to see from here. Pairs under 2° look best with a telephoto lens.")
                }
            }
        }
    }
}

@Composable
private fun EclipseCard(vm: AppViewModel, e: Eclipse) {
    val color = when {
        e.bloodMoon -> Bad
        e.solar -> Gold
        else -> MoonWhite
    }
    Section(e.title, action = { Tag(Fmt.until(e.peak), color) }) {
        Text(Fmt.dayYear(e.peak), style = MaterialTheme.typography.titleMedium)
        Text(e.localSummary, color = when (e.visibility) { Visibility.Full -> Good; Visibility.Partly -> Fair; Visibility.None -> MaterialTheme.colorScheme.onSurfaceVariant })
        if (e.visibility != Visibility.None) {
            HorizontalDivider()
            if (e.solar) {
                LabelRow("Starts", Fmt.time(e.partialStart))
                e.totalStart?.let { LabelRow(if (e.localKind == EclipseKind.Annular) "Ring starts" else "Totality starts", Fmt.time(it), Gold) }
                LabelRow("Maximum", "${Fmt.time(e.localPeak)} · Sun ${Fmt.deg(e.localAltitude)} high", color)
                e.totalEnd?.let { LabelRow(if (e.localKind == EclipseKind.Annular) "Ring ends" else "Totality ends", Fmt.time(it), Gold) }
                LabelRow("Ends", Fmt.time(e.partialEnd))
            } else {
                e.penumbralStart?.let { LabelRow("Penumbra starts", Fmt.time(it)) }
                e.partialStart?.let { LabelRow("Partial starts", Fmt.time(it)) }
                e.totalStart?.let { LabelRow("Total starts", Fmt.time(it), Bad) }
                LabelRow("Maximum", "${Fmt.time(e.peak)} · Moon ${if (e.localAltitude > 0) Fmt.deg(e.localAltitude) + " high" else "below horizon"}", color)
                e.totalEnd?.let { LabelRow("Total ends", Fmt.time(it), Bad) }
                e.partialEnd?.let { LabelRow("Partial ends", Fmt.time(it)) }
                e.penumbralEnd?.let { LabelRow("Penumbra ends", Fmt.time(it)) }
                if (e.kind == EclipseKind.Penumbral) Hint("Penumbral: only a faint shading of the Moon, hard to notice.")
            }
        }
        if (e.centerLat != null && e.centerLon != null) {
            TextButton(onClick = { vm.showOnMap(e.centerLat, e.centerLon, "Eclipse centre") }) {
                Text(String.format(Locale.US, "Centre of the path at maximum: %.1f°%s %.1f°%s – show on map",
                    kotlin.math.abs(e.centerLat), if (e.centerLat >= 0) "N" else "S", kotlin.math.abs(e.centerLon), if (e.centerLon >= 0) "E" else "W"))
            }
        }
    }
}

@Composable
private fun ShowerCard(s: ShowerPeak) {
    val c = when (s.rating) { "Good" -> Good; "Fair" -> Fair; else -> Bad }
    Section(s.shower.name, action = { Tag(s.rating, c) }) {
        LabelRow("Peak", "${Fmt.dayTime(s.peak)} · ${Fmt.until(s.peak)}", Teal)
        LabelRow("Up to", "${s.shower.zhr} meteors/hour (ZHR)")
        LabelRow("From here", "about ${s.expected} per hour")
        LabelRow("Moon", "${(s.moonIllumination * 100).toInt()}% lit")
        s.bestMs?.let { LabelRow("Best time", "${Fmt.time(it)} · radiant ${Fmt.deg(s.radiantAlt)} high") }
        Spacer(Modifier.height(2.dp))
        Hint("From ${s.shower.parent}. Watch a wide area of sky ~40° away from the radiant; a wide lens on intervals catches the most.")
    }
}
