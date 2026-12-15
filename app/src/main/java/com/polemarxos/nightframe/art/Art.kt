package com.polemarxos.nightframe.art

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.polemarxos.nightframe.astro.Eclipse
import com.polemarxos.nightframe.astro.Target
import com.polemarxos.nightframe.astro.Visibility
import io.github.cosinekitty.astronomy.EclipseKind
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** What a picture shows. */
enum class ArtKind { SolarTotal, SolarAnnular, SolarPartial, LunarTotal, LunarPartial, LunarPenumbral, FullMoon, Meteors }

/**
 * Small pictures of how sky events look, drawn with plain Android graphics so that the app (Compose) and the
 * home-screen widgets (bitmaps) share them. Every function draws into a square of [s] pixels at the origin.
 */
object Art {
    private fun p() = Paint(Paint.ANTI_ALIAS_FLAG)

    /** How the eclipse looks from here (or from where it is best, when it can't be seen here). */
    fun kindOf(e: Eclipse): ArtKind {
        val k = if (e.visibility != Visibility.None && e.localKind != null) e.localKind else e.kind
        return if (e.solar) when (k) {
            EclipseKind.Total -> ArtKind.SolarTotal
            EclipseKind.Annular -> ArtKind.SolarAnnular
            else -> ArtKind.SolarPartial
        } else when (k) {
            EclipseKind.Total -> ArtKind.LunarTotal
            EclipseKind.Partial -> ArtKind.LunarPartial
            else -> ArtKind.LunarPenumbral
        }
    }

    /** The covered fraction to draw for an eclipse (local when visible). */
    fun coverOf(e: Eclipse): Double = if (e.solar && e.visibility != Visibility.None && e.localObscuration > 0) e.localObscuration else e.obscuration

    fun draw(c: Canvas, s: Float, kind: ArtKind, cover: Double = 0.6) {
        when (kind) {
            ArtKind.SolarTotal -> solarTotal(c, s)
            ArtKind.SolarAnnular -> { sun(c, s); disc(c, s / 2, s / 2, s * 0.38f * 0.9f, 0xFF0B0E1C.toInt()) }
            ArtKind.SolarPartial -> solarPartial(c, s, cover)
            ArtKind.LunarTotal -> lunarTotal(c, s)
            ArtKind.LunarPartial -> lunarPartial(c, s, cover)
            ArtKind.LunarPenumbral -> lunarPenumbral(c, s)
            ArtKind.FullMoon -> moon(c, s)
            ArtKind.Meteors -> meteors(c, s)
        }
    }

    fun bitmap(px: Int, block: (Canvas, Float) -> Unit): Bitmap =
        Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { block(Canvas(it), px.toFloat()) }

    private fun disc(c: Canvas, x: Float, y: Float, r: Float, color: Int) { c.drawCircle(x, y, r, p().apply { this.color = color }) }

    private fun glow(c: Canvas, s: Float, color: Int, r: Float) {
        c.drawCircle(s / 2, s / 2, s / 2, p().apply {
            shader = RadialGradient(s / 2, s / 2, s / 2, intArrayOf(color, color and 0x00FFFFFF), floatArrayOf(r / (s / 2), 1f), Shader.TileMode.CLAMP)
        })
    }

    private fun sun(c: Canvas, s: Float) {
        val r = s * 0.38f
        glow(c, s, 0x66FFB347, r)
        c.drawCircle(s / 2, s / 2, r, p().apply {
            shader = RadialGradient(s * 0.44f, s * 0.42f, r * 1.2f, 0xFFFFF0A8.toInt(), 0xFFFF9A1F.toInt(), Shader.TileMode.CLAMP)
        })
    }

    private fun solarTotal(c: Canvas, s: Float) {
        val r = s * 0.3f
        val cx = s / 2; val cy = s / 2
        glow(c, s, 0x99FFF6D8.toInt(), r)
        // Corona streamers
        val ray = p().apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = s * 0.018f }
        for (i in 0 until 16) {
            val a = i * PI / 8 + 0.2
            val len = r * (1.35f + 0.35f * ((i * 7) % 3) / 2f)
            ray.shader = LinearGradient(cx, cy, (cx + cos(a) * len).toFloat(), (cy + sin(a) * len).toFloat(),
                0xEEFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawLine(cx, cy, (cx + cos(a) * len).toFloat(), (cy + sin(a) * len).toFloat(), ray)
        }
        c.drawCircle(cx, cy, r * 1.06f, p().apply { color = 0xFFFFFBEA.toInt(); maskFilter = BlurMaskFilter(s * 0.02f, BlurMaskFilter.Blur.NORMAL) })
        disc(c, cx, cy, r, 0xFF05070F.toInt())
    }

    /** Separation of two circles (radii [r1], [r2]) whose overlap covers [frac] of circle 1. */
    private fun sepFor(frac: Double, r1: Double, r2: Double): Double {
        fun overlap(d: Double): Double {
            if (d >= r1 + r2) return 0.0
            if (d <= kotlin.math.abs(r1 - r2)) return PI * minOf(r1, r2) * minOf(r1, r2)
            val a = r1 * r1 * acos(((d * d + r1 * r1 - r2 * r2) / (2 * d * r1)).coerceIn(-1.0, 1.0))
            val b = r2 * r2 * acos(((d * d + r2 * r2 - r1 * r1) / (2 * d * r2)).coerceIn(-1.0, 1.0))
            val k = 0.5 * sqrt(((-d + r1 + r2) * (d + r1 - r2) * (d - r1 + r2) * (d + r1 + r2)).coerceAtLeast(0.0))
            return a + b - k
        }
        val target = frac.coerceIn(0.03, 0.98) * PI * r1 * r1
        var lo = kotlin.math.abs(r1 - r2); var hi = r1 + r2
        repeat(40) { val mid = (lo + hi) / 2; if (overlap(mid) > target) lo = mid else hi = mid }
        return (lo + hi) / 2
    }

    private fun solarPartial(c: Canvas, s: Float, cover: Double) {
        sun(c, s)
        val r = s * 0.38
        val d = sepFor(cover, r, r * 1.02).toFloat()
        disc(c, s / 2 + d * 0.62f, s / 2 - d * 0.78f, (r * 1.02).toFloat(), 0xFF0B0E1C.toInt())
    }

    private fun moonBody(c: Canvas, s: Float, light: Int = 0xFFF4F1E7.toInt(), dark: Int = 0xFFC9C3B3.toInt()) {
        val r = s * 0.38f
        c.drawCircle(s / 2, s / 2, r, p().apply { shader = RadialGradient(s * 0.42f, s * 0.4f, r * 1.3f, light, dark, Shader.TileMode.CLAMP) })
        // A few "seas"
        val sea = p().apply { color = 0x22404050 }
        c.drawCircle(s * 0.42f, s * 0.42f, r * 0.24f, sea); c.drawCircle(s * 0.6f, s * 0.38f, r * 0.17f, sea)
        c.drawCircle(s * 0.55f, s * 0.6f, r * 0.2f, sea); c.drawCircle(s * 0.38f, s * 0.6f, r * 0.11f, sea)
    }

    private fun moon(c: Canvas, s: Float) { glow(c, s, 0x55EDEAE0, s * 0.38f); moonBody(c, s) }

    private fun lunarTotal(c: Canvas, s: Float) {
        glow(c, s, 0x66C2452D, s * 0.38f)
        val r = s * 0.38f
        c.drawCircle(s / 2, s / 2, r, p().apply { shader = RadialGradient(s * 0.42f, s * 0.4f, r * 1.3f, 0xFFE07A4A.toInt(), 0xFF7A2410.toInt(), Shader.TileMode.CLAMP) })
        val sea = p().apply { color = 0x33300800 }
        c.drawCircle(s * 0.42f, s * 0.42f, r * 0.24f, sea); c.drawCircle(s * 0.58f, s * 0.6f, r * 0.2f, sea)
    }

    private fun lunarPartial(c: Canvas, s: Float, cover: Double) {
        glow(c, s, 0x44EDEAE0, s * 0.38f)
        moonBody(c, s)
        val r = s * 0.38
        val big = r * 1.45 // the Earth's shadow is much bigger than the Moon
        val d = sepFor(cover, r, big).toFloat()
        c.save()
        c.clipPath(Path().apply { addCircle(s / 2, s / 2, r.toFloat(), Path.Direction.CW) })
        c.drawCircle(s / 2 - d * 0.8f, s / 2 + d * 0.6f, big.toFloat(), p().apply {
            shader = RadialGradient(s / 2 - d * 0.8f, s / 2 + d * 0.6f, big.toFloat(), intArrayOf(0xF0581A0E.toInt(), 0xE8882E18.toInt(), 0xCC9A3A22.toInt()), floatArrayOf(0f, 0.9f, 1f), Shader.TileMode.CLAMP)
        })
        c.restore()
    }

    private fun lunarPenumbral(c: Canvas, s: Float) {
        glow(c, s, 0x44EDEAE0, s * 0.38f)
        moonBody(c, s)
        val r = s * 0.38f
        c.drawCircle(s / 2, s / 2, r, p().apply {
            shader = LinearGradient(s / 2 - r, s / 2 + r * 0.5f, s / 2 + r, s / 2 - r * 0.5f, 0x88202330.toInt(), 0x00202330, Shader.TileMode.CLAMP)
        })
    }

    private fun meteors(c: Canvas, s: Float) {
        val star = p().apply { color = 0xCCFFFFFF.toInt() }
        listOf(0.18f to 0.22f, 0.8f to 0.16f, 0.72f to 0.78f, 0.25f to 0.7f, 0.5f to 0.12f).forEach { (x, y) -> c.drawCircle(s * x, s * y, s * 0.015f, star) }
        val streak = p().apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        listOf(Triple(0.3f, 0.25f, 0.5f), Triple(0.5f, 0.42f, 0.42f), Triple(0.2f, 0.52f, 0.3f)).forEach { (x, y, len) ->
            val x0 = s * x; val y0 = s * y; val x1 = x0 + s * len * 0.8f; val y1 = y0 + s * len * 0.6f
            streak.strokeWidth = s * 0.035f
            streak.shader = LinearGradient(x0, y0, x1, y1, 0x004FD1C5, 0xFFE6FFFC.toInt(), Shader.TileMode.CLAMP)
            c.drawLine(x0, y0, x1, y1, streak)
            c.drawCircle(x1, y1, s * 0.03f, p().apply { color = 0xFFFFFFFF.toInt() })
        }
    }

    /** A small picture of a planet. */
    fun planet(c: Canvas, s: Float, t: Target) {
        val cx = s / 2; val cy = s / 2
        val r = if (t == Target.Saturn) s * 0.28f else s * 0.42f
        val body = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        fun shade(light: Int, dark: Int) = p().apply { shader = RadialGradient(cx - r * 0.35f, cy - r * 0.35f, r * 1.5f, light, dark, Shader.TileMode.CLAMP) }
        if (t == Target.Saturn) {
            // Back half of the ring
            val ring = p().apply { style = Paint.Style.STROKE; strokeWidth = s * 0.07f; color = 0xFFC8B27A.toInt() }
            c.drawArc(RectF(cx - s * 0.47f, cy - s * 0.15f, cx + s * 0.47f, cy + s * 0.15f), 180f, 180f, false, ring)
        }
        when (t) {
            Target.Mercury -> {
                c.drawPath(body, shade(0xFFC9C4BB.toInt(), 0xFF6F6A63.toInt()))
                val crater = p().apply { color = 0x33000000 }
                c.drawCircle(cx - r * 0.3f, cy - r * 0.1f, r * 0.18f, crater); c.drawCircle(cx + r * 0.3f, cy + r * 0.35f, r * 0.13f, crater)
                c.drawCircle(cx + r * 0.15f, cy - r * 0.45f, r * 0.1f, crater)
            }
            Target.Venus -> c.drawPath(body, shade(0xFFFFF4D6.toInt(), 0xFFD8B26E.toInt()))
            Target.Mars -> {
                c.drawPath(body, shade(0xFFF08A5D.toInt(), 0xFF9A3B1F.toInt()))
                c.save(); c.clipPath(body)
                c.drawOval(RectF(cx - r * 0.6f, cy - r * 0.05f, cx + r * 0.2f, cy + r * 0.35f), p().apply { color = 0x558A2E14 })
                c.drawOval(RectF(cx - r * 0.5f, cy - r * 1.1f, cx + r * 0.5f, cy - r * 0.75f), p().apply { color = 0xEEFFFFFF.toInt() })
                c.restore()
            }
            Target.Jupiter -> {
                c.drawPath(body, shade(0xFFF2DCC0.toInt(), 0xFFB88A5C.toInt()))
                c.save(); c.clipPath(body)
                val band = p().apply { color = 0x88A2673C.toInt() }
                listOf(-0.55f to 0.12f, -0.2f to 0.16f, 0.25f to 0.14f, 0.6f to 0.1f).forEach { (y, h) -> c.drawRect(cx - r, cy + r * y, cx + r, cy + r * (y + h), band) }
                c.drawOval(RectF(cx + r * 0.1f, cy + r * 0.28f, cx + r * 0.5f, cy + r * 0.46f), p().apply { color = 0xFFC1543A.toInt() })
                c.restore()
            }
            Target.Saturn -> {
                c.drawPath(body, shade(0xFFF6E4A8.toInt(), 0xFFC4A55E.toInt()))
                c.save(); c.clipPath(body)
                val band = p().apply { color = 0x55A88A48 }
                c.drawRect(cx - r, cy - r * 0.3f, cx + r, cy - r * 0.1f, band); c.drawRect(cx - r, cy + r * 0.2f, cx + r, cy + r * 0.35f, band)
                c.restore()
                // Front half of the ring
                val ring = p().apply { style = Paint.Style.STROKE; strokeWidth = s * 0.07f; color = 0xFFE3CD8F.toInt() }
                c.drawArc(RectF(cx - s * 0.47f, cy - s * 0.15f, cx + s * 0.47f, cy + s * 0.15f), 0f, 180f, false, ring)
            }
            Target.Moon -> moonBody(c, s)
            Target.Sun -> sun(c, s)
            Target.Core -> {
                glow(c, s, 0xAAB48CFF.toInt(), s * 0.1f)
                disc(c, cx, cy, s * 0.08f, 0xFFFFFFFF.toInt())
            }
        }
    }
}
