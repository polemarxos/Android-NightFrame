package com.polemarxos.nightframe

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.polemarxos.nightframe.widget.WStyle
import com.polemarxos.nightframe.astro.CloudHour
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.ui.App
import com.polemarxos.nightframe.ui.AppColors
import com.polemarxos.nightframe.ui.AppViewModel
import com.polemarxos.nightframe.ui.Fmt
import com.polemarxos.nightframe.ui.Tab
import com.polemarxos.nightframe.ui.WidgetPreview
import com.polemarxos.nightframe.ui.WidgetSettings
import com.polemarxos.nightframe.widget.Widgets.Kind as K
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

/**
 * Renders the real screens with a fixed place and date: store screenshots (store/screenshots/1-3.png) and a layout
 * check at 320 dp with big text (build/layout/). `./gradlew testDebugUnitTest -Pscreenshots --tests '*Screens*'`
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-night-xxhdpi")
class Screens {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val storeDir = System.getProperty("screenshots.dir") ?: "build/screenshots"
    private val zone = ZoneId.of("Europe/Athens")
    private val place = Place(37.9838, 23.7275, 70.0, "Athens, GR")
    /** A new-moon summer night: the Milky Way at its best. */
    private val date = LocalDate.of(2026, 6, 14)

    /** Mostly clear night with some high cloud late. */
    private fun clouds(d: LocalDate): List<CloudHour> {
        val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
        return (0 until 24 * 8).map { i ->
            val h = i % 24
            val cloud = when (h) { in 0..4 -> 5; in 5..11 -> 20; in 12..17 -> 35; in 18..21 -> 10; else -> 8 } + (i / 24 % 3) * 9
            CloudHour(start + i * 3_600_000L, cloud, cloud / 4, cloud / 3, cloud, 60, 22.0, 6.0)
        }
    }

    private fun shoot(file: String, fontScale: Float = 1f, setup: (AppViewModel) -> Unit) {
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        Fmt.zone = zone
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        vm.prefs.checkUpdates = false
        vm.setPreview(place, date, clouds(date))
        vm.computeNow()
        setup(vm)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                MaterialTheme(colorScheme = AppColors) { App(vm) }
            }
        }
        repeat(10) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage(file)
    }

    @Test fun a1_tonight() = shoot("$storeDir/1.png") { it.tab = Tab.Tonight }
    @Test fun a2_milkyway() = shoot("$storeDir/2.png") { it.tab = Tab.MilkyWay }
    @Test fun a3_moon() = shoot("$storeDir/3.png") { it.tab = Tab.Moon }

    // Layout check: narrow phone with large text
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun b1_tonight() = shoot("build/layout/tonight.png", 1.3f) { it.tab = Tab.Tonight }
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun b2_moon() = shoot("build/layout/moon.png", 1.3f) { it.tab = Tab.Moon }
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun b3_milkyway() = shoot("build/layout/milkyway.png", 1.3f) { it.tab = Tab.MilkyWay }
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun b4_events() = shoot("build/layout/events.png", 1.3f) { it.tab = Tab.Events }
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun b5_planner() = shoot("build/layout/planner.png", 1.3f) { it.tab = Tab.Planner }
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun b6_settings() = shoot("build/layout/settings.png", 1.3f) { it.showSettings = true }

    // Whole pages in one tall picture (for checking every card)
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun c1_tonight_all() = shoot("build/layout/tonight_all.png") { it.tab = Tab.Tonight }
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun c2_moon_all() = shoot("build/layout/moon_all.png") { it.tab = Tab.Moon }
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun c3_events_all() = shoot("build/layout/events_all.png") { it.tab = Tab.Events }
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun c4_milkyway_all() = shoot("build/layout/milkyway_all.png") { it.tab = Tab.MilkyWay }

    // Sky finder: the Moon off to the left (arrow), and the core in view
    @Test fun c6_finder_arrow() = shoot("build/layout/finder_arrow.png") { it.previewPose = 200.0 to 10.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.MilkyWay; it.showAr = true }
    @Test fun c7_finder_on() = shoot("build/layout/finder_on.png") { it.previewPose = 125.0 to 8.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.MilkyWay; it.showAr = true }
    @Test fun c8_finder_moon() = shoot("build/layout/finder_moon.png") { it.previewPose = 90.0 to 30.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Moon; it.showAr = true }
    @Test fun c9_finder_sky() = shoot("build/layout/finder_sky.png") { it.previewPose = 150.0 to 25.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.arDrawnSky = true; it.showAr = true }
    @Test fun d1_finder_sky_up() = shoot("build/layout/finder_sky_up.png") { it.previewPose = 90.0 to 55.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.arDrawnSky = true; it.showAr = true }
    /** The drawn sky at a set local time. */
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = java.time.ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()
    @Test fun s1_sky_summer_night() = shoot("build/layout/sky_summer_night.png") { Fmt.fixedNow = at(2026, 6, 15, 0, 30); it.previewPose = 165.0 to 28.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.arDrawnSky = true; it.showAr = true }
    @Test fun s2_sky_summer_up() = shoot("build/layout/sky_summer_up.png") { Fmt.fixedNow = at(2026, 6, 15, 1, 30); it.previewPose = 100.0 to 60.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.arDrawnSky = true; it.showAr = true }
    @Test fun s3_sky_moon_el() = shoot("build/layout/sky_moon_el.png") { com.polemarxos.nightframe.i18n.Lang.greek = true; Fmt.fixedNow = at(2026, 12, 19, 18, 30); it.previewPose = 170.0 to 40.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Moon; it.arDrawnSky = true; it.showAr = true }
    @Test fun s8_moon_center_el() = shoot("build/layout/sky_moon_center_el.png") { com.polemarxos.nightframe.i18n.Lang.greek = true; Fmt.fixedNow = at(2026, 12, 19, 18, 30); it.previewPose = 130.0 to 58.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Moon; it.arDrawnSky = true; it.showAr = true }
    @Test fun s4_meteors_el() = shoot("build/layout/sky_meteors_el.png") { com.polemarxos.nightframe.i18n.Lang.greek = true; Fmt.fixedNow = at(2026, 12, 21, 4, 0); it.previewPose = 19.0 to 41.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Meteors; it.arDrawnSky = true; it.showAr = true }
    @Test fun s5_meteors_arrow() = shoot("build/layout/sky_meteors_arrow.png") { Fmt.fixedNow = at(2026, 12, 21, 4, 0); it.previewPose = 200.0 to 30.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Meteors; it.arDrawnSky = true; it.showAr = true }
    @Test fun s6_sky_twilight() = shoot("build/layout/sky_twilight.png") { Fmt.fixedNow = at(2026, 6, 14, 21, 0); it.previewPose = 300.0 to 12.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Moon; it.arDrawnSky = true; it.showAr = true }
    @Test fun s7_camera_mw() = shoot("build/layout/sky_camera_mw.png") { Fmt.fixedNow = at(2026, 6, 15, 0, 30); it.previewPose = 165.0 to 28.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.showAr = true }

    @Test fun d2_finder_high_arrow() = shoot("build/layout/finder_high.png") { it.previewPose = 200.0 to -20.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.showAr = true }

    /** Widgets at every size, plus the previews of the widget picker (English and Greek). */
    @Test fun c5_widgets() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        for (greek in listOf(false, true)) {
            com.polemarxos.nightframe.i18n.Lang.greek = greek
            Fmt.zone = zone
            val prefs = com.polemarxos.nightframe.data.Prefs(ctx)
            prefs.place = place
            // A cached forecast so that the score shows
            val start = LocalDate.of(2026, 12, 20).atStartOfDay(zone).toInstant().toEpochMilli() / 1000
            val n = 24 * 4
            prefs.forecastJson = """{"hourly":{"time":[${(0 until n).joinToString { (start + it * 3600).toString() }}],"cloud_cover":[${(0 until n).joinToString { "10" }}],"cloud_cover_low":[${(0 until n).joinToString { "0" }}],"cloud_cover_mid":[${(0 until n).joinToString { "5" }}],"cloud_cover_high":[${(0 until n).joinToString { "10" }}]}}"""
            prefs.forecastKey = String.format(java.util.Locale.US, "%.2f,%.2f", place.lat, place.lon)
            val now = java.time.ZonedDateTime.of(2026, 12, 20, 19, 30, 0, 0, zone).toInstant().toEpochMilli()
            val d = com.polemarxos.nightframe.widget.Widgets.data(ctx, place, now)
            val W = com.polemarxos.nightframe.widget.Widgets
            val tag = if (greek) "el" else "en"
            for ((k, w, h) in listOf(Triple(K.Moon, 60, 60), Triple(K.Moon, 150, 150), Triple(K.Moon, 300, 120), Triple(K.Tonight, 150, 150),
                    Triple(K.Tonight, 330, 160), Triple(K.Tonight, 330, 250), Triple(K.Events, 150, 150), Triple(K.Events, 330, 90), Triple(K.Events, 330, 160), Triple(K.Events, 330, 250),
                    Triple(K.Next, 170, 170), Triple(K.Next, 330, 110), Triple(K.Next, 330, 70), Triple(K.Next, 200, 70), Triple(K.Next, 120, 60))) {
                render(ctx, W.pick(ctx, k, d, w.toFloat(), h.toFloat()), w, h, "build/layout/widget_${k.name.lowercase()}_${w}x${h}_$tag.png")
            }
            // Picker previews
            val dir = if (greek) "src/main/res/drawable-el-nodpi" else "src/main/res/drawable-nodpi"
            render(ctx, W.pick(ctx, K.Moon, d, 170f, 170f), 170, 170, "$dir/widget_preview_moon.png", 0)
            render(ctx, W.pick(ctx, K.Tonight, d, 330f, 175f), 330, 175, "$dir/widget_preview_tonight.png", 0)
            render(ctx, W.pick(ctx, K.Events, d, 330f, 175f), 330, 175, "$dir/widget_preview_events.png", 0)
            render(ctx, W.pick(ctx, K.Next, d, 330f, 70f), 330, 70, "$dir/widget_preview_next.png", 0)
        }
        com.polemarxos.nightframe.i18n.Lang.greek = false
    }

    /** Widget data for the widget style shots (a clear night with a forecast). */
    private fun widgetData(ctx: Application, greek: Boolean): com.polemarxos.nightframe.widget.WidgetData? {
        com.polemarxos.nightframe.i18n.Lang.greek = greek
        Fmt.zone = zone
        val prefs = com.polemarxos.nightframe.data.Prefs(ctx)
        prefs.place = place
        val now = java.time.ZonedDateTime.of(2026, 12, 20, 19, 30, 0, 0, zone).toInstant().toEpochMilli()
        return com.polemarxos.nightframe.widget.Widgets.data(ctx, place, now)
    }

    /** Past events never show "in -1 days", and a finished shower gives way to the next one. */
    @Test fun c8_widget_no_past_events() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        com.polemarxos.nightframe.i18n.Lang.greek = true
        Fmt.zone = zone
        for ((day, h) in listOf(22 to 23, 23 to 9, 25 to 13)) {
            val now = java.time.ZonedDateTime.of(2026, 12, day, h, 10, 0, 0, zone).toInstant().toEpochMilli()
            val d = com.polemarxos.nightframe.widget.Widgets.data(ctx, place, now)!!
            for (e in listOfNotNull(d.solar, d.lunar, d.full, d.shower)) {
                org.junit.Assert.assertFalse("$day/12: ${e.title} ${e.countdown}", e.countdown.contains("-"))
                // The Ursids peak on the night of 22 December: shown that night, gone the next morning
                if (day > 22) org.junit.Assert.assertNotEquals("$day/12", "Αρκτίδες", d.shower?.title)
            }
            render(ctx, com.polemarxos.nightframe.widget.Widgets.pick(ctx, K.Events, d, 170f, 250f, WStyle(opacity = 60, hide = setOf("title", "names"))),
                170, 250, "build/layout/events_dec$day.png", 0xFF5E8597.toInt())
        }
        com.polemarxos.nightframe.i18n.Lang.greek = false
    }

    @Test fun c6_widget_styles() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val W = com.polemarxos.nightframe.widget.Widgets
        val styles = listOf(
            "default" to WStyle(),
            "black_square" to WStyle(bg = 1, opacity = 100, corners = 2),
            "light" to WStyle(bg = 7, opacity = 100, corners = 1),
            "purple50_gold" to WStyle(bg = 4, opacity = 50, text = 2, corners = 1),
            "clear_white" to WStyle(opacity = 0, text = 1),
            "teal_large" to WStyle(bg = 3, text = 3, size = 2),
            "small_countdown" to WStyle(bg = 2, size = 0, dates = 2, hide = setOf("meteors")),
            "date_only" to WStyle(bg = 5, dates = 1, hide = setOf("golden", "sunset")),
            "pictures_only" to WStyle(opacity = 60, hide = setOf("title", "names")),
        )
        for (greek in listOf(false, true)) {
            val d = widgetData(ctx, greek)
            val tag = if (greek) "el" else "en"
            for ((name, st) in styles) for ((k, w, h) in listOf(Triple(K.Events, 330, 160), Triple(K.Next, 330, 70), Triple(K.Tonight, 330, 160), Triple(K.Moon, 150, 150)))
                render(ctx, W.pick(ctx, k, d, w.toFloat(), h.toFloat(), st), w, h, "build/layout/style_${name}_${k.name.lowercase()}_$tag.png", 0xFF5E8597.toInt())
            // Pictures only at the sizes people use it: tall, narrow and the user's 2x2
            val p = WStyle(opacity = 60, hide = setOf("title", "names"))
            for ((w, h) in listOf(330 to 250, 170 to 250, 170 to 170, 130 to 170, 330 to 140, 110 to 230, 110 to 145, 140 to 230))
                render(ctx, W.pick(ctx, K.Events, d, w.toFloat(), h.toFloat(), p), w, h, "build/layout/pics_${w}x${h}_$tag.png", 0xFF5E8597.toInt())
            render(ctx, W.pick(ctx, K.Events, d, 250f, 250f, WStyle()), 250, 250, "build/layout/pics_before_$tag.png", 0xFF5E8597.toInt())
        }
        com.polemarxos.nightframe.i18n.Lang.greek = false
    }

    private fun config(file: String, greek: Boolean, kind: com.polemarxos.nightframe.widget.Widgets.Kind, st: WStyle) {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val d = widgetData(ctx, greek)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme(colorScheme = AppColors) {
                WidgetSettings(kind, 0, st, place, WidgetPreview.defaultSize(kind), 60, load = { d }, onSave = { _, _ -> }, onClose = {})
            }
        }
        repeat(10) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage(file)
        com.polemarxos.nightframe.i18n.Lang.greek = false
    }

    @Config(qualifiers = "w360dp-h2000dp-night-xhdpi")
    @Test fun c7_config_all_en() = config("build/layout/config_all_en.png", false, K.Events, WStyle(bg = 4, opacity = 70, text = 2))
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun c7_config_all_el() = config("build/layout/config_all_el.png", true, K.Tonight, WStyle())
    @Test fun c7_config_phone_en() = config("build/layout/config_phone_en.png", false, K.Next, WStyle(bg = 1, opacity = 60))
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun c7_config_small_el() = config("build/layout/config_small_el.png", true, K.Moon, WStyle(bg = 7, corners = 2))

    private fun render(ctx: Application, rv: android.widget.RemoteViews, wDp: Int, hDp: Int, file: String, bg: Int = 0xFF4B6A7A.toInt()) {
        val frame = android.widget.FrameLayout(ctx).apply { setBackgroundColor(bg) }
        val v = rv.apply(ctx, frame)
        val dd = ctx.resources.displayMetrics.density
        frame.addView(v, android.widget.FrameLayout.LayoutParams((wDp * dd).toInt(), (hDp * dd).toInt()))
        val ws = android.view.View.MeasureSpec.makeMeasureSpec((wDp * dd).toInt(), android.view.View.MeasureSpec.EXACTLY)
        val hs = android.view.View.MeasureSpec.makeMeasureSpec((hDp * dd).toInt(), android.view.View.MeasureSpec.EXACTLY)
        frame.measure(ws, hs); frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
        val bmp = android.graphics.Bitmap.createBitmap(frame.width, frame.height, android.graphics.Bitmap.Config.ARGB_8888)
        frame.draw(android.graphics.Canvas(bmp))
        java.io.File(file).parentFile?.mkdirs()
        java.io.FileOutputStream(file).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Greek layout check
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun g1_tonight_el() = shoot("build/layout/tonight_el.png", 1.3f) { com.polemarxos.nightframe.i18n.Lang.greek = true; it.computeNow(); it.tab = Tab.Tonight }
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun g2_tonight_all_el() = shoot("build/layout/tonight_all_el.png") { com.polemarxos.nightframe.i18n.Lang.greek = true; it.computeNow(); it.tab = Tab.Tonight }
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun g3_events_el() = shoot("build/layout/events_all_el.png") { com.polemarxos.nightframe.i18n.Lang.greek = true; it.computeNow(); it.tab = Tab.Events }
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun g4_finder_el() = shoot("build/layout/finder_el.png", 1.3f) { com.polemarxos.nightframe.i18n.Lang.greek = true; it.previewPose = 90.0 to 30.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.showAr = true }
    @Config(qualifiers = "w360dp-h2600dp-night-xhdpi")
    @Test fun g5_settings_el() = shoot("build/layout/settings_el.png") { com.polemarxos.nightframe.i18n.Lang.greek = true; it.showSettings = true }

    private fun el(vm: AppViewModel, t: Tab) { com.polemarxos.nightframe.i18n.Lang.greek = true; vm.computeNow(); vm.tab = t }
    @Config(qualifiers = "w320dp-h2600dp-night-xhdpi")
    @Test fun h1_tonight_el() = shoot("build/layout/el_tonight.png", 1.3f) { el(it, Tab.Tonight) }
    @Config(qualifiers = "w320dp-h2600dp-night-xhdpi")
    @Test fun h2_moon_el() = shoot("build/layout/el_moon.png", 1.3f) { el(it, Tab.Moon) }
    @Config(qualifiers = "w320dp-h2600dp-night-xhdpi")
    @Test fun h3_milkyway_el() = shoot("build/layout/el_milkyway.png", 1.3f) { el(it, Tab.MilkyWay) }
    @Config(qualifiers = "w320dp-h2600dp-night-xhdpi")
    @Test fun h4_events_el() = shoot("build/layout/el_events.png", 1.3f) { el(it, Tab.Events) }
    @Config(qualifiers = "w320dp-h640dp-night-xhdpi")
    @Test fun h5_planner_el() = shoot("build/layout/el_planner.png", 1.3f) { el(it, Tab.Planner) }
    @Config(qualifiers = "w320dp-h2600dp-night-xhdpi")
    @Test fun h6_settings_el() = shoot("build/layout/el_settings.png", 1.3f) { el(it, Tab.Tonight); it.showSettings = true }

    @org.junit.After fun english() { com.polemarxos.nightframe.i18n.Lang.greek = false }
}
