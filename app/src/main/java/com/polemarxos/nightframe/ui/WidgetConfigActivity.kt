package com.polemarxos.nightframe.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.data.Prefs
import com.polemarxos.nightframe.i18n.tr
import com.polemarxos.nightframe.widget.WStyle
import com.polemarxos.nightframe.widget.WidgetData
import com.polemarxos.nightframe.widget.WidgetStyles
import com.polemarxos.nightframe.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Settings of one home screen widget: opens when the widget is added, on long-press → settings, and from the app's Settings. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val kind = Widgets.kindOf(this, id)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || kind == null) { finish(); return }
        // Going back keeps the widget with its current settings
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val opts = AppWidgetManager.getInstance(this).getAppWidgetOptions(id)
        val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
        val size = if (w > 0 && h > 0) w.toFloat() to h.toFloat() else WidgetPreview.defaultSize(kind)
        val prefs = Prefs(this)
        setContent {
            MaterialTheme(colorScheme = AppColors) {
                WidgetSettings(kind, id, WidgetStyles.get(this, id), prefs.place, size, prefs.widgetRefresh,
                    load = { p -> withContext(Dispatchers.Default) { runCatching { Widgets.data(this@WidgetConfigActivity, p) }.getOrNull() } },
                    onSave = { st, refresh ->
                        WidgetStyles.put(this, id, st)
                        if (refresh != prefs.widgetRefresh) prefs.widgetRefresh = refresh
                        WidgetStyles.scheduleRefresh(this)
                        val app = applicationContext
                        Thread { runCatching { Widgets.updateAll(app) } }.start()
                        finish()
                    },
                    onClose = { finish() })
            }
        }
    }
}

object WidgetPreview {
    fun defaultSize(kind: Widgets.Kind) = when (kind) {
        Widgets.Kind.Moon -> 170f to 170f
        Widgets.Kind.Next -> 330f to 110f
        else -> 330f to 170f
    }

    fun name(kind: Widgets.Kind) = when (kind) {
        Widgets.Kind.Moon -> tr("Moon phase")
        Widgets.Kind.Tonight -> tr("Tonight's sky")
        Widgets.Kind.Events -> tr("Eclipses & events")
        Widgets.Kind.Next -> tr("Full moon & eclipse")
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetSettings(
    kind: Widgets.Kind, wid: Int, initial: WStyle, appPlace: Place?, size: Pair<Float, Float>, initialRefresh: Int,
    load: suspend (Place?) -> WidgetData?, onSave: (WStyle, Int) -> Unit, onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    var st by remember { mutableStateOf(initial) }
    var refresh by remember { mutableIntStateOf(initialRefresh) }
    var map by remember { mutableStateOf(false) }
    val place = st.place ?: appPlace
    val data by produceState<WidgetData?>(null, place) { value = load(place) }
    if (map) { PickPlace(st.place ?: appPlace, { st = st.copy(place = it) }, { map = false }); return }
    val system = Build.VERSION.SDK_INT >= 31

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Text(WidgetPreview.name(kind), Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp), style = MaterialTheme.typography.titleLarge)
            // Live preview over a sample wallpaper, so the transparency shows
            Box(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF2B6F8F), Color(0xFFE08A4A), Color(0xFF6A3E8E))))
                .padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                val (w, h) = size.first.coerceAtMost(340f) to size.second.coerceAtMost(260f)
                AndroidView(factory = { FrameLayout(it) }, modifier = Modifier.size(w.dp, h.dp), update = { fl ->
                    fl.removeAllViews()
                    val rv = Widgets.pick(ctx, kind, data, w, h, st, wid)
                    fl.addView(rv.apply(ctx, fl))
                })
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Section(tr("Background")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        WStyle.BACKGROUNDS.forEachIndexed { i, c ->
                            if (i == WStyle.BG_SYSTEM && !system) return@forEachIndexed
                            val brush = when {
                                i == 0 -> Brush.verticalGradient(listOf(Color(0xFF1C1850), Color(0xFF080B1A)))
                                i == WStyle.BG_SYSTEM -> Brush.sweepGradient(listOf(Color(0xFF6750A4), Color(0xFF7D5260), Color(0xFF625B71), Color(0xFF6750A4)))
                                else -> Brush.linearGradient(listOf(Color(c), Color(c)))
                            }
                            Swatch(st.bg == i, brush) { st = st.copy(bg = i) }
                        }
                    }
                    Hint(tr(WStyle.BG_NAMES[st.bg]))
                    Text(tr("Opacity: {0}%", st.opacity), style = MaterialTheme.typography.bodyMedium)
                    Slider(st.opacity.toFloat(), { st = st.copy(opacity = (it / 5).toInt() * 5) }, valueRange = 0f..100f, steps = 19)
                    Hint(tr("0% shows only the text over your wallpaper."))
                }
                Section(tr("Text colour")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        WStyle.TEXT_NAMES.forEachIndexed { i, _ ->
                            if (i == WStyle.TEXT_SYSTEM && !system) return@forEachIndexed
                            val c = Widgets.textColors(ctx, WStyle(text = i))?.first ?: 0xFFFFFFFF.toInt()
                            val accent = Widgets.textColors(ctx, WStyle(text = i))?.third ?: 0xFFC4A8FF.toInt()
                            // Dark text is meant for the light background: show it on one
                            Box(Modifier.size(48.dp).clip(CircleShape).background(if (i == 4) Color(0xFFF4F1EA) else Color(0xFF1B2036)).border(if (st.text == i) 3.dp else 1.dp,
                                if (st.text == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { st = st.copy(text = i) }, contentAlignment = Alignment.Center) {
                                Row {
                                    Text("A", color = Color(c), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Text("a", color = Color(accent), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                }
                            }
                        }
                    }
                    Hint(tr(WStyle.TEXT_NAMES[st.text]) + if (st.text == 0 && st.bg == 7) " · " + tr("dark text on a light background") else "")
                }
                Section(tr("Shape and text size")) {
                    Text(tr("Corners"), style = MaterialTheme.typography.bodyMedium)
                    Chips(listOf(tr("Round"), tr("Slightly round"), tr("Square")), st.corners) { st = st.copy(corners = it) }
                    Text(tr("Text size"), style = MaterialTheme.typography.bodyMedium)
                    Chips(listOf(tr("Small"), tr("Normal"), tr("Large")), st.size) { st = st.copy(size = it) }
                    Hint(tr("Large text shows fewer lines; text always shrinks to fit rather than being cut."))
                }
                val items = Widgets.items(kind)
                if (items.isNotEmpty()) Section(tr("What it shows")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items.forEach { (key, label) ->
                            FilterChip(st.shows(key), { st = st.copy(hide = if (st.shows(key)) st.hide + key else st.hide - key) }, label = { Text(tr(label)) })
                        }
                    }
                }
                Section(tr("Dates")) {
                    Chips(listOf(tr("Date and countdown"), tr("Date only"), tr("Countdown only")), st.dates) { st = st.copy(dates = it) }
                }
                Section(tr("Location")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(st.place == null, { st = st.copy(place = null) }, label = { Text(tr("Same as the app")) })
                        FilterChip(st.place != null, { map = true }, label = { Text(st.place?.let { it.name.ifEmpty { tr("Chosen spot") } } ?: tr("Choose on the map")) })
                    }
                    Hint((place?.let { it.name.ifEmpty { com.polemarxos.nightframe.data.Locator.coords(it) } } ?: tr("No location yet")) +
                        if (st.place != null) "\n" + tr("The cloud forecast is only fetched for the app's location; here the score uses the Moon and darkness.") else "")
                    if (st.place != null) OutlinedButton(onClick = { map = true }) { Text(tr("Change place")) }
                }
                Section(tr("Tap opens")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WStyle.TAPS.forEach { (tab, label) -> FilterChip(st.tap == tab, { st = st.copy(tap = tab) }, label = { Text(tr(label)) }) }
                    }
                }
                Section(tr("Refresh (all widgets)")) {
                    Chips(WidgetStyles.REFRESH.map { if (it < 60) tr("{0} min", it) else tr("{0} h", it / 60) }, WidgetStyles.REFRESH.indexOf(refresh).coerceAtLeast(0)) {
                        refresh = WidgetStyles.REFRESH[it]
                    }
                    Hint(tr("Less often saves battery. The widgets also refresh when you open the app."))
                    BackgroundRefreshHint()
                }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // One line each, shrinking to fit: words are never split
                val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                OutlinedButton(onClick = { st = WStyle(place = st.place) }, Modifier.weight(1f), contentPadding = pad) { BtnText(tr("Reset")) }
                OutlinedButton(onClick = onClose, Modifier.weight(1f), contentPadding = pad) { BtnText(tr("Cancel")) }
                Button(onClick = { onSave(st, refresh) }, Modifier.weight(1f), contentPadding = pad) { BtnText(tr("Save")) }
            }
        }
    }
}

/** Button label on one line, in the button's colour, shrinking to fit. */
@Composable
private fun BtnText(text: String) = FitText(text, MaterialTheme.typography.labelLarge.copy(color = androidx.compose.material3.LocalContentColor.current))

/** When the phone may hold back background refreshes: what to allow, with buttons to the right settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundRefreshHint() {
    val ctx = LocalContext.current
    // Checked again each time the screen comes back (after the user changed the setting)
    var restricted by remember { mutableStateOf(com.polemarxos.nightframe.widget.WidgetClock.restricted(ctx)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) restricted = com.polemarxos.nightframe.widget.WidgetClock.restricted(ctx)
        }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val xiaomi = com.polemarxos.nightframe.widget.WidgetClock.isXiaomi
    if (!restricted && !xiaomi) return
    Hint(if (xiaomi) tr("So the widgets update on their own, allow NightFrame to run in the background: switch on Autostart and set Battery saver to No restrictions.")
         else tr("So the widgets update on their own, let NightFrame run in the background without battery restrictions."))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (restricted) OutlinedButton(onClick = { com.polemarxos.nightframe.widget.WidgetClock.openBatterySetting(ctx) }) { Text(tr("Battery: no restrictions")) }
        if (xiaomi) OutlinedButton(onClick = { com.polemarxos.nightframe.widget.WidgetClock.openAutostart(ctx) }) { Text(tr("Autostart")) }
    }
}

@Composable
private fun Swatch(selected: Boolean, brush: Brush, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(brush)
        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color(0x55FFFFFF), CircleShape)
        .clickable(onClick = onClick))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l -> FilterChip(selected == i, { onPick(i) }, label = { Text(l) }) }
    }
}
