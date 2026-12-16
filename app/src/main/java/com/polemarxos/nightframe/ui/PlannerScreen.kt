package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Point
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.MoonCalc
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.astro.Sky
import com.polemarxos.nightframe.astro.SunDay
import com.polemarxos.nightframe.astro.Target
import com.polemarxos.nightframe.data.Locator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Overlay
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** A direction line drawn from the pin. */
data class Bearing(val az: Double, val color: Color, val label: String, val detail: String = "", val dashed: Boolean = false)

/** Bearings of the day at [p]: sunrise/sunset, moonrise/moonset, the Milky Way core at its best. */
fun bearingsFor(p: Place, vm: AppViewModel): List<Bearing> {
    val sun = SunDay.of(vm.date, vm.zone, p)
    val moon = MoonCalc.eventsForNight(vm.date, vm.zone, p)
    val core = MilkyWay.night(vm.date, vm.zone, p, stepMin = 10)
    return buildList {
        sun.sunriseAz?.let { add(Bearing(it, Gold, tr("Sunrise"), Fmt.time(sun.sunrise))) }
        sun.sunsetAz?.let { add(Bearing(it, Sunset, tr("Sunset"), Fmt.time(sun.sunset))) }
        moon.forEach { e -> add(Bearing(e.az, if (e.rise) MoonWhite else Color(0xFF9AA3B5), if (e.rise) tr("Moonrise") else tr("Moonset"), Fmt.time(e.ms))) }
        if (core.visible) add(Bearing(core.bestAz, Violet, tr("Core at best"), "${Fmt.time(core.bestMs)}, ${tr("{0} high", Fmt.deg(core.bestAlt))}"))
    }
}

@Composable
fun PlannerScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val home = vm.place ?: return
    val pin = vm.plannerPin ?: home
    val bearings by produceState(emptyList<Bearing>(), pin, vm.date) { value = withContext(Dispatchers.Default) { bearingsFor(pin, vm) } }
    // Time on the slider: minutes after 12:00 of the chosen day (0..1440)
    val noon = remember(vm.date, vm.zone) { vm.date.atTime(12, 0).atZone(vm.zone).toInstant().toEpochMilli() }
    val nowOffset = ((Fmt.now() - noon) / 60_000).toInt()
    var minute by remember(vm.date) { mutableStateOf(if (vm.plannerMinute >= 0) vm.plannerMinute else if (nowOffset in 0..1440) nowOffset else 600) }
    val at = noon + minute * 60_000L
    val live = remember(pin, at) {
        listOf(Target.Sun, Target.Moon, Target.Core).map { it to Sky.altAz(it, at, pin) }
    }
    val liveBearings = live.filter { it.second.alt > -1 }.map { (t, h) ->
        Bearing(h.az, when (t) { Target.Sun -> Gold; Target.Moon -> MoonWhite; else -> Violet }, t.label, dashed = true)
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (vm.previewOnly) Surface(Modifier.fillMaxSize(), color = Color(0xFF1A2338)) {}
            else OsmMap(ctx, pin, bearings + liveBearings) { vm.plannerPin = it }
            Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(onClick = { vm.openFinder(FindTarget.Moon) }, label = { Text(tr("Sky finder")) }, leadingIcon = { Icon(Icons.Filled.CameraAlt, null, Modifier.size(18.dp)) })
                if (vm.plannerPin != null) AssistChip(onClick = { vm.plannerPin = null }, label = { Text(tr("Back to my spot")) },
                    leadingIcon = { Icon(Icons.Filled.MyLocation, null, Modifier.size(18.dp)) })
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.dayTime(at), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(Locator.coords(pin), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(minute.toFloat(), { minute = it.toInt(); vm.plannerMinute = minute }, valueRange = 0f..1440f)
                live.forEach { (t, h) ->
                    LabelRow(t.label, if (h.alt > -1) "${tr("{0} high", Fmt.deg(h.alt))} · ${Fmt.dir(h.az)}" else tr("below the horizon"),
                        dot = when (t) { Target.Sun -> Gold; Target.Moon -> MoonWhite; else -> Violet })
                }
                Spacer(Modifier.size(4.dp))
                bearings.forEach { b -> LabelRow(b.label, "${b.detail} · ${Fmt.dir(b.az)}", dot = b.color) }
                Hint(tr("Solid lines: rise, set and the core at its best. Dashed: positions at the slider time. Tap the map to move the pin."))
                if (vm.plannerPin != null) Button(onClick = {
                    val p = vm.plannerPin!!
                    vm.setPlace(p.copy(name = ""), auto = false)
                }) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Use this spot everywhere")) }
            }
        }
    }
}

@Composable
private fun OsmMap(ctx: Context, pin: Place, bearings: List<Bearing>, zoom: Double = 13.0, onTap: (Place) -> Unit) {
    val map = remember {
        Configuration.getInstance().apply {
            userAgentValue = ctx.packageName
            osmdroidBasePath = File(ctx.cacheDir, "osm")
            osmdroidTileCache = File(ctx.cacheDir, "osm/tiles")
        }
        MapView(ctx).apply {
            setTileSourceFactory()
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(zoom)
            controller.setCenter(GeoPoint(pin.lat, pin.lon))
        }
    }
    val overlay = remember { BearingOverlay() }
    val tap = remember { mutableStateOf(onTap) }
    tap.value = onTap
    LaunchedEffect(Unit) {
        map.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean { tap.value(Place(p.latitude, p.longitude)); return true }
            override fun longPressHelper(p: GeoPoint) = false
        }))
        map.overlays.add(overlay)
    }
    LaunchedEffect(pin.lat, pin.lon) { map.controller.animateTo(GeoPoint(pin.lat, pin.lon)) }
    overlay.pin = GeoPoint(pin.lat, pin.lon)
    overlay.bearings = bearings
    map.invalidate()
    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    AndroidView({ map }, Modifier.fillMaxSize())
}

private fun MapView.setTileSourceFactory() = setTileSource(TileSourceFactory.MAPNIK)

/** Draws direction lines from the pin, in screen space so they keep their length at any zoom. */
private class BearingOverlay : Overlay() {
    var pin: GeoPoint? = null
    var bearings: List<Bearing> = emptyList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pt = Point()

    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val p = pin ?: return
        map.projection.toPixels(p, pt)
        val d = map.resources.displayMetrics.density
        val len = minOf(map.width, map.height) * 0.45f
        for (b in bearings) {
            val a = Math.toRadians(b.az - map.mapOrientation)
            paint.color = b.color.toArgb()
            paint.strokeWidth = (if (b.dashed) 2.5f else 4f) * d
            paint.pathEffect = if (b.dashed) DashPathEffect(floatArrayOf(10 * d, 7 * d), 0f) else null
            c.drawLine(pt.x.toFloat(), pt.y.toFloat(), (pt.x + sin(a) * len).toFloat(), (pt.y - cos(a) * len).toFloat(), paint)
        }
        fill.color = android.graphics.Color.WHITE
        c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 8 * d, fill)
        fill.color = Violet.toArgb()
        c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 5 * d, fill)
    }
}

/** Full-screen map to choose the location by tapping. */
@Composable
fun PickOnMap(vm: AppViewModel, onClose: () -> Unit) = PickPlace(vm.place, { vm.setPlace(it, auto = false) }, onClose)

/** Full-screen map to choose a place by tapping; [onPick] gets it with its name. */
@Composable
fun PickPlace(current: Place?, onPick: (Place) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val start = current ?: Place(45.0, 15.0)
    var chosen by remember { mutableStateOf<Place?>(current) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            OsmMap(ctx, chosen ?: start, emptyList(), zoom = if (current == null) 4.0 else 12.0) { chosen = it }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(chosen?.let { tr("Chosen: {0}", Locator.coords(it)) } ?: tr("Tap the map where you will shoot from"),
                    style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = onClose) { Text(tr("Cancel")) }
                    Button(onClick = {
                        val p = chosen ?: return@Button
                        scope.launch {
                            val name = Locator.name(ctx, p.lat, p.lon)
                            onPick(p.copy(name = name))
                            onClose()
                        }
                    }, enabled = chosen != null) { Text(tr("Use this spot")) }
                }
            }
        }
    }
}
