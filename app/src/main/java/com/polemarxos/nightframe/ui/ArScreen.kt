package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.polemarxos.nightframe.astro.AltAz
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.MoonCalc
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.astro.Sky
import com.polemarxos.nightframe.astro.Target
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Which object the finder looks for. */
enum class FindTarget(private val en: String) {
    Moon("Moon"), MilkyWay("Core"), Band("Band"), Meteors("Meteors");
    val label: String get() = tr(en)
}

/** Phone orientation from the rotation-vector sensor, smoothed. Holds the device→world matrix (world: x east, y magnetic north, z up). */
private class Orientation(ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(SensorManager::class.java)
    private val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    var available = sensor != null
    val r = FloatArray(9).also { it[0] = 1f; it[4] = 1f; it[8] = 1f }
    private val raw = FloatArray(9)
    private var first = true
    var tick by mutableFloatStateOf(0f)

    fun start() { sensor?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    fun stop() { sm?.unregisterListener(this) }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(raw, e.values)
        val k = if (first) 1f else 0.15f
        first = false
        for (i in 0 until 9) r[i] += (raw[i] - r[i]) * k
        tick += 1f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** For screenshots: phone held upright, camera towards [az] (magnetic) and raised by [pitch] degrees. */
    fun pose(az: Double, pitch: Double) {
        val a = Math.toRadians(az); val p = Math.toRadians(pitch)
        val z = floatArrayOf((-sin(a) * cos(p)).toFloat(), (-cos(a) * cos(p)).toFloat(), (-sin(p)).toFloat())
        val y = floatArrayOf((-sin(a) * sin(p)).toFloat(), (-cos(a) * sin(p)).toFloat(), cos(p).toFloat())
        val x = floatArrayOf(y[1] * z[2] - y[2] * z[1], y[2] * z[0] - y[0] * z[2], y[0] * z[1] - y[1] * z[0])
        for (i in 0 until 3) { r[i * 3] = x[i]; r[i * 3 + 1] = y[i]; r[i * 3 + 2] = z[i] }
        available = true
        tick += 1f
    }
}

/** Long-side field of view of the back camera, degrees (a typical main camera if unknown). */
private fun cameraFov(ctx: Context): Float = try {
    val cm = ctx.getSystemService(CameraManager::class.java)
    val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
    val ch = cm.getCameraCharacteristics(id)
    val f = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first()
    val s = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!
    Math.toDegrees(2 * kotlin.math.atan(maxOf(s.width, s.height) / 2.0 / f)).toFloat()
} catch (_: Exception) { 66f }

/** What to look for and when: the time, the position and the text for the card. */
private data class Goal(val ms: Long, val pos: AltAz, val title: String, val detail: String, val note: String?)

private fun goal(target: FindTarget, later: Boolean, place: Place, now: Long, shower: com.polemarxos.nightframe.astro.ShowerPeak?): Goal = when (target) {
    FindTarget.Band -> bandGoal(later, place, now)
    FindTarget.Meteors -> meteorGoal(later, place, now, shower)
    FindTarget.Moon -> {
        val nextRise = Sky.riseSet(Target.Moon, place, true, now, 1.2)
        val t = if (later) nextRise ?: now else now
        val m = MoonCalc.now(t, place)
        val pos = Sky.altAz(Target.Moon, t, place)
        val note = when {
            later && nextRise == null -> tr("No moonrise in the next day.")
            !later && pos.alt < 0 -> tr("Below the horizon now.") + (nextRise?.let { " " + tr("It rises at {0}: tap Moonrise.", Fmt.time(it)) } ?: "")
            else -> null
        }
        Goal(t, pos, "${tr("Moon")} · ${m.phaseName} · ${tr("{0}% lit", m.percent)}", "${tr("{0} high", Fmt.deg(pos.alt))} · ${Fmt.dir(pos.az)}", note)
    }
    FindTarget.MilkyWay -> {
        // After midnight it is still last evening's night
        val today = Sky.localDate(now, Fmt.zone)
        val nightOf = if (Sky.localDate(now - 12 * 3_600_000L, Fmt.zone) != today) today.minusDays(1) else today
        val night = MilkyWay.night(nightOf, Fmt.zone, place, stepMin = 10)
        val t = if (later) night.bestMs ?: now else now
        val pos = Sky.altAz(Target.Core, t, place)
        val note = when {
            later && !night.visible -> tr("The core is not up in a dark sky tonight. Shown: where it is now.")
            !later && pos.alt < 0 -> tr("Below the horizon now.") + if (night.visible) " " + tr("Tap Best time for tonight.") else ""
            !later && Sky.altAz(Target.Sun, now, place).alt > -12 -> tr("The sky is still too bright to see it.") + if (night.visible) " " + tr("Best at {0}.", Fmt.time(night.bestMs)) else ""
            else -> null
        }
        Goal(t, pos, tr("Milky Way core (in Sagittarius)"), "${tr("{0} high", Fmt.deg(pos.alt))} · ${Fmt.dir(pos.az)}", note)
    }
}

/** The radiant: the point the shower's meteors seem to come from. "Best time" is when it is highest in the dark on the peak night. */
private fun meteorGoal(later: Boolean, place: Place, now: Long, sp: com.polemarxos.nightframe.astro.ShowerPeak?): Goal {
    if (sp == null) return Goal(now, AltAz(-90.0, 0.0), tr("Meteor showers"), "", tr("No meteor shower in the coming year."))
    val t = if (later) sp.bestMs ?: sp.peak else now
    val pos = Sky.altAzOf(sp.shower.raHours, sp.shower.dec, t, place)
    val day = 86_400_000L
    val active = abs(sp.peak - now) < 3 * day
    val note = when {
        !later && pos.alt < 0 -> tr("The radiant is below the horizon now.") + " " + tr("Tap Best time.")
        !active && !later -> tr("Peak: {0} ({1}).", Fmt.dayTime(sp.peak), Fmt.until(sp.peak)) + " " + tr("Meteors fly out from this point; look about 40° away from it.")
        else -> tr("Meteors fly out from this point, anywhere in the sky; look about 40° away from it.")
    }
    return Goal(t, pos, tr("{0} radiant · in {1}", sp.shower.name, com.polemarxos.nightframe.astro.SkyEvents.constellationOf(sp.shower.raHours, sp.shower.dec)),
        "${tr("{0} high", Fmt.deg(pos.alt))} · ${Fmt.dir(pos.az)}", note)
}

/** Which part of the band lies at galactic longitude [l] (degrees), and how bright it is (0..1). */
private fun bandPart(l: Int): Pair<String, Double> = when ((l % 360 + 360) % 360) {
    in 0..19, in 345..359 -> "the core (Sagittarius)" to 1.0
    in 20..49 -> "Scutum and Aquila" to 0.8
    in 50..95 -> "Cygnus" to 0.75
    in 96..140 -> "Cassiopeia" to 0.5
    in 141..170 -> "Perseus" to 0.42
    in 171..205 -> "Auriga and Taurus" to 0.38
    in 206..245 -> "Monoceros, by Orion" to 0.42
    in 246..290 -> "Puppis and Vela" to 0.6
    in 291..320 -> "Carina and Crux" to 0.85
    else -> "Scorpius" to 0.9
}

private fun bandGoal(later: Boolean, place: Place, now: Long): Goal {
    val sd = com.polemarxos.nightframe.astro.SunDay.of(Sky.localDate(now, Fmt.zone), Fmt.zone, place)
    val dusk = sd.astroDusk
    val t = if (later && dusk != null && dusk > now) dusk else now
    // The brightest part well above the haze near the horizon
    val best = Sky.galacticPlane(t, place, 5).maxByOrNull { (l, h) ->
        if (h.alt < 12) -1.0 else bandPart(l).second * minOf(1.0, (h.alt - 12) / 20 + 0.4)
    }
    val (l, pos) = best ?: (0 to AltAz(-90.0, 0.0))
    val up = pos.alt >= 12
    val sun = Sky.altAz(Target.Sun, t, place).alt
    val note = when {
        later && (dusk == null || dusk <= now) -> if (dusk == null) tr("No full darkness tonight.") else tr("It is already fully dark.")
        !up -> tr("The Milky Way is too low in the sky right now.")
        sun > -12 -> tr("Still too bright to see it.") + (dusk?.takeIf { it > now }?.let { " " + tr("Full darkness at {0}.", Fmt.time(it)) } ?: "")
        else -> tr("Follow the faint glowing band from here across the sky.")
    }
    return Goal(t, pos, if (up) tr("Brightest part: {0}", tr(bandPart(l).first)) else tr("Milky Way band"), "${tr("{0} high", Fmt.deg(pos.alt))} · ${Fmt.dir(pos.az)}", note)
}

@Composable
fun ArScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val place = vm.place ?: return
    // Portrait only while the finder is open
    DisposableEffect(Unit) {
        val a = ctx as? Activity
        val old = a?.requestedOrientation
        a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { if (old != null) a.requestedOrientation = old }
    }
    val orient = remember { Orientation(ctx) }
    DisposableEffect(Unit) {
        if (vm.previewOnly) orient.pose(vm.previewPose.first, vm.previewPose.second) else orient.start()
        onDispose { orient.stop() }
    }
    val fov = remember { cameraFov(ctx) }
    val catalog = remember { runCatching { SkyCatalog.get(ctx) }.getOrNull() }
    // "Now" moves on every 30 s
    var now by remember { mutableLongStateOf(Fmt.now()) }
    LaunchedEffect(Unit) { if (!vm.previewOnly) while (true) { delay(30_000); now = Fmt.now() } }
    var later by remember { mutableStateOf(false) }
    val drawn = vm.arDrawnSky || (!granted && !vm.previewOnly)
    val target = vm.arTarget
    // The shower chosen on the Events page, else the next one (or the one peaking now)
    val shower = vm.arShower ?: vm.showers.firstOrNull { it.peak > now - 2 * 86_400_000L }
    val g = remember(target, later, place, now, shower) { goal(target, later, place, now, shower) }
    val declination = remember(place) { GeomagneticField(place.lat.toFloat(), place.lon.toFloat(), place.elevation.toFloat(), now).declination }
    val moonPos = remember(g.ms) { Sky.altAz(Target.Moon, g.ms, place) }
    val sunPos = remember(g.ms) { Sky.altAz(Target.Sun, g.ms, place) }
    val phase = remember(g.ms) { Sky.moonPhaseAngle(g.ms) }
    val color = when (target) { FindTarget.Moon -> MoonWhite; FindTarget.Meteors -> Teal; else -> Violet }
    val name = when (target) { FindTarget.Moon -> tr("Moon"); FindTarget.MilkyWay -> tr("Milky Way core"); FindTarget.Band -> tr("Milky Way")
        FindTarget.Meteors -> shower?.shower?.name ?: tr("Meteors") }
    val painter = remember(catalog) { runCatching { SkyPainter(MilkyWayMap.get(ctx)) }.getOrNull() }
    val moonLit = remember(g.ms) { Sky.moonIllumination(g.ms) }
    val faint = remember(painter) { runCatching { FaintStars.get(MilkyWayMap.get(ctx)) }.getOrNull() }
    // Space taken by the top bar and the bottom card: the arrows stay between them
    var topPx by remember { mutableFloatStateOf(0f) }
    var cardTopPx by remember { mutableFloatStateOf(0f) }

    // Where the camera points (true north), for the turn / tilt text
    @Suppress("UNUSED_EXPRESSION") orient.tick
    val r = orient.r
    val heading = (Math.toDegrees(atan2(-r[2].toDouble(), -r[5].toDouble())) + declination + 360) % 360
    val pitch = Math.toDegrees(asin((-r[8]).toDouble().coerceIn(-1.0, 1.0)))
    val turn = ((g.pos.az - heading + 540) % 360) - 180
    val tilt = g.pos.alt - pitch
    val centered = abs(turn) < 4 && abs(tilt) < 4

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!drawn) CameraPreview()
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") orient.tick // redraw on every sensor update
            val viewImgH = if (size.height / size.width > 4f / 3f) size.height else size.width * 4f / 3f
            val f = (viewImgH / 2f) / tan(Math.toRadians(fov / 2.0)).toFloat()
            val scr = Screen(size.width, size.height, f)
            /** Camera-space direction (x right, y up, z forward) of an altitude/azimuth. */
            fun cam(h: AltAz): Triple<Float, Float, Float> {
                val az = Math.toRadians(h.az - declination); val alt = Math.toRadians(h.alt)
                val w0 = (sin(az) * cos(alt)).toFloat(); val w1 = (cos(az) * cos(alt)).toFloat(); val w2 = sin(alt).toFloat()
                return Triple(r[0] * w0 + r[3] * w1 + r[6] * w2, r[1] * w0 + r[4] * w1 + r[7] * w2, -(r[2] * w0 + r[5] * w1 + r[8] * w2))
            }
            fun project(h: AltAz): Offset? { val (x, y, z) = cam(h); return scr.at(x.toDouble(), y.toDouble(), z.toDouble()) }

            val sky = SkyCamera(g.ms, place, r, declination)
            fun unit(h: AltAz) = cam(h).let { (x, y, z) -> floatArrayOf(x, y, z) }
            val up = unit(AltAz(90.0, 0.0))
            /** Sine of the altitude of a camera-space direction. */
            fun sinAlt(x: Double, y: Double, z: Double) = ((x * up[0] + y * up[1] + z * up[2]) / sqrt(x * x + y * y + z * z)).toFloat()
            // The sky itself: colour, twilight, moonlight, haze and the Milky Way's real shape
            if (painter != null) {
                val light = SkyPainter.Light(up, unit(sunPos), unit(moonPos), sunPos.alt, moonPos.alt, moonLit,
                    mwAtLeast = if (target == FindTarget.MilkyWay || target == FindTarget.Band) 0.45f else 0.12f)
                val bmp = painter.paint(sky, scr, light, drawn).asImageBitmap()
                drawImage(bmp, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High)
            } else if (drawn) drawRect(skyColor(sunPos.alt))
            // Fainter stars disappear in twilight and moonlight, and near the horizon
            val dark = ((-6.0 - sunPos.alt) / 12.0).coerceIn(0.0, 1.0)
            val limit = (1.5 + 4.0 * dark - (if (moonPos.alt > 0) 1.2 * moonLit else 0.0)).toFloat()
            if (drawn && catalog != null) {
                // Constellation lines and names
                val lc = Color(0x3385A0E0)
                for (l in catalog.lines) {
                    var prev: Offset? = null
                    for (i in 0 until l.size / 3) {
                        val vx = l[i * 3]; val vy = l[i * 3 + 1]; val vz = l[i * 3 + 2]
                        val p = scr.at(sky.x(vx, vy, vz), sky.y(vx, vy, vz), sky.z(vx, vy, vz))
                        if (p != null && prev != null) drawLine(lc, prev, p, 1.dp.toPx())
                        prev = p
                    }
                }
                for (n in catalog.names) if (n.rank == 1) scr.at(sky.x(n.x, n.y, n.z), sky.y(n.x, n.y, n.z), sky.z(n.x, n.y, n.z))?.let {
                    label(com.polemarxos.nightframe.i18n.caps(n.name), it, Color(0x6699AADD), 9.5f)
                }
                // The faint stars that fill a dark sky, drawn in a few batches (by brightness and colour) to stay fast
                if (faint != null && limit > 5.3f) {
                    val buckets = Array(8) { FloatArray(4096) }; val counts = IntArray(8)
                    for (k in faint.mag.indices) {
                        val fm = faint.mag[k] + (5.5f - limit).coerceAtLeast(0f) * 0.5f
                        if (fm > limit + 1.8f) continue
                        val cx = sky.x(faint.x[k], faint.y[k], faint.z[k]); val cy = sky.y(faint.x[k], faint.y[k], faint.z[k]); val cz = sky.z(faint.x[k], faint.y[k], faint.z[k])
                        if (cz < 0.3) continue
                        val p = scr.at(cx, cy, cz) ?: continue
                        if (p.x < 0 || p.y < 0 || p.x > size.width || p.y > size.height) continue
                        val sa = sinAlt(cx, cy, cz)
                        if (sa < 0.04f) continue
                        // Brightness step 0..3, one less near the horizon
                        val lv = ((7.5f - fm) / 0.55f).toInt().coerceIn(0, 3) - (if (sa < 0.15f) 1 else 0)
                        if (lv < 0) continue
                        val bi = lv * 2 + if (faint.warm[k]) 1 else 0
                        if (counts[bi] + 2 > buckets[bi].size) buckets[bi] = buckets[bi].copyOf(buckets[bi].size * 2)
                        buckets[bi][counts[bi]++] = p.x; buckets[bi][counts[bi]++] = p.y
                    }
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeCap = android.graphics.Paint.Cap.ROUND }
                    val nc = drawContext.canvas.nativeCanvas
                    for (bi in 0 until 8) if (counts[bi] > 0) {
                        val lv = bi / 2
                        paint.color = (if (bi % 2 == 1) 0xFFEAD0 else 0xE6EEFF) or (((0.22f + lv * 0.17f) * 255).toInt() shl 24)
                        paint.strokeWidth = (0.9f + lv * 0.35f).dp.toPx()
                        nc.drawPoints(buckets[bi], 0, counts[bi], paint)
                    }
                }
                // Stars: size and glow by brightness, their real colours, dimmed by haze low down
                for (st in catalog.stars) {
                    val cx = sky.x(st.x, st.y, st.z); val cy = sky.y(st.x, st.y, st.z); val cz = sky.z(st.x, st.y, st.z)
                    val p = scr.at(cx, cy, cz) ?: continue
                    if (p.x < -20 || p.y < -20 || p.x > size.width + 20 || p.y > size.height + 20) continue
                    val sa = sinAlt(cx, cy, cz)
                    if (sa < 0) continue
                    val mag = st.mag + 0.25f / (sa + 0.05f) - 0.25f // extinction: dimmer near the horizon
                    if (mag > limit) continue
                    val a = ((limit - mag) / 1.2f).coerceIn(0.15f, 1f)
                    val rad = ((5.6f - mag) * 0.42f).coerceIn(0.45f, 3.2f).dp.toPx()
                    val c = starColor(st.bv)
                    if (mag < 2.2f) drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.35f * a), Color.Transparent), p, rad * 5f), rad * 5f, p)
                    drawCircle(c.copy(alpha = a), rad, p)
                    if (mag < 1.2f) drawCircle(Color.White.copy(alpha = a), rad * 0.45f, p)
                    if (st.name.isNotEmpty() && st.mag < 1.6f) label(st.name, p + Offset(0f, -rad - 6.dp.toPx()), Color(0x99DDE4F5), 10.5f)
                }
            }
            // The ground: dark below the horizon (see-through over the camera)
            val ground = Path()
            val xs = DoubleArray(8); val ys = DoubleArray(8); val zs = DoubleArray(8)
            for (a0 in 0 until 360 step 10) {
                // In the drawn sky: low hills along the horizon
                fun hill(a: Double) = if (drawn) 0.9 + 0.7 * sin(Math.toRadians(a * 3.0)) + 0.45 * sin(Math.toRadians(a * 7.0 + 40)) + 0.25 * sin(Math.toRadians(a * 17.0)) else 0.0
                val ring = listOf(AltAz(hill(a0.toDouble()), a0.toDouble()), AltAz(hill(a0 + 5.0), a0 + 5.0), AltAz(hill(a0 + 10.0), a0 + 10.0), AltAz(-30.0, a0 + 10.0),
                    AltAz(-89.0, a0 + 10.0), AltAz(-89.0, a0.toDouble()), AltAz(-60.0, a0.toDouble()), AltAz(-30.0, a0.toDouble()))
                ring.forEachIndexed { i, h -> val (x, y, z) = cam(h); xs[i] = x.toDouble(); ys[i] = y.toDouble(); zs[i] = z.toDouble() }
                scr.polygon(xs, ys, zs, 8, ground)
            }
            drawPath(ground, if (drawn) Color(0xFF05070B) else Color(0x8C000000))
            // Horizon and compass points
            var last: Offset? = null
            for (a in 0..360 step 3) {
                val p = project(AltAz(0.0, a.toDouble()))
                if (p != null && last != null) drawLine(if (drawn) Color(0x40FFFFFF) else Color(0x88FFFFFF), last, p, 1.dp.toPx())
                last = p
            }
            listOf(0, 45, 90, 135, 180, 225, 270, 315).map { it to Sky.compass(it.toDouble()) }.forEach { (a, n) ->
                project(AltAz(0.0, a.toDouble()))?.let { label(n, it + Offset(0f, 22.dp.toPx()), Color(0xCCFFFFFF), if (n.length == 1) 15f else 12f, bold = n.length == 1) }
            }
            // In the drawn sky the Sun and Moon are always shown
            if (drawn) {
                if (target != FindTarget.Moon) project(moonPos)?.let {
                    drawCircle(Brush.radialGradient(listOf(Color(0x55DDE6FF), Color.Transparent), it, 40.dp.toPx()), 40.dp.toPx(), it)
                    moon(it, 10.dp.toPx(), phase, place.lat < 0); label(tr("Moon"), it + Offset(0f, 26.dp.toPx()), MoonWhite, 12f)
                }
                project(sunPos)?.let {
                    drawCircle(Brush.radialGradient(listOf(Color(0x88FFD27A), Color.Transparent), it, 60.dp.toPx()), 60.dp.toPx(), it)
                    drawCircle(Color(0xFFFFF1C8), 12.dp.toPx(), it); label(tr("Sun"), it + Offset(0f, 30.dp.toPx()), Gold, 12f)
                }
            }

            // The target: a marker when on screen, else an arrow at the edge pointing to it
            val p = project(g.pos)
            // Meteors: example trails flying out from the radiant, as they will look
            if (target == FindTarget.Meteors && p != null && g.pos.alt > -5) meteorTrails(p, f)
            val m = 34.dp.toPx()
            val top = topPx + 40.dp.toPx(); val bottom = (if (cardTopPx > 0) cardTopPx else size.height * 0.6f) - 40.dp.toPx()
            val inside = p != null && p.x in m..(size.width - m) && p.y in top..bottom
            if (p != null && inside) {
                val rad = 24.dp.toPx()
                drawCircle(color.copy(alpha = 0.15f), rad * 2f, p)
                drawCircle(if (centered) Good else color, rad * 1.5f, p, style = Stroke((if (centered) 4f else 2.5f).dp.toPx()))
                when (target) {
                    FindTarget.Moon -> moon(p, rad, phase, place.lat < 0)
                    FindTarget.Meteors -> radiant(p, rad, color)
                    else -> { drawCircle(Violet.copy(alpha = 0.55f), rad * 0.9f, p); drawCircle(Color.White, rad * 0.25f, p) }
                }
                label(name, p + Offset(0f, rad * 1.5f + 22.dp.toPx()), color, 15f, bold = true)
            } else if (bottom > top) {
                val (x, y, z) = cam(g.pos)
                // Screen direction towards the target; when it is right behind, the shorter turn
                var dx = x; var dy = -y
                // Far off (more than ~60°): point the way the text says (turn first, then tilt)
                if (z < 0.5f) { dx = turn.toFloat(); dy = -tilt.toFloat() }
                if (hypot(dx, dy) < 1e-3f) { dx = if (turn >= 0) 1f else -1f; dy = 0f }
                val len = hypot(dx, dy).coerceAtLeast(1e-4f)
                dx /= len; dy /= len
                val cx = size.width / 2; val cy = (top + bottom) / 2
                val hw = size.width / 2 - m; val hh = (bottom - top) / 2
                val t = minOf(if (abs(dx) > 1e-4f) hw / abs(dx) else Float.MAX_VALUE, if (abs(dy) > 1e-4f) hh / abs(dy) else Float.MAX_VALUE)
                val at = Offset(cx + dx * t, cy + dy * t)
                arrow(at, Math.toDegrees(atan2(dy, dx).toDouble()).toFloat(), color)
                // Label on the inner side of the arrow, never under the bars
                val lx = at.x.coerceIn(60.dp.toPx(), size.width - 60.dp.toPx())
                val ly = if (dy < -0.5f) at.y + 52.dp.toPx() else at.y - 36.dp.toPx()
                label(name, Offset(lx, ly), color, 14f, bold = true)
            }
            // Aim point in the middle
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(Color(0x99FFFFFF), 14.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
            drawCircle(Color(0x99FFFFFF), 2.dp.toPx(), c)
        }

        // Top: back, and camera or drawn sky
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp)
                .onGloballyPositioned { topPx = it.boundsInRoot().bottom },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.showAr = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back"), tint = Color.White) }
            FitText(tr("Sky finder"), MaterialTheme.typography.titleMedium.copy(color = Color.White), Modifier.weight(1f).padding(end = 8.dp))
            // At most half the bar, so the title always keeps its room
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth(0.55f)) {
                SegmentedButton(!drawn, { vm.arDrawnSky = false; if (!granted && !vm.previewOnly) ask.launch(Manifest.permission.CAMERA) },
                    SegmentedButtonDefaults.itemShape(0, 2), icon = {}) { FitText(tr("Camera"), MaterialTheme.typography.labelLarge.copy(color = androidx.compose.material3.LocalContentColor.current)) }
                SegmentedButton(drawn, { vm.arDrawnSky = true }, SegmentedButtonDefaults.itemShape(1, 2), icon = {}) { FitText(tr("Sky"), MaterialTheme.typography.labelLarge.copy(color = androidx.compose.material3.LocalContentColor.current)) }
            }
        }

        // Bottom: what to find and the guidance
        Surface(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth()
                .onGloballyPositioned { cardTopPx = it.boundsInRoot().top },
            shape = RoundedCornerShape(20.dp), color = Color(0xE6101628),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // What to find: a compact segmented row, so four names fit even with large text
                val cs = MaterialTheme.colorScheme
                Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, cs.outline, RoundedCornerShape(22.dp))) {
                    FindTarget.entries.forEachIndexed { i, t ->
                        if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(cs.outline))
                        val on = target == t
                        Box(Modifier.weight(1f).fillMaxHeight().background(if (on) cs.secondaryContainer else Color.Transparent)
                            .clickable { vm.arTarget = t; later = false }.padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            FitText(t.label, MaterialTheme.typography.labelLarge.copy(color = if (on) cs.onSecondaryContainer else cs.onSurface))
                        }
                    }
                }
                Text(
                    when {
                        !orient.available -> tr("This phone has no compass sensor")
                        centered -> tr("Right in front of you")
                        else -> guidance(turn, tilt)
                    },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                    color = if (centered) Good else Color.White, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
                Text(g.title, color = color, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Text("${if (later) Fmt.dayTime(g.ms) else tr("Now")} · ${g.detail}", color = Color(0xCCFFFFFF),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                g.note?.let { Text(it, color = Fair, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!later, { later = false }, SegmentedButtonDefaults.itemShape(0, 2), icon = {}) { FitText(tr("Now"), MaterialTheme.typography.labelLarge.copy(color = androidx.compose.material3.LocalContentColor.current)) }
                    SegmentedButton(later, { later = true }, SegmentedButtonDefaults.itemShape(1, 2), icon = {}) {
                        FitText(when (target) { FindTarget.Moon -> tr("Moonrise"); FindTarget.MilkyWay, FindTarget.Meteors -> tr("Best time"); FindTarget.Band -> tr("Full dark") }, MaterialTheme.typography.labelLarge.copy(color = androidx.compose.material3.LocalContentColor.current))
                    }
                }
            }
        }
    }
}

/** The radiant: a bright point with short rays. */
private fun DrawScope.radiant(p: Offset, rad: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.5f), Color.Transparent), p, rad), rad, p)
    for (k in 0 until 12) {
        val a = Math.toRadians(k * 30.0 + 15)
        val d = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(color.copy(alpha = 0.8f), p + d * (rad * 0.35f), p + d * (rad * (if (k % 2 == 0) 0.95f else 0.7f)), 2.dp.toPx(), cap = StrokeCap.Round)
    }
    drawCircle(Color.White, rad * 0.16f, p)
}

/** A few example meteor trails flying out from the radiant at [p] (focal length [f] in pixels). */
private fun DrawScope.meteorTrails(p: Offset, f: Float) {
    val trails = listOf(Triple(20.0, 0.16f, 0.13f), Triple(75.0, 0.30f, 0.10f), Triple(140.0, 0.20f, 0.14f), Triple(200.0, 0.38f, 0.09f),
        Triple(255.0, 0.24f, 0.12f), Triple(310.0, 0.34f, 0.10f), Triple(345.0, 0.46f, 0.08f))
    for ((deg, dist, len) in trails) {
        val a = Math.toRadians(deg)
        val d = Offset(cos(a).toFloat(), sin(a).toFloat())
        val start = p + d * (f * dist); val end = p + d * (f * (dist + len))
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color(0x664FD1C5), Color(0xFFFFFFFF)), start, end), start, end, 2.5.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0x554FD1C5), Color.Transparent), end, 7.dp.toPx()), 7.dp.toPx(), end)
    }
}

/** "Turn right 42° · Tilt up 12°" */
private fun guidance(turn: Double, tilt: Double): String {
    val parts = mutableListOf<String>()
    if (abs(turn) >= 4) parts += if (turn > 0) tr("Turn right {0}°", abs(turn).roundToInt()) else tr("Turn left {0}°", abs(turn).roundToInt())
    if (abs(tilt) >= 4) parts += if (tilt > 0) tr("Tilt up {0}°", abs(tilt).roundToInt()) else tr("Tilt down {0}°", abs(tilt).roundToInt())
    return parts.joinToString(" · ").ifEmpty { tr("Almost there") }
}

/** A solid arrow at [at] pointing at [deg] (screen angle: 0 = right, 90 = down). */
private fun DrawScope.arrow(at: Offset, deg: Float, color: Color) {
    val s = 20.dp.toPx()
    drawCircle(Color(0x99000000), s * 1.4f, at)
    drawCircle(color.copy(alpha = 0.7f), s * 1.4f, at, style = Stroke(2.dp.toPx()))
    rotate(deg, at) {
        val path = Path().apply {
            moveTo(at.x + s, at.y)
            lineTo(at.x - s * 0.65f, at.y - s * 0.75f)
            lineTo(at.x - s * 0.3f, at.y)
            lineTo(at.x - s * 0.65f, at.y + s * 0.75f)
            close()
        }
        drawPath(path, color)
    }
}

private fun DrawScope.label(text: String, at: Offset, color: Color, sp: Float, bold: Boolean = false) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb(); textSize = sp * density * fontScale; textAlign = android.graphics.Paint.Align.CENTER
        isFakeBoldText = bold
        setShadowLayer(6f, 0f, 0f, android.graphics.Color.BLACK)
    }
    drawContext.canvas.nativeCanvas.drawText(text, at.x, at.y, paint)
}

@Composable
private fun CameraPreview() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { future.get().unbindAll() } }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}
