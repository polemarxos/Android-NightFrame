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
import com.polemarxos.nightframe.astro.CloudHour
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.ui.App
import com.polemarxos.nightframe.ui.AppColors
import com.polemarxos.nightframe.ui.AppViewModel
import com.polemarxos.nightframe.ui.Fmt
import com.polemarxos.nightframe.ui.Tab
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
    @Test fun d2_finder_high_arrow() = shoot("build/layout/finder_high.png") { it.previewPose = 200.0 to -20.0; it.arTarget = com.polemarxos.nightframe.ui.FindTarget.Band; it.showAr = true }

    /** Both home-screen widgets over a photo-like background. */
    @Test fun c5_widgets() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val d = com.polemarxos.nightframe.widget.WidgetData(120.0, "Waxing gibbous", 68, false, "Supermoon Thu 24 Dec · in 9 days",
            "Partial lunar eclipse · Fri 28 Aug", "Milky Way 22:45–04:05", "Tonight 88/100 · Excellent", "Athens, GR")
        fun render(rv: android.widget.RemoteViews, wDp: Int, hDp: Int, file: String) {
            val frame = android.widget.FrameLayout(ctx).apply { setBackgroundColor(0xFF4B6A7A.toInt()) }
            val v = rv.apply(ctx, frame)
            val dd = ctx.resources.displayMetrics.density
            frame.addView(v, android.widget.FrameLayout.LayoutParams((wDp * dd).toInt(), (hDp * dd).toInt()))
            val ws = android.view.View.MeasureSpec.makeMeasureSpec((wDp * dd).toInt(), android.view.View.MeasureSpec.EXACTLY)
            val hs = android.view.View.MeasureSpec.makeMeasureSpec((hDp * dd).toInt(), android.view.View.MeasureSpec.EXACTLY)
            frame.measure(ws, hs); frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
            val bmp = android.graphics.Bitmap.createBitmap(frame.width, frame.height, android.graphics.Bitmap.Config.ARGB_8888)
            frame.draw(android.graphics.Canvas(bmp))
            java.io.File("build/layout").mkdirs()
            java.io.FileOutputStream(file).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        render(com.polemarxos.nightframe.widget.Widgets.moonViews(ctx, d), 150, 150, "build/layout/widget_moon.png")
        render(com.polemarxos.nightframe.widget.Widgets.skyViews(ctx, d), 320, 140, "build/layout/widget_sky.png")
    }
}
