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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.polemarxos.nightframe.astro.AltAz
import com.polemarxos.nightframe.astro.Sky
import com.polemarxos.nightframe.astro.Target
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Phone orientation from the rotation-vector sensor, smoothed. Holds the device→world matrix (world: x east, y magnetic north, z up). */
private class Orientation(ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(SensorManager::class.java)
    private val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    val available get() = sensor != null
    val r = FloatArray(9).also { it[0] = 1f; it[4] = 1f; it[8] = 1f }
    private val raw = FloatArray(9)
    private var first = true
    var tick by mutableFloatStateOf(0f)

    fun start() { sensor?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    fun stop() { sm?.unregisterListener(this) }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(raw, e.values)
        val k = if (first) 1f else 0.18f
        first = false
        for (i in 0 until 9) r[i] += (raw[i] - r[i]) * k
        tick += 1f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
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

@Composable
fun ArScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val place = vm.plannerPin ?: vm.place ?: return
    // Portrait only while the AR view is open
    DisposableEffect(Unit) {
        val a = ctx as? Activity
        val old = a?.requestedOrientation
        a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { if (old != null) a.requestedOrientation = old }
    }
    val orient = remember { Orientation(ctx) }
    DisposableEffect(Unit) { orient.start(); onDispose { orient.stop() } }
    val fov = remember { cameraFov(ctx) }

    val noon = remember(vm.date) { vm.date.atTime(12, 0).atZone(vm.zone).toInstant().toEpochMilli() }
    val nowOffset = ((Fmt.now() - noon) / 60_000).toInt()
    var minute by remember { mutableStateOf(if (vm.plannerMinute >= 0) vm.plannerMinute else if (nowOffset in 0..1440) nowOffset else 600) }
    val at = noon + minute * 60_000L
    var showSun by remember { mutableStateOf(true) }
    var showMoon by remember { mutableStateOf(true) }
    var showCore by remember { mutableStateOf(true) }
    var showBand by remember { mutableStateOf(true) }

    val declination = remember(place) { GeomagneticField(place.lat.toFloat(), place.lon.toFloat(), place.elevation.toFloat(), Fmt.now()).declination }
    // Paths every 15 minutes through the 24 hours from noon
    val paths = remember(place, noon) {
        listOf(Target.Sun, Target.Moon, Target.Core).associateWith { t -> (0..96).map { i -> val ms = noon + i * 15 * 60_000L; ms to Sky.altAz(t, ms, place) } }
    }
    val now = remember(place, at) { listOf(Target.Sun, Target.Moon, Target.Core).associateWith { Sky.altAz(it, at, place) } }
    val band = remember(place, at) { Sky.galacticPlane(at, place, 4) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) CameraPreview()
        else Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("The AR view shows where the Sun, the Moon and the Milky Way will be, on top of the camera picture.",
                color = Color.White, textAlign = TextAlign.Center)
            Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
        }
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") orient.tick // redraw on every sensor update
            val r = orient.r
            val viewImgH = if (size.height / size.width > 4f / 3f) size.height else size.width * 4f / 3f
            val f = (viewImgH / 2f) / tan(Math.toRadians(fov / 2.0)).toFloat()
            fun project(h: AltAz): Offset? {
                val az = Math.toRadians(h.az - declination)
                val alt = Math.toRadians(h.alt)
                val w0 = (sin(az) * cos(alt)).toFloat(); val w1 = (cos(az) * cos(alt)).toFloat(); val w2 = sin(alt).toFloat()
                val dx = r[0] * w0 + r[3] * w1 + r[6] * w2
                val dy = r[1] * w0 + r[4] * w1 + r[7] * w2
                val dz = r[2] * w0 + r[5] * w1 + r[8] * w2
                if (-dz < 0.08f) return null
                return Offset(size.width / 2 + f * dx / -dz, size.height / 2 - f * dy / -dz)
            }
            // Horizon with compass points
            var last: Offset? = null
            for (a in 0..360 step 3) {
                val p = project(AltAz(0.0, a.toDouble()))
                if (p != null && last != null) drawLine(Color(0xAAFFFFFF), last, p, 1.5.dp.toPx())
                last = p
            }
            listOf(0 to "N", 45 to "NE", 90 to "E", 135 to "SE", 180 to "S", 225 to "SW", 270 to "W", 315 to "NW").forEach { (a, n) ->
                project(AltAz(0.0, a.toDouble()))?.let { label(n, it + Offset(0f, 18.dp.toPx()), Color.White, 15f) }
            }
            if (showBand) {
                var prev: Offset? = null
                band.forEach { (_, h) ->
                    val p = if (h.alt > -5) project(h) else null
                    if (p != null && prev != null && (p - prev!!).getDistance() < size.maxDimension / 2) drawLine(Violet.copy(alpha = 0.35f), prev!!, p, 22.dp.toPx())
                    prev = p
                }
            }
            fun path(t: Target, c: Color, show: Boolean) {
                if (!show) return
                var prev: Offset? = null
                paths.getValue(t).forEachIndexed { i, (ms, h) ->
                    val p = if (h.alt > -3) project(h) else null
                    if (p != null && prev != null && (p - prev!!).getDistance() < size.maxDimension / 2) drawLine(c.copy(alpha = 0.7f), prev!!, p, 2.dp.toPx())
                    if (p != null && i % 4 == 0 && h.alt > 0) {
                        drawCircle(c, 3.dp.toPx(), p)
                        label(Fmt.time(ms), p + Offset(0f, -8.dp.toPx()), c, 11f)
                    }
                    prev = p
                }
                val h = now.getValue(t)
                if (h.alt > -2) project(h)?.let {
                    drawCircle(c, 11.dp.toPx(), it, style = Stroke(3.dp.toPx()))
                    label(t.label, it + Offset(0f, 26.dp.toPx()), c, 13f)
                }
            }
            path(Target.Sun, Gold, showSun)
            path(Target.Moon, MoonWhite, showMoon)
            path(Target.Core, Violet, showCore)
            // Centre cross
            drawLine(Color(0x88FFFFFF), center + Offset(-10.dp.toPx(), 0f), center + Offset(10.dp.toPx(), 0f), 1.dp.toPx())
            drawLine(Color(0x88FFFFFF), center + Offset(0f, -10.dp.toPx()), center + Offset(0f, 10.dp.toPx()), 1.dp.toPx())
        }
        Row(Modifier.statusBarsPadding().fillMaxWidth().background(Color(0x99000000)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.showAr = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(Fmt.dayTime(at), color = Color.White, style = MaterialTheme.typography.titleSmall)
                Text(if (orient.available) "Hold the phone up and look around" else "This phone has no orientation sensor",
                    color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val chip = FilterChipDefaults.filterChipColors(labelColor = Color.White)
                FilterChip(showSun, { showSun = !showSun }, label = { Text("Sun") }, colors = chip)
                FilterChip(showMoon, { showMoon = !showMoon }, label = { Text("Moon") }, colors = chip)
                FilterChip(showCore, { showCore = !showCore }, label = { Text("Core") }, colors = chip)
                FilterChip(showBand, { showBand = !showBand }, label = { Text("Band") }, colors = chip)
            }
            Slider(minute.toFloat(), { minute = it.toInt(); vm.plannerMinute = minute }, valueRange = 0f..1440f)
            Text("If directions look off, move the phone in a figure 8 to calibrate the compass. Keep away from metal and magnets.",
                color = Color(0xBBFFFFFF), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun DrawScope.label(text: String, at: Offset, color: Color, sp: Float) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb(); textSize = sp * density * fontScale; textAlign = android.graphics.Paint.Align.CENTER
        setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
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
