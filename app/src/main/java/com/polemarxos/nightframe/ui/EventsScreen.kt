package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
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
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Eclipses", "Meteors", "Planets").forEachIndexed { i, s -> FilterChip(show == i, { show = i }, label = { Text(tr(s)) }) }
        }
        if (vm.eventsLoading && vm.eclipses.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        val now = Fmt.now()
        when (show) {
            0 -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(onlyVisible, { onlyVisible = !onlyVisible }, label = { Text(tr("Only visible from here")) })
                }
                val list = vm.eclipses.filter { (it.penumbralEnd ?: it.partialEnd ?: it.peak) > now && (!onlyVisible || it.visibility != Visibility.None) }
                if (list.isEmpty() && !vm.eventsLoading) Hint(tr("No eclipses in the next 10 years match."))
                list.forEach { EclipseCard(vm, it) }
                Hint(tr("Never look at the Sun without certified eclipse glasses or a solar filter, also during a partial eclipse."))
            }
            1 -> {
                vm.showers.filter { it.peak > now - 86_400_000L }.forEach { sp -> ShowerCard(sp) { vm.openFinder(FindTarget.Meteors, sp) } }
                Hint(tr("Meteors per hour: what you could see at the peak from a dark site, with the radiant's height and the moonlight counted in."))
            }
            else -> {
                Section(tr("Planets on {0}", Fmt.shortDate(vm.date))) {
                    vm.planets.forEach { p ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PlanetImage(p.target, 30.dp); Spacer(Modifier.width(10.dp))
                                Text(p.target.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                Tag(if (p.visible) tr("Visible") else tr("Not visible"), if (p.visible) Good else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Hint(tr("Rises {0} · sets {1} · magnitude {2} · in {3}", Fmt.time(p.rise), Fmt.time(p.set), String.format(com.polemarxos.nightframe.i18n.Lang.locale, "%.1f", p.magnitude), tr(p.constellation)))
                            if (p.visible) Hint(tr("Highest in a dark sky at {0}: {1} high, {2}", Fmt.time(p.bestMs), Fmt.deg(p.bestAlt), Fmt.dir(p.bestAz)))
                        }
                    }
                }
                Section(tr("Close pairings (next 4 months)")) {
                    val list = vm.conjunctions.filter { it.ms > now }
                    if (list.isEmpty()) Hint(tr("None found."))
                    list.forEach { c ->
                        LabelRow("${c.a.label} & ${c.b.label}", "${Fmt.day(c.ms)} · ${String.format(com.polemarxos.nightframe.i18n.Lang.locale, "%.1f", c.separation)}°",
                            if (c.visible) Blue else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Hint(tr("Grey ones happen in daylight or too low to see from here. Pairs under 2° look best with a telephoto lens."))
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            EclipseImage(e, 76.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(Fmt.dayYear(e.peak), style = MaterialTheme.typography.titleMedium)
                Text(e.localSummary, color = when (e.visibility) { Visibility.Full -> Good; Visibility.Partly -> Fair; Visibility.None -> MaterialTheme.colorScheme.onSurfaceVariant })
                if (e.visibility == Visibility.None) Hint(tr("Picture: how it looks where it is best seen"))
            }
        }
        if (e.visibility != Visibility.None) {
            HorizontalDivider()
            if (e.solar) {
                LabelRow(tr("Starts"), Fmt.time(e.partialStart))
                e.totalStart?.let { LabelRow(if (e.localKind == EclipseKind.Annular) tr("Ring starts") else tr("Totality starts"), Fmt.time(it), Gold) }
                LabelRow(tr("Maximum"), tr("{0} · Sun {1} high", Fmt.time(e.localPeak), Fmt.deg(e.localAltitude)), color)
                e.totalEnd?.let { LabelRow(if (e.localKind == EclipseKind.Annular) tr("Ring ends") else tr("Totality ends"), Fmt.time(it), Gold) }
                LabelRow(tr("Ends"), Fmt.time(e.partialEnd))
            } else {
                e.penumbralStart?.let { LabelRow(tr("Penumbra starts"), Fmt.time(it)) }
                e.partialStart?.let { LabelRow(tr("Partial starts"), Fmt.time(it)) }
                e.totalStart?.let { LabelRow(tr("Total starts"), Fmt.time(it), Bad) }
                LabelRow(tr("Maximum"), if (e.localAltitude > 0) tr("{0} · Moon {1} high", Fmt.time(e.peak), Fmt.deg(e.localAltitude)) else tr("{0} · Moon below the horizon", Fmt.time(e.peak)), color)
                e.totalEnd?.let { LabelRow(tr("Total ends"), Fmt.time(it), Bad) }
                e.partialEnd?.let { LabelRow(tr("Partial ends"), Fmt.time(it)) }
                e.penumbralEnd?.let { LabelRow(tr("Penumbra ends"), Fmt.time(it)) }
                if (e.kind == EclipseKind.Penumbral) Hint(tr("Penumbral: only a faint shading of the Moon, hard to notice."))
            }
        }
        if (e.centerLat != null && e.centerLon != null) {
            TextButton(onClick = { vm.showOnMap(e.centerLat, e.centerLon, tr("Eclipse centre")) }) {
                Text(tr("Centre of the path at maximum: {0} – show on map", String.format(com.polemarxos.nightframe.i18n.Lang.locale, "%.1f°%s %.1f°%s",
                    kotlin.math.abs(e.centerLat), if (e.centerLat >= 0) tr("N") else tr("S"), kotlin.math.abs(e.centerLon), if (e.centerLon >= 0) tr("E") else tr("W"))))
            }
        }
    }
}

@Composable
private fun ShowerCard(s: ShowerPeak, onFind: () -> Unit) {
    val c = when { s.radiantAlt < 10 || s.moonIllumination > 0.6 -> Bad; s.moonIllumination > 0.3 -> Fair; else -> Good }
    Section(s.shower.name, action = { Tag(s.rating, c) }) {
        LabelRow(tr("Peak"), "${Fmt.dayTime(s.peak)} · ${Fmt.until(s.peak)}", Teal, icon = {
            ArtImage(36.dp, "meteors") { cv, sz -> com.polemarxos.nightframe.art.Art.draw(cv, sz, com.polemarxos.nightframe.art.ArtKind.Meteors) }
        })
        LabelRow(tr("Up to"), tr("{0} meteors/hour (ZHR)", s.shower.zhr))
        LabelRow(tr("From here"), tr("about {0} per hour", s.expected))
        LabelRow(tr("Moon"), tr("{0}% lit", (s.moonIllumination * 100).toInt()))
        s.bestMs?.let { LabelRow(tr("Best time"), tr("{0} · radiant {1} high", Fmt.time(it), Fmt.deg(s.radiantAlt))) }
        Spacer(Modifier.height(2.dp))
        Hint(tr("From {0}. Watch a wide area of sky ~40° away from the radiant; a wide lens on intervals catches the most.", s.shower.parent))
        // Where they come from: the radiant in the sky finder
        FindButton(tr("Where the meteors come from")) { onFind() }
    }
}
