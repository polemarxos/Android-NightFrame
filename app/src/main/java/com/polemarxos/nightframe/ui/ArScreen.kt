package com.polemarxos.nightframe.ui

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
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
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
import kotlin.math.tan

/** Which object the finder looks for. */
enum class FindTarget { Moon, MilkyWay }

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

private fun goal(target: FindTarget, later: Boolean, place: Place, now: Long): Goal = when (target) {
    FindTarget.Moon -> {
        val nextRise = Sky.riseSet(Target.Moon, place, true, now, 1.2)
        val t = if (later) nextRise ?: now else now
        val m = MoonCalc.now(t, place)
        val pos = Sky.altAz(Target.Moon, t, place)
        val note = when {
            later && nextRise == null -> "No moonrise in the next day."
            !later && pos.alt < 0 -> "Below the horizon now." + (nextRise?.let { " It rises at ${Fmt.time(it)}: tap Moonrise." } ?: "")
            else -> null
        }
        Goal(t, pos, "Moon · ${m.phaseName} · ${m.percent}% lit", "${Fmt.deg(pos.alt)} high · ${Fmt.dir(pos.az)}", note)
    }
    FindTarget.MilkyWay -> {
        // After midnight it is still last evening's night
        val today = Sky.localDate(now, Fmt.zone)
        val nightOf = if (Sky.localDate(now - 12 * 3_600_000L, Fmt.zone) != today) today.minusDays(1) else today
        val night = MilkyWay.night(nightOf, Fmt.zone, place, stepMin = 10)
        val t = if (later) night.bestMs ?: now else now
        val pos = Sky.altAz(Target.Core, t, place)
        val note = when {
            later && !night.visible -> "The core is not up in a dark sky tonight. Shown: where it is now."
            !later && pos.alt < 0 -> "Below the horizon now." + if (night.visible) " Tap Best time for tonight." else ""
            !later && Sky.altAz(Target.Sun, now, place).alt > -12 -> "The sky is still too bright to see it." + if (night.visible) " Best at ${Fmt.time(night.bestMs)}." else ""
            else -> null
        }
        Goal(t, pos, "Milky Way core (in Sagittarius)", "${Fmt.deg(pos.alt)} high · ${Fmt.dir(pos.az)}", note)
    }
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
    // "Now" moves on every 30 s
    var now by remember { mutableLongStateOf(Fmt.now()) }
    LaunchedEffect(Unit) { if (!vm.previewOnly) while (true) { delay(30_000); now = Fmt.now() } }
    var later by remember { mutableStateOf(false) }
    val target = vm.arTarget
    val g = remember(target, later, place, now) { goal(target, later, place, now) }
    val declination = remember(place) { GeomagneticField(place.lat.toFloat(), place.lon.toFloat(), place.elevation.toFloat(), now).declination }
    val phase = remember(g.ms) { Sky.moonPhaseAngle(g.ms) }
    val band = remember(place, g.ms, target) { if (target == FindTarget.MilkyWay) Sky.galacticPlane(g.ms, place, 4) else emptyList() }
    val color = if (target == FindTarget.Moon) MoonWhite else Violet

    // Where the camera points (true north), for the turn / tilt text
    @Suppress("UNUSED_EXPRESSION") orient.tick
    val r = orient.r
    val heading = (Math.toDegrees(atan2(-r[2].toDouble(), -r[5].toDouble())) + declination + 360) % 360
    val pitch = Math.toDegrees(asin((-r[8]).toDouble().coerceIn(-1.0, 1.0)))
    val turn = ((g.pos.az - heading + 540) % 360) - 180
    val tilt = g.pos.alt - pitch
    val centered = abs(turn) < 4 && abs(tilt) < 4

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted && !vm.previewOnly) CameraPreview()
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") orient.tick // redraw on every sensor update
            val viewImgH = if (size.height / size.width > 4f / 3f) size.height else size.width * 4f / 3f
            val f = (viewImgH / 2f) / tan(Math.toRadians(fov / 2.0)).toFloat()
            /** Camera-space direction (x right, y up, z forward). */
            fun cam(h: AltAz): Triple<Float, Float, Float> {
                val az = Math.toRadians(h.az - declination); val alt = Math.toRadians(h.alt)
                val w0 = (sin(az) * cos(alt)).toFloat(); val w1 = (cos(az) * cos(alt)).toFloat(); val w2 = sin(alt).toFloat()
                return Triple(r[0] * w0 + r[3] * w1 + r[6] * w2, r[1] * w0 + r[4] * w1 + r[7] * w2, -(r[2] * w0 + r[5] * w1 + r[8] * w2))
            }
            fun project(h: AltAz): Offset? {
                val (x, y, z) = cam(h)
                if (z < 0.1f) return null
                return Offset(size.width / 2 + f * x / z, size.height / 2 - f * y / z)
            }
            // Horizon and compass points, kept faint
            var last: Offset? = null
            for (a in 0..360 step 3) {
                val p = project(AltAz(0.0, a.toDouble()))
                if (p != null && last != null) drawLine(Color(0x66FFFFFF), last, p, 1.dp.toPx())
                last = p
            }
            listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W").forEach { (a, n) ->
                project(AltAz(0.0, a.toDouble()))?.let { label(n, it + Offset(0f, 22.dp.toPx()), Color(0xCCFFFFFF), 15f, bold = true) }
            }
            // The Milky Way band, faint, to help with framing
            var prev: Offset? = null
            band.forEach { (_, h) ->
                val p = if (h.alt > -2) project(h) else null
                if (p != null && prev != null && (p - prev!!).getDistance() < size.maxDimension / 3) drawLine(Violet.copy(alpha = 0.16f), prev!!, p, 28.dp.toPx())
                prev = p
            }
            // The target: a marker when on screen, else an arrow at the edge pointing to it
            val p = project(g.pos)
            val m = 34.dp.toPx()
            val top = 140.dp.toPx(); val bottom = 290.dp.toPx()
            val inside = p != null && p.x in m..(size.width - m) && p.y in top..(size.height - bottom)
            if (p != null && inside) {
                val rad = 24.dp.toPx()
                drawCircle(color.copy(alpha = 0.15f), rad * 2f, p)
                drawCircle(if (centered) Good else color, rad * 1.5f, p, style = Stroke((if (centered) 4f else 2.5f).dp.toPx()))
                if (target == FindTarget.Moon) moon(p, rad, phase, place.lat < 0)
                else { drawCircle(Violet.copy(alpha = 0.55f), rad * 0.9f, p); drawCircle(Color.White, rad * 0.25f, p) }
                label(if (target == FindTarget.Moon) "Moon" else "Milky Way core", p + Offset(0f, rad * 1.5f + 22.dp.toPx()), color, 15f, bold = true)
            } else {
                val (x, y, z) = cam(g.pos)
                // Screen direction towards the target; when it is right behind, the shorter turn
                var dx = x; var dy = -y
                if (z < 0.1f && hypot(dx, dy) < 0.15f) { dx = if (turn >= 0) 1f else -1f; dy = 0f }
                val len = hypot(dx, dy).coerceAtLeast(1e-4f)
                dx /= len; dy /= len
                val cx = size.width / 2; val cy = (top + size.height - bottom) / 2
                val hw = size.width / 2 - m; val hh = (size.height - bottom - top) / 2
                val t = minOf(if (abs(dx) > 1e-4f) hw / abs(dx) else Float.MAX_VALUE, if (abs(dy) > 1e-4f) hh / abs(dy) else Float.MAX_VALUE)
                val at = Offset(cx + dx * t, cy + dy * t)
                arrow(at, Math.toDegrees(atan2(dy, dx).toDouble()).toFloat(), color)
                // Label under the arrow, kept on screen
                val lx = at.x.coerceIn(56.dp.toPx(), size.width - 56.dp.toPx())
                label(if (target == FindTarget.Moon) "Moon" else "Milky Way", Offset(lx, at.y + 50.dp.toPx()), color, 14f, bold = true)
            }
            // Aim point in the middle
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(Color(0x99FFFFFF), 14.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
            drawCircle(Color(0x99FFFFFF), 2.dp.toPx(), c)
        }

        // Top: back and what to find
        Column(Modifier.statusBarsPadding().fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.showAr = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Text("Sky finder", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                FindTarget.entries.forEachIndexed { i, t ->
                    SegmentedButton(target == t, { vm.arTarget = t; later = false }, SegmentedButtonDefaults.itemShape(i, 2)) {
                        Text(if (t == FindTarget.Moon) "Moon" else "Milky Way")
                    }
                }
            }
        }

        // Bottom: the guidance card
        Surface(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp), color = Color(0xE6101628),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!granted && !vm.previewOnly) {
                    Text("Allow the camera to see the sky behind the guide.", color = Color.White,
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    Button(onClick = { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth()) { Text("Allow camera") }
                }
                Text(
                    when {
                        !orient.available -> "This phone has no compass sensor"
                        centered -> "Right in front of you"
                        else -> guidance(turn, tilt)
                    },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                    color = if (centered) Good else Color.White, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
                Text(g.title, color = color, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Text("${if (later) Fmt.dayTime(g.ms) else "Now"} · ${g.detail}", color = Color(0xCCFFFFFF),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                g.note?.let { Text(it, color = Fair, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                Spacer(Modifier.height(2.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!later, { later = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Now") }
                    SegmentedButton(later, { later = true }, SegmentedButtonDefaults.itemShape(1, 2)) {
                        Text(if (target == FindTarget.Moon) "Moonrise" else "Best time")
                    }
                }
                Text("If the arrows look wrong, move the phone in a figure 8 to calibrate the compass.",
                    color = Color(0x99FFFFFF), style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        }
    }
}

/** "Turn right 42° · Tilt up 12°" */
private fun guidance(turn: Double, tilt: Double): String {
    val parts = mutableListOf<String>()
    if (abs(turn) >= 4) parts += "Turn ${if (turn > 0) "right" else "left"} ${abs(turn).roundToInt()}°"
    if (abs(tilt) >= 4) parts += "Tilt ${if (tilt > 0) "up" else "down"} ${abs(tilt).roundToInt()}°"
    return parts.joinToString(" · ").ifEmpty { "Almost there" }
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
