package com.polemarxos.nightframe.ui

import androidx.compose.ui.graphics.asImageBitmap
import com.polemarxos.nightframe.i18n.tr
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.filled.Explore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polemarxos.nightframe.astro.Sky
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

val Gold = Color(0xFFFFB547)
val Sunset = Color(0xFFFF7A45)
val Blue = Color(0xFF6EA8FF)
val MoonWhite = Color(0xFFE8E6DF)
val Violet = Color(0xFFB48CFF)
val Teal = Color(0xFF4FD1C5)
val Good = Color(0xFF4ADE80)
val Fair = Color(0xFFFACC15)
val Bad = Color(0xFFF87171)
val NightBg = Color(0xFF070B18)
val MoonShadow = Color(0xFF4A5068)
val MoonRim = Color(0xFF8A90A6)

val AppColors = darkColorScheme(
    primary = Violet,
    onPrimary = Color(0xFF22104A),
    primaryContainer = Color(0xFF2E1E5C),
    onPrimaryContainer = Color(0xFFE6DAFF),
    secondary = Gold,
    onSecondary = Color(0xFF3A2400),
    secondaryContainer = Color(0xFF3C2A12),
    onSecondaryContainer = Color(0xFFFFE2B8),
    tertiary = Blue,
    background = NightBg,
    surface = NightBg,
    surfaceContainer = Color(0xFF11172B),
    surfaceContainerLow = Color(0xFF0C1122),
    surfaceContainerHigh = Color(0xFF182038),
    surfaceContainerHighest = Color(0xFF212A45),
    onSurfaceVariant = Color(0xFFA7AEC6),
    outline = Color(0xFF3A4366),
    error = Bad,
)

@Composable
fun Section(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    ElevatedCard(modifier.fillMaxWidth(), colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                action?.invoke()
            }
            content()
        }
    }
}

@Composable
fun LabelRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface, dot: Color? = null, icon: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { icon(); Spacer(Modifier.width(8.dp)) }
        else if (dot != null) { Dot(dot); Spacer(Modifier.width(8.dp)) }
        Text(label, Modifier.weight(0.5f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(value, Modifier.weight(0.5f), style = MaterialTheme.typography.bodyMedium, color = valueColor)
    }
}

@Composable
fun Dot(c: Color, size: Dp = 8.dp) = Canvas(Modifier.size(size)) { drawCircle(c) }

@Composable
fun SwitchRow(label: String, hint: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange, enabled = enabled)
    }
}

/** Opens the sky finder (camera + arrows) for the Moon or the Milky Way. */
@Composable
fun FindButton(text: String, onClick: () -> Unit) {
    androidx.compose.material3.FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Explore, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

/** A picture from [com.polemarxos.nightframe.art.Art], drawn once into a bitmap ([key] says when to redraw). */
@Composable
fun ArtImage(size: Dp, key: Any, draw: (android.graphics.Canvas, Float) -> Unit) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }.coerceAtLeast(8)
    val bmp = androidx.compose.runtime.remember(key, px) { com.polemarxos.nightframe.art.Art.bitmap(px, draw).asImageBitmap() }
    androidx.compose.foundation.Image(bmp, null, Modifier.size(size))
}

/** A small planet picture. */
@Composable
fun PlanetImage(t: com.polemarxos.nightframe.astro.Target, size: Dp = 24.dp) =
    ArtImage(size, t) { c, s -> com.polemarxos.nightframe.art.Art.planet(c, s, t) }

/** How an eclipse looks (from here when visible). */
@Composable
fun EclipseImage(e: com.polemarxos.nightframe.astro.Eclipse, size: Dp) {
    val kind = com.polemarxos.nightframe.art.Art.kindOf(e); val cover = com.polemarxos.nightframe.art.Art.coverOf(e)
    ArtImage(size, "$kind$cover") { c, s -> com.polemarxos.nightframe.art.Art.draw(c, s, kind, cover) }
}

@Composable
fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun BigValue(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        FitText(value, MaterialTheme.typography.titleLarge.copy(color = color, fontWeight = FontWeight.SemiBold))
        FitText(label, MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
    }
}

/** A small rounded label. */
@Composable
fun Tag(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.16f)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** One line of text that gets smaller instead of being cut off (narrow phones, large font). */
@Composable
fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val max = if (style.fontSize.isSp) style.fontSize else 14.sp
    BasicText(text, modifier, style = style, maxLines = 1, softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = max, stepSize = 0.5.sp))
}

fun scoreColor(s: Int): Color = when {
    s >= 60 -> Good
    s >= 40 -> Fair
    else -> Bad
}

/** Formatting in the phone's time zone. */
object Fmt {
    var zone: ZoneId = ZoneId.systemDefault()
    /** Fixed "now" for screenshots; null = the real time. */
    var fixedNow: Long? = null
    fun now(): Long = fixedNow ?: System.currentTimeMillis()
    // Dates in the app's language (English or Greek), whatever the phone's language
    private fun f(p: String) = DateTimeFormatter.ofPattern(p, com.polemarxos.nightframe.i18n.Lang.locale)
    fun time(ms: Long?): String = ms?.let { Instant.ofEpochMilli(it).atZone(zone).format(f("HH:mm")) } ?: "—"
    fun day(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(f("EEE d MMM"))
    fun dayYear(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(f("EEE d MMM yyyy"))
    fun dayTime(ms: Long?): String = ms?.let { Instant.ofEpochMilli(it).atZone(zone).format(f("EEE d MMM, HH:mm")) } ?: "—"
    fun date(d: java.time.LocalDate): String = d.format(f("EEE d MMM yyyy"))
    fun shortDate(d: java.time.LocalDate): String = d.format(f("EEE d MMM"))
    fun span(a: Long?, b: Long?) = if (a == null && b == null) "—" else "${time(a)} – ${time(b)}"
    fun deg(v: Double) = String.format(Locale.US, "%.0f°", v)
    fun dir(az: Double) = String.format(Locale.US, "%s %.0f°", Sky.compass(az), (az % 360 + 360) % 360)
    fun minutes(m: Int) = if (m >= 60) tr("{0} h {1} min", m / 60, m % 60) else tr("{0} min", m)
    fun km(v: Double) = String.format(com.polemarxos.nightframe.i18n.Lang.locale, "%,d km", v.toLong())
    /** "in 3 days", "in 5 h", "today", "2 days ago" */
    fun until(ms: Long, now: Long = now()): String {
        val d = ms - now
        val h = abs(d) / 3_600_000
        return when {
            d < 0 && h < 1 -> tr("now")
            d < 0 -> if (h < 48) tr("{0} h ago", h) else tr("{0} days ago", h / 24)
            h < 1 -> tr("in {0} min", d / 60_000)
            h < 48 -> tr("in {0} h", h)
            else -> tr("in {0} days", h / 24)
        }
    }
}

/**
 * Draws the Moon as lit by the Sun: [phaseAngle] 0 new, 90 first quarter (right half lit in the north), 180 full.
 * [south] mirrors it for the southern hemisphere.
 */
fun DrawScope.moon(center: Offset, r: Float, phaseAngle: Double, south: Boolean = false, lit: Color = MoonWhite, dark: Color = MoonShadow) {
    // The shadowed part is drawn clearly lighter than the background, with a rim, so the shape of the phase always shows
    drawCircle(dark, r, center)
    val a = Math.toRadians(((phaseAngle % 360) + 360) % 360)
    val k = cos(a).toFloat() // +1 new, -1 full
    val waxing = a < Math.PI
    // Lit limb on the right while waxing (north)
    val right = waxing != south
    val path = Path()
    val steps = 64
    for (i in 0..steps) {
        val y = -r + 2 * r * i / steps
        val x = sqrt((r * r - y * y).coerceAtLeast(0f))
        val px = if (right) x else -x
        if (i == 0) path.moveTo(center.x + px, center.y + y) else path.lineTo(center.x + px, center.y + y)
    }
    for (i in steps downTo 0) {
        val y = -r + 2 * r * i / steps
        val x = sqrt((r * r - y * y).coerceAtLeast(0f)) * k
        val px = if (right) x else -x
        path.lineTo(center.x + px, center.y + y)
    }
    path.close()
    drawPath(path, lit)
    drawCircle(MoonRim, r, center, style = androidx.compose.ui.graphics.drawscope.Stroke(maxOf(1f, r * 0.05f)))
}

@Composable
fun MoonPicture(phaseAngle: Double, size: Dp, south: Boolean = false, modifier: Modifier = Modifier) {
    Box(modifier.size(size)) {
        Canvas(Modifier.size(size)) {
            drawCircle(MoonWhite.copy(alpha = 0.08f), this.size.minDimension / 2)
            moon(center, this.size.minDimension / 2 * 0.86f, phaseAngle, south)
        }
    }
}
