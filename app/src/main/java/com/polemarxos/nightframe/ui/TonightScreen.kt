package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.polemarxos.nightframe.astro.NightScore
import com.polemarxos.nightframe.astro.Quarter
import com.polemarxos.nightframe.astro.Sky

@Composable
fun TonightScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val sun = vm.sun
        if (sun == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        ScoreCard(vm)
        Section(tr("Sun & light")) {
            LabelRow(tr("Sunrise"), "${Fmt.time(sun.sunrise)}  ·  ${sun.sunriseAz?.let(Fmt::dir) ?: "—"}", Gold, Gold)
            LabelRow(tr("Sunset"), "${Fmt.time(sun.sunset)}  ·  ${sun.sunsetAz?.let(Fmt::dir) ?: "—"}", Sunset, Sunset)
            LabelRow(tr("Golden hour (morning)"), Fmt.span(sun.morningGolden.start, sun.morningGolden.end), dot = Gold)
            LabelRow(tr("Golden hour (evening)"), Fmt.span(sun.eveningGolden.start, sun.eveningGolden.end), dot = Gold)
            LabelRow(tr("Blue hour (morning)"), Fmt.span(sun.morningBlue.start, sun.morningBlue.end), dot = Blue)
            LabelRow(tr("Blue hour (evening)"), Fmt.span(sun.eveningBlue.start, sun.eveningBlue.end), dot = Blue)
            LabelRow(tr("Civil twilight"), Fmt.span(sun.civilDawn, sun.civilDusk))
            LabelRow(tr("Nautical twilight"), Fmt.span(sun.nauticalDawn, sun.nauticalDusk))
            LabelRow(tr("Astronomical dark"), if (sun.night.ok) Fmt.span(sun.night.start, sun.night.end) else tr("No full darkness tonight"), Violet, Violet)
            sun.dayLengthMinutes?.let { LabelRow(tr("Day length"), Fmt.minutes(it)) }
        }
        vm.moon?.let { m ->
            Section(tr("Moon"), Modifier.clickable { vm.openTab(Tab.Moon) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoonPicture(m.phaseAngle, 64.dp, south = (vm.place?.lat ?: 0.0) < 0)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.phaseName, style = MaterialTheme.typography.titleMedium)
                        Text(tr("{0}% lit · day {1}", m.percent, "%.1f".format(com.polemarxos.nightframe.i18n.Lang.locale, m.ageDays)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (m.pos.alt > 0) tr("Up now: {0} high, {1}", Fmt.deg(m.pos.alt), Fmt.dir(m.pos.az)) else tr("Below the horizon"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                vm.moonEvents.forEach { e ->
                    LabelRow(if (e.rise) tr("Moonrise") else tr("Moonset"), "${Fmt.time(e.ms)}${if (Sky.localDate(e.ms, vm.zone) != vm.date) " " + tr("next day") else ""} · ${Sky.compass(e.az)}",
                        dot = if (e.rise) MoonWhite else Color.Gray)
                }
                vm.phases.firstOrNull { it.quarter == Quarter.Full && it.ms > Fmt.now() }?.let {
                    LabelRow(tr("Next full moon"), "${Fmt.day(it.ms)} · ${Fmt.until(it.ms)}", MoonWhite)
                }
            }
        }
        vm.core?.let { c ->
            Section(tr("Milky Way core"), Modifier.clickable { vm.openTab(Tab.MilkyWay) }, action = { Tag(c.label, coreColor(c.rating, c.visible)) }) {
                if (!c.visible) Hint(tr("The core does not rise high enough in a dark sky tonight. See the Milky Way tab for the best nights."))
                else {
                    LabelRow(tr("Visible (dark sky)"), Fmt.span(c.window.start, c.window.end), Violet)
                    LabelRow(tr("Without moonlight"), if (c.moonFree.ok) Fmt.span(c.moonFree.start, c.moonFree.end) else tr("Moon up the whole time"))
                    LabelRow(tr("Best moment"), "${Fmt.time(c.bestMs)} · ${tr("{0} high", Fmt.deg(c.bestAlt))}")
                    LabelRow(tr("Look towards"), Fmt.dir(c.bestAz))
                }
            }
        }
        val pl = vm.planets.filter { it.visible }
        if (pl.isNotEmpty()) Section(tr("Planets tonight")) {
            pl.forEach { p ->
                LabelRow(p.target.label, "${Fmt.time(p.bestMs)} · ${Sky.compass(p.bestAz)} · ${tr("mag")} ${"%.1f".format(com.polemarxos.nightframe.i18n.Lang.locale, p.magnitude)}", icon = { PlanetImage(p.target, 22.dp) })
            }
            Hint(tr("Time and direction when each is highest in a dark sky. Constellations: {0}.", pl.joinToString { tr("{0} in {1}", it.target.label, tr(it.constellation)) }))
        }
        NextUp(vm)
    }
}

@Composable
private fun ScoreCard(vm: AppViewModel) {
    val s = vm.score ?: return
    Section(tr("Night sky score"), action = {
        if (!vm.previewOnly) IconButton(onClick = { vm.refreshForecast() }) { Icon(Icons.Filled.Refresh, tr("Refresh forecast")) }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${s.score}", style = MaterialTheme.typography.displayMedium, color = scoreColor(s.score), fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(s.label, style = MaterialTheme.typography.titleMedium, color = scoreColor(s.score))
                Text(
                    when {
                        s.withClouds -> tr("Clouds in the dark hours: {0}%", s.avgCloud ?: 0)
                        vm.forecastFailed -> tr("No cloud forecast (offline): moon and darkness only")
                        else -> tr("No cloud forecast for this date: moon and darkness only")
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                s.bestMs?.let { Text(tr("Best around {0}", Fmt.time(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        HourBars(s)
        if (vm.week.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Hint(tr("Next 7 nights"))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                vm.week.forEach { n -> DayChip(n, n.date == vm.date, Modifier.weight(1f)) { vm.pickDate(n.date) } }
            }
        }
    }
}

@Composable
private fun DayChip(n: NightScore, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier.clickable(onClick = onClick), shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(n.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, com.polemarxos.nightframe.i18n.Lang.locale),
                MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center))
            FitText("${n.score}", MaterialTheme.typography.titleSmall.copy(color = scoreColor(n.score), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        }
    }
}

/** Score of each hour from 18:00 to 06:00. */
@Composable
private fun HourBars(s: NightScore) {
    val labels = s.hours.map { Fmt.time(it.ms).take(2) }
    Column {
        Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            val n = s.hours.size
            val w = size.width / n
            s.hours.forEachIndexed { i, h ->
                val bh = (size.height - 4) * (h.score / 100f).coerceAtLeast(0.03f)
                drawRoundRect(
                    if (h.score == 0) Color(0x33FFFFFF) else scoreColor(h.score),
                    Offset(i * w + w * 0.15f, size.height - bh), Size(w * 0.7f, bh), CornerRadius(4f, 4f),
                )
                if (h.moonUp) drawCircle(MoonWhite, 3.dp.toPx(), Offset(i * w + w / 2, 4.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, l ->
                Text(if (i % 2 == 0) l else "", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Hint(tr("Bars: hourly score · white dot: Moon above the horizon"))
    }
}

@Composable
private fun NextUp(vm: AppViewModel) {
    val now = Fmt.now()
    fun ends(e: com.polemarxos.nightframe.astro.Eclipse) = (e.penumbralEnd ?: e.partialEnd ?: e.peak) > now
    val solar = vm.eclipses.firstOrNull { it.solar && ends(it) }
    val lunar = vm.eclipses.firstOrNull { !it.solar && ends(it) }
    val visible = vm.eclipses.firstOrNull { ends(it) && it.visibility != com.polemarxos.nightframe.astro.Visibility.None && it.kind != io.github.cosinekitty.astronomy.EclipseKind.Penumbral }
    val shower = vm.showers.firstOrNull { it.peak > now - 12 * 3_600_000L }
    val conj = vm.conjunctions.firstOrNull { it.ms > now && it.visible }
    if (solar == null && lunar == null && shower == null && conj == null) return
    Section(tr("Coming up"), Modifier.clickable { vm.openTab(Tab.Events) }) {
        solar?.let { EventRow(tr("Next solar eclipse"), it.title, Fmt.dayYear(it.peak), it.visibility.label, Gold) { EclipseImage(it, 44.dp) } }
        lunar?.let { EventRow(tr("Next lunar eclipse"), it.title, Fmt.dayYear(it.peak), it.visibility.label, if (it.bloodMoon) Bad else MoonWhite) { EclipseImage(it, 44.dp) } }
        if (visible != null && visible != solar && visible != lunar) EventRow(tr("Next eclipse you can see"), visible.title, Fmt.dayYear(visible.peak), Fmt.until(visible.peak), Good) { EclipseImage(visible, 44.dp) }
        shower?.let { EventRow(tr("Meteor shower"), it.shower.name, Fmt.day(it.peak), it.rating, Teal) { ArtImage(44.dp, "meteors") { c, s -> com.polemarxos.nightframe.art.Art.draw(c, s, com.polemarxos.nightframe.art.ArtKind.Meteors) } } }
        conj?.let { EventRow(tr("Close pairing"), "${it.a.label} & ${it.b.label}", Fmt.day(it.ms), tr("{0}° apart", "%.1f".format(com.polemarxos.nightframe.i18n.Lang.locale, it.separation)), Blue) }
    }
}

/** Small label, a title and the date with extra detail: nothing gets cut on narrow phones. */
@Composable
private fun EventRow(label: String, title: String, date: String, detail: String, color: Color, image: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (image != null) { image(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.bodyLarge, color = color)
            Text("$date · $detail", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

fun coreColor(rating: Int, visible: Boolean) = when {
    !visible -> Color.Gray
    rating >= 45 -> Good
    rating >= 20 -> Fair
    else -> Bad
}

fun planetColor(t: com.polemarxos.nightframe.astro.Target) = when (t) {
    com.polemarxos.nightframe.astro.Target.Mercury -> Color(0xFFBDB5A6)
    com.polemarxos.nightframe.astro.Target.Venus -> Color(0xFFFFF1C1)
    com.polemarxos.nightframe.astro.Target.Mars -> Color(0xFFFF7B54)
    com.polemarxos.nightframe.astro.Target.Jupiter -> Color(0xFFF3D2A2)
    com.polemarxos.nightframe.astro.Target.Saturn -> Color(0xFFE8D08A)
    com.polemarxos.nightframe.astro.Target.Moon -> MoonWhite
    com.polemarxos.nightframe.astro.Target.Sun -> Gold
    com.polemarxos.nightframe.astro.Target.Core -> Violet
}
