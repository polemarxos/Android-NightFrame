package com.polemarxos.nightframe.ui

import com.polemarxos.nightframe.i18n.tr
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.polemarxos.nightframe.astro.CloudHour
import com.polemarxos.nightframe.astro.CoreNight
import com.polemarxos.nightframe.astro.Eclipse
import com.polemarxos.nightframe.astro.Eclipses
import com.polemarxos.nightframe.astro.MilkyWay
import com.polemarxos.nightframe.astro.MoonCalc
import com.polemarxos.nightframe.astro.MoonEvent
import com.polemarxos.nightframe.astro.MoonNow
import com.polemarxos.nightframe.astro.NightScore
import com.polemarxos.nightframe.astro.PhaseEvent
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.astro.PlanetNight
import com.polemarxos.nightframe.astro.Conjunction
import com.polemarxos.nightframe.astro.Scoring
import com.polemarxos.nightframe.astro.ShowerPeak
import com.polemarxos.nightframe.astro.SkyEvents
import com.polemarxos.nightframe.astro.SunDay
import com.polemarxos.nightframe.data.Forecast
import com.polemarxos.nightframe.data.Locator
import com.polemarxos.nightframe.data.Prefs
import com.polemarxos.nightframe.notify.Alerts
import com.polemarxos.nightframe.update.Updater
import com.polemarxos.nightframe.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

enum class Tab { Tonight, Moon, MilkyWay, Events, Planner }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    val prefs = Prefs(ctx)
    val zone: ZoneId get() = ZoneId.systemDefault()

    /** For screenshots and tests: no network, no location, no updates. */
    var previewOnly = false

    var tab by mutableStateOf(Tab.Tonight)
    var showSettings by mutableStateOf(false)
    var showAr by mutableStateOf(false)
    /** What the sky finder looks for. */
    var arTarget by mutableStateOf(FindTarget.Moon)
    /** Sky finder background: drawn night sky instead of the camera. */
    var arDrawnSky by mutableStateOf(false)
    /** Screenshots: where the phone points in the finder (azimuth, pitch). */
    var previewPose = 0.0 to 0.0

    /** The shower whose radiant the finder shows (null: the next one). */
    var arShower by mutableStateOf<com.polemarxos.nightframe.astro.ShowerPeak?>(null)

    fun openFinder(t: FindTarget, shower: com.polemarxos.nightframe.astro.ShowerPeak? = null) { arTarget = t; arShower = shower; showAr = true }

    var place by mutableStateOf(prefs.place); private set
    var locating by mutableStateOf(false); private set
    var date by mutableStateOf(LocalDate.now()); private set

    // Results for [date] at [place]
    var sun by mutableStateOf<SunDay?>(null); private set
    var moon by mutableStateOf<MoonNow?>(null); private set
    var moonEvents by mutableStateOf<List<MoonEvent>>(emptyList()); private set
    var core by mutableStateOf<CoreNight?>(null); private set
    var score by mutableStateOf<NightScore?>(null); private set
    var planets by mutableStateOf<List<PlanetNight>>(emptyList()); private set
    var clouds by mutableStateOf<List<CloudHour>?>(null); private set
    var forecastFailed by mutableStateOf(false); private set
    /** Scores of the next 7 nights (needs the forecast). */
    var week by mutableStateOf<List<NightScore>>(emptyList()); private set

    // Results from today on
    var phases by mutableStateOf<List<PhaseEvent>>(emptyList()); private set
    var eclipses by mutableStateOf<List<Eclipse>>(emptyList()); private set
    var showers by mutableStateOf<List<ShowerPeak>>(emptyList()); private set
    var conjunctions by mutableStateOf<List<Conjunction>>(emptyList()); private set
    var season by mutableStateOf<List<CoreNight>>(emptyList()); private set
    var seasonLoading by mutableStateOf(false); private set
    var eventsLoading by mutableStateOf(false); private set

    // Planner (map + AR)
    var plannerPin by mutableStateOf<Place?>(null)
    var plannerMinute by mutableStateOf(-1) // minutes after local midnight of [date]; -1 = now

    val messages = Channel<String>(Channel.UNLIMITED)
    fun say(m: String) { messages.trySend(m) }

    private var dayJob: Job? = null
    private var longJob: Job? = null
    private var seasonJob: Job? = null
    private var seasonKey: String? = null

    fun start() {
        place?.let { recompute(); loadLong() }
        if (!previewOnly && prefs.autoLocation && Locator.hasPermission(ctx)) refreshLocation(silent = true)
        if (!previewOnly) Alerts.schedule(ctx)
    }

    fun pickDate(d: LocalDate) { date = d; recompute() }

    /** Switches English / Greek: everything is worked out again in the new language. */
    fun changeLanguage(code: String) {
        com.polemarxos.nightframe.i18n.Lang.apply(code)
        languageVersion++
        recompute(); loadLong(); seasonKey = null; loadSeason()
        if (!previewOnly) { viewModelScope.launch(Dispatchers.Default) { runCatching { Widgets.updateAll(ctx) } }; Alerts.schedule(ctx) }
    }

    /** Bumped on a language change so every screen redraws. */
    var languageVersion by mutableStateOf(0)

    fun setPlace(p: Place, auto: Boolean) {
        place = p; prefs.place = p; prefs.autoLocation = auto
        plannerPin = null
        recompute(); loadLong(); seasonKey = null; season = emptyList()
        if (tab == Tab.MilkyWay) loadSeason()
        if (!previewOnly) { viewModelScope.launch(Dispatchers.Default) { runCatching { Widgets.updateAll(ctx) } }; Alerts.schedule(ctx) }
    }

    fun refreshLocation(silent: Boolean = false) {
        if (locating) return
        viewModelScope.launch {
            locating = true
            try {
                val l = Locator.locate(ctx)
                if (l == null) { if (!silent) say(tr("Could not get your location. Turn on location or pick a spot on the map.")); return@launch }
                val old = place
                // Small moves (under ~1 km) don't change anything visible: keep the results
                if (silent && old != null && kotlin.math.abs(old.lat - l.latitude) < 0.01 && kotlin.math.abs(old.lon - l.longitude) < 0.01) return@launch
                val name = Locator.name(ctx, l.latitude, l.longitude)
                setPlace(Locator.toPlace(l, name), auto = true)
                if (!silent) say(tr("Location: {0}", name.ifEmpty { Locator.coords(Locator.toPlace(l)) }))
            } finally { locating = false }
        }
    }

    fun recompute() {
        val p = place ?: return
        val d = date
        dayJob?.cancel()
        dayJob = viewModelScope.launch {
            val z = zone
            val now = System.currentTimeMillis()
            val today = d == LocalDate.now(z)
            // A moment that represents the chosen night: now for today, else 22:00
            val at = if (today) now else d.atTime(22, 0).atZone(z).toInstant().toEpochMilli()
            withContext(Dispatchers.Default) {
                val s = SunDay.of(d, z, p)
                val m = MoonCalc.now(at, p)
                val me = MoonCalc.eventsForNight(d, z, p)
                withContext(Dispatchers.Main) { sun = s; moon = m; moonEvents = me }
                val c = MilkyWay.night(d, z, p)
                withContext(Dispatchers.Main) { core = c }
                val cached = if (previewOnly) clouds else Forecast.cached(ctx, p)
                val sc = Scoring.night(d, z, p, cached)
                withContext(Dispatchers.Main) { score = sc; if (!previewOnly) clouds = cached }
                val pl = SkyEvents.planets(d, z, p)
                withContext(Dispatchers.Main) { planets = pl }
            }
            if (!previewOnly) loadForecast(p, d)
        }
    }

    private suspend fun loadForecast(p: Place, d: LocalDate) {
        val hours = Forecast.get(ctx, p)
        forecastFailed = hours == null
        clouds = hours
        if (hours != null) {
            val z = zone
            val (sc, wk) = withContext(Dispatchers.Default) {
                Scoring.night(d, z, p, hours) to (0 until 7).map { Scoring.night(LocalDate.now(z).plusDays(it.toLong()), z, p, hours) }
            }
            if (place == p && date == d) score = sc
            week = wk
        }
    }

    fun refreshForecast() {
        val p = place ?: return
        viewModelScope.launch { Forecast.get(ctx, p, force = true); loadForecast(p, date) }
    }

    /** Moon calendar, eclipses, meteor showers and conjunctions from today. */
    fun loadLong() {
        val p = place ?: return
        longJob?.cancel()
        longJob = viewModelScope.launch {
            eventsLoading = true
            val z = zone
            val now = System.currentTimeMillis()
            withContext(Dispatchers.Default) {
                val ph = MoonCalc.phases(now - 86_400_000L, 400, z)
                withContext(Dispatchers.Main) { phases = ph }
                val ec = Eclipses.all(now - 86_400_000L, 10, p)
                withContext(Dispatchers.Main) { eclipses = ec }
                val sh = SkyEvents.showerPeaks(now - 86_400_000L, 365, p)
                withContext(Dispatchers.Main) { showers = sh }
                val cj = SkyEvents.conjunctions(now, 120, p)
                withContext(Dispatchers.Main) { conjunctions = cj }
            }
            eventsLoading = false
        }
    }

    /** The Milky Way season (a year of nights): only when the Milky Way tab is opened. */
    fun loadSeason() {
        val p = place ?: return
        val key = "${p.lat},${p.lon},${LocalDate.now(zone)}"
        if (seasonKey == key && (season.isNotEmpty() || seasonLoading)) return
        seasonKey = key
        seasonJob?.cancel()
        seasonJob = viewModelScope.launch {
            seasonLoading = true
            val z = zone
            val from = LocalDate.now(z)
            // In chunks, so the list fills while it works
            val acc = mutableListOf<CoreNight>()
            for (chunk in 0 until 12) {
                val part = withContext(Dispatchers.Default) { MilkyWay.season(from.plusDays(chunk * 31L), 31, z, p) }
                acc += part
                season = acc.toList()
            }
            seasonLoading = false
        }
    }

    fun openTab(t: Tab) {
        tab = t
        if (t == Tab.MilkyWay) loadSeason()
    }

    /** Opens the planner map at a point (e.g. the centre of an eclipse path). */
    fun showOnMap(lat: Double, lon: Double, label: String) {
        plannerPin = Place(lat, lon, 0.0, label)
        tab = Tab.Planner
    }

    // ---------------- Preview data (screenshots) ----------------
    fun setPreview(p: Place, d: LocalDate, cloudHours: List<CloudHour>?) {
        previewOnly = true
        place = p; date = d; clouds = cloudHours
        Fmt.fixedNow = d.atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
    }

    /** Runs every calculation in the calling thread (screenshots). */
    fun computeNow() {
        val p = place ?: return
        val z = zone; val d = date
        val at = d.atTime(22, 0).atZone(z).toInstant().toEpochMilli()
        sun = SunDay.of(d, z, p); moon = MoonCalc.now(at, p); moonEvents = MoonCalc.eventsForNight(d, z, p)
        core = MilkyWay.night(d, z, p); score = Scoring.night(d, z, p, clouds); planets = SkyEvents.planets(d, z, p)
        week = clouds?.let { h -> (0 until 7).map { Scoring.night(d.plusDays(it.toLong()), z, p, h) } }.orEmpty()
        val from = at - 86_400_000L
        phases = MoonCalc.phases(from, 400, z); eclipses = Eclipses.all(from, 10, p)
        showers = SkyEvents.showerPeaks(from, 365, p); conjunctions = SkyEvents.conjunctions(from, 120, p)
        season = MilkyWay.season(d, 365, z, p)
    }

    // ---------------- Updates ----------------
    var update by mutableStateOf<Updater.Update?>(null)
    var updateProgress by mutableStateOf<Float?>(null); private set
    private var checkedAtStart = false

    fun checkForUpdate(manual: Boolean) {
        if (previewOnly) return
        if (!manual && (checkedAtStart || !prefs.checkUpdates)) return
        checkedAtStart = true
        viewModelScope.launch {
            try {
                val u = Updater.check()
                if (u != null) update = u else if (manual) say(tr("You have the newest version ({0})", Updater.currentVersion))
            } catch (e: Exception) {
                if (manual) say(tr("Could not check for updates: {0}", e.message))
            }
        }
    }

    fun installUpdate() {
        val u = update ?: return
        if (!Updater.canInstall(ctx)) { Updater.openInstallPermission(ctx); return }
        viewModelScope.launch {
            try {
                updateProgress = 0f
                val apk = Updater.download(ctx, u) { updateProgress = it }
                Updater.install(ctx, apk)
                update = null
            } catch (e: Exception) {
                say(tr("Update failed: {0}", e.message))
            } finally {
                updateProgress = null
            }
        }
    }
}
