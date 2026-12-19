package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.polemarxos.nightframe.astro.PhaseEvent
import com.polemarxos.nightframe.astro.Quarter
import com.polemarxos.nightframe.astro.Sky
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun MoonScreen(vm: AppViewModel) {
    val south = (vm.place?.lat ?: 0.0) < 0
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val m = vm.moon
        if (m == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        Section(if (vm.date == LocalDate.now(vm.zone)) tr("Right now") else "${Fmt.shortDate(vm.date)}, 22:00") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MoonPicture(m.phaseAngle, 96.dp, south)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(m.phaseName, style = MaterialTheme.typography.titleLarge)
                    Text(tr("{0}% lit", m.percent), style = MaterialTheme.typography.titleMedium, color = MoonWhite)
                    Text(tr("Moon day {0} of 29.5", "%.1f".format(com.polemarxos.nightframe.i18n.Lang.locale, m.ageDays)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (m.waxing) tr("Waxing (growing)") else tr("Waning (shrinking)"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LabelRow(tr("Distance"), Fmt.km(m.distanceKm))
            LabelRow(tr("Position"), if (m.pos.alt > 0) "${tr("{0} high", Fmt.deg(m.pos.alt))} · ${Fmt.dir(m.pos.az)}" else tr("Below the horizon ({0})", Fmt.dir(m.pos.az)))
            vm.moonEvents.forEach { e ->
                LabelRow(if (e.rise) tr("Moonrise") else tr("Moonset"),
                    "${Fmt.time(e.ms)}${if (Sky.localDate(e.ms, vm.zone) != vm.date) " " + tr("(next day)") else ""} · ${Fmt.dir(e.az)}",
                    dot = if (e.rise) MoonWhite else Color.Gray)
            }
            FindButton(tr("Find the Moon in the sky")) { vm.openFinder(FindTarget.Moon) }
            Hint(tr("Tip: a full moon looks best in the minutes after moonrise, while the sky is still blue and the Moon sits low next to the landscape."))
        }
        MonthGrid(vm, south)
        val now = Fmt.now()
        val next = vm.phases.filter { it.ms > now }
        Section(tr("Next phases")) {
            next.take(8).forEach { PhaseRow(it, south) }
        }
        val specials = next.filter { it.quarter == Quarter.Full && (it.supermoon || it.micromoon || it.blueMoon) }
        Section(tr("Next 12 full moons")) {
            next.filter { it.quarter == Quarter.Full }.take(12).forEach { PhaseRow(it, south) }
            if (specials.isEmpty()) Hint(tr("No supermoon, micromoon or blue moon in the next months."))
            Hint(tr("Supermoon: closer than 363,000 km (looks up to 14% bigger than a micromoon). Blue moon: the second full moon in one calendar month."))
        }
        val blood = vm.eclipses.filter { !it.solar && it.peak > now }.take(4)
        if (blood.isNotEmpty()) Section(tr("Lunar eclipses")) {
            blood.forEach { e -> LabelRow(e.title, "${Fmt.dayYear(e.peak)} · ${e.visibility.label}", if (e.bloodMoon) Bad else MoonWhite) }
        }
    }
}

@Composable
private fun PhaseRow(p: PhaseEvent, south: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        MoonPicture(when (p.quarter) { Quarter.New -> 0.0; Quarter.First -> 90.0; Quarter.Full -> 180.0; Quarter.Last -> 270.0 }, 28.dp, south)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.bodyMedium, color = if (p.supermoon || p.blueMoon) Gold else MaterialTheme.colorScheme.onSurface)
            Text("${Fmt.dayTime(p.ms)} · ${Fmt.until(p.ms)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The Moon on every night of a month (at 22:00). Tap a day to open it on the Tonight tab. */
@Composable
private fun MonthGrid(vm: AppViewModel, south: Boolean) {
    var month by remember { mutableStateOf(YearMonth.from(vm.date)) }
    val today = LocalDate.now(vm.zone)
    val phases = remember(month, vm.zone) {
        (1..month.lengthOfMonth()).map { d -> Sky.moonPhaseAngle(month.atDay(d).atTime(22, 0).atZone(vm.zone).toInstant().toEpochMilli()) }
    }
    Section("${month.month.getDisplayName(TextStyle.FULL_STANDALONE, com.polemarxos.nightframe.i18n.Lang.locale).replaceFirstChar { it.uppercase() }} ${month.year}", action = {
        Row {
            IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Filled.ChevronLeft, tr("Previous month")) }
            IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Filled.ChevronRight, tr("Next month")) }
        }
    }) {
        val firstDow = month.atDay(1).dayOfWeek.value - 1 // Monday first
        Row(Modifier.fillMaxWidth()) {
            java.time.DayOfWeek.entries.forEach { d ->
                Text(d.getDisplayName(TextStyle.NARROW_STANDALONE, com.polemarxos.nightframe.i18n.Lang.locale), Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val cells = firstDow + month.lengthOfMonth()
        for (w in 0 until (cells + 6) / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val day = w * 7 + c - firstDow + 1
                    Box(Modifier.weight(1f).aspectRatio(0.8f), contentAlignment = Alignment.Center) {
                        if (day in 1..month.lengthOfMonth()) {
                            val date = month.atDay(day)
                            Column(
                                Modifier.fillMaxSize().padding(1.dp).clickable { vm.pickDate(date); vm.openTab(Tab.Tonight) },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                            ) {
                                Canvas(Modifier.fillMaxWidth(0.62f).aspectRatio(1f)) {
                                    if (date == today) drawCircle(Violet, size.minDimension / 2 + 2.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                                    moon(Offset(size.width / 2, size.height / 2), size.minDimension / 2, phases[day - 1], south)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text("$day", style = MaterialTheme.typography.labelSmall,
                                    color = if (date == today) Violet else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
    }
}
