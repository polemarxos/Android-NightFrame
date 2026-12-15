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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.polemarxos.nightframe.astro.CoreNight
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.Sky
import com.polemarxos.nightframe.astro.Target
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun MilkyWayScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val c = vm.core
        if (c == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        Section(tr("Galactic core tonight"), action = { Tag(c.label, coreColor(c.rating, c.visible)) }) {
            if (c.visible) {
                LabelRow(tr("Visible (dark sky)"), Fmt.span(c.window.start, c.window.end), Violet, Violet)
                LabelRow(tr("Without moonlight"), if (c.moonFree.ok) "${Fmt.span(c.moonFree.start, c.moonFree.end)} (${Fmt.minutes(c.moonFree.minutes)})" else tr("Moon up the whole time"))
                LabelRow(tr("Best moment"), Fmt.time(c.bestMs), Gold)
                LabelRow(tr("Height then"), Fmt.deg(c.bestAlt))
                LabelRow(tr("Direction then"), Fmt.dir(c.bestAz))
            } else Hint(tr("Not visible tonight: the core is below {0}° whenever the sky is fully dark.", MilkyWay.minAltitude.toInt()))
            LabelRow(tr("Core rises"), c.coreRise?.let { "${Fmt.dayTime(it)}" } ?: "—")
            LabelRow(tr("Core sets"), c.coreSet?.let { "${Fmt.dayTime(it)}" } ?: "—")
            LabelRow(tr("Moon"), tr("{0}% lit", (c.moonIllumination * 100).toInt()))
            FindButton(tr("Find the core in the sky")) { vm.openFinder(FindTarget.MilkyWay) }
            FindButton(tr("Find the Milky Way band")) { vm.openFinder(FindTarget.Band) }
        }
        NightChart(vm)
        Season(vm)
        Section(tr("Tips")) {
            Hint(tr("• Go at least 30–50 km from city lights and face the core's direction."))
            Hint(tr("• A thin crescent (under 15%) or a moon below the horizon keeps the sky dark."))
            Hint(tr("• The core is the bright centre of the galaxy, in Sagittarius. From Europe the best months are April to September; in early spring it rises only before dawn, in late summer it is up right after dusk."))
        }
    }
}

/** Heights of the core and the Moon through the night, over the darkness of the sky. */
@Composable
private fun NightChart(vm: AppViewModel) {
    val p = vm.place ?: return
    val data = remember(vm.date, p) {
        val start = vm.date.atTime(18, 0).atZone(vm.zone).toInstant().toEpochMilli()
        (0..72).map { i ->
            val t = start + i * 10 * 60_000L
            Triple(t, Sky.altAz(Target.Core, t, p).alt, Sky.altAz(Target.Moon, t, p).alt) to Sky.altAz(Target.Sun, t, p, refraction = false).alt
        }
    }
    Section(tr("Tonight's sky, 18:00 – 06:00")) {
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val n = data.size - 1
            fun x(i: Int) = size.width * i / n
            fun y(alt: Double) = (size.height * (1 - (alt.coerceIn(-10.0, 90.0) + 10) / 100)).toFloat()
            // Sky darkness: brighter band = twilight
            data.forEachIndexed { i, (_, sun) ->
                if (i == n) return@forEachIndexed
                val c = when {
                    sun > -6 -> Color(0xFF2A3A66)
                    sun > -12 -> Color(0xFF1C2850)
                    sun > -18 -> Color(0xFF141C3A)
                    else -> Color(0xFF0A0F22)
                }
                drawRect(c, Offset(x(i), 0f), Size(x(i + 1) - x(i) + 1, size.height))
            }
            // Horizon and 10° line
            drawLine(Color(0x66FFFFFF), Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
            drawLine(Color(0x33FFFFFF), Offset(0f, y(MilkyWay.minAltitude)), Offset(size.width, y(MilkyWay.minAltitude)), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            fun curve(sel: (Triple<Long, Double, Double>) -> Double, color: Color) {
                val path = Path()
                data.forEachIndexed { i, (t, _) -> val yy = y(sel(t)); if (i == 0) path.moveTo(x(i), yy) else path.lineTo(x(i), yy) }
                drawPath(path, color, style = Stroke(2.5.dp.toPx()))
            }
            curve({ it.third }, MoonWhite.copy(alpha = 0.8f))
            curve({ it.second }, Violet)
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("18", "20", "22", "00", "02", "04", "06").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(Violet); Spacer(Modifier.width(6.dp)); Hint(tr("Core height")); Spacer(Modifier.width(16.dp))
            Dot(MoonWhite); Spacer(Modifier.width(6.dp)); Hint(tr("Moon height"))
        }
        Hint(tr("Darker background = darker sky. Dashed line: 10° above the horizon."))
    }
}

@Composable
private fun Season(vm: AppViewModel) {
    val nights = vm.season
    Section(tr("Milky Way season (next 12 months)")) {
        if (nights.isEmpty()) { LinearProgressIndicator(Modifier.fillMaxWidth()); Hint(tr("Checking every night of the year…")); return@Section }
        // Moon-free rating per month
        val months = nights.groupBy { it.date.withDayOfMonth(1) }.toList().take(12)
        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
            val w = size.width / 12
            val max = months.maxOfOrNull { (_, l) -> l.sumOf { it.rating } }?.coerceAtLeast(1) ?: 1
            months.forEachIndexed { i, (_, l) ->
                val v = l.sumOf { it.rating }.toFloat() / max
                val h = (size.height - 2) * v.coerceAtLeast(0.02f)
                drawRect(if (v > 0.5f) Violet else Violet.copy(alpha = 0.45f), Offset(i * w + w * 0.18f, size.height - h), Size(w * 0.64f, h))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            months.forEach { (m, _) ->
                Text(m.month.getDisplayName(TextStyle.NARROW_STANDALONE, com.polemarxos.nightframe.i18n.Lang.locale), Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (vm.seasonLoading) Hint(tr("Still checking…"))
        val best = MilkyWay.bestNights(nights, 10)
        if (best.isEmpty()) Hint(tr("No good nights found yet."))
        else {
            Spacer(Modifier.height(4.dp))
            Text(tr("Best nights"), style = MaterialTheme.typography.titleSmall)
            best.forEach { n -> BestNightRow(n) { vm.pickDate(n.date); vm.openTab(Tab.Tonight) } }
            Hint(tr("Tap a night to plan it."))
        }
    }
}

@Composable
private fun BestNightRow(n: CoreNight, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (n.date.year == Sky.localDate(Fmt.now(), Fmt.zone).year) Fmt.shortDate(n.date) else "${Fmt.shortDate(n.date)} ${n.date.year}",
                style = MaterialTheme.typography.bodyMedium)
            Text("${Fmt.span(n.moonFree.start, n.moonFree.end)} · ${Fmt.dir(n.bestAz)} · ${tr("{0} high", Fmt.deg(n.bestAlt))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Tag(n.label, coreColor(n.rating, n.visible))
    }
}
