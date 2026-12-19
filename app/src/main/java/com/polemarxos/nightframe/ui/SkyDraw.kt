package com.polemarxos.nightframe.ui

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import com.polemarxos.nightframe.astro.Place
import com.polemarxos.nightframe.astro.Sky
import io.github.cosinekitty.astronomy.Vector
import io.github.cosinekitty.astronomy.rotationEqjHor
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.sin

/**
 * Stars to magnitude 5, constellation lines and names, and the Milky Way outline (5 brightness levels),
 * from d3-celestial (BSD-3, © Olaf Frohn). Positions are J2000 unit vectors.
 */
class SkyCatalog private constructor(
    val stars: List<Star>,
    val lines: List<DoubleArray>,
    val names: List<Label>,
    val milkyWay: List<Ring>,
) {
    class Star(val x: Double, val y: Double, val z: Double, val mag: Float, val bv: Float, val name: String)
    class Label(val x: Double, val y: Double, val z: Double, val rank: Int, private val latin: String, private val greek: String) {
        val name: String get() = if (com.polemarxos.nightframe.i18n.Lang.greek) greek else latin
    }
    /** One outline of the Milky Way; xyz triples. */
    class Ring(val level: Int, val v: DoubleArray)

    companion object {
        @Volatile private var cached: SkyCatalog? = null

        private fun vec(raDeg: Double, decDeg: Double): Triple<Double, Double, Double> {
            val ra = Math.toRadians(raDeg); val dec = Math.toRadians(decDeg)
            return Triple(cos(dec) * cos(ra), cos(dec) * sin(ra), sin(dec))
        }

        private fun ring(nums: List<Double>): DoubleArray {
            val out = DoubleArray(nums.size / 2 * 3)
            for (i in 0 until nums.size / 2) {
                val (x, y, z) = vec(nums[i * 2], nums[i * 2 + 1])
                out[i * 3] = x; out[i * 3 + 1] = y; out[i * 3 + 2] = z
            }
            return out
        }

        fun get(ctx: Context): SkyCatalog = cached ?: synchronized(this) {
            cached ?: load(ctx).also { cached = it }
        }

        private fun lines(ctx: Context, file: String) =
            ctx.assets.open("sky/$file").bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }

        private fun load(ctx: Context): SkyCatalog {
            val stars = lines(ctx, "stars.txt").map { l ->
                val p = l.split(' ', limit = 5)
                val (x, y, z) = vec(p[0].toDouble(), p[1].toDouble())
                Star(x, y, z, p[2].toFloat(), p[3].toFloat(), p.getOrElse(4) { "" })
            }
            val con = lines(ctx, "lines.txt").map { l -> ring(l.split(' ').map { it.toDouble() }) }
            val names = lines(ctx, "names.txt").map { l ->
                val p = l.split(' ', limit = 4)
                val (x, y, z) = vec(p[0].toDouble(), p[1].toDouble())
                val n = p[3].split('|')
                Label(x, y, z, p[2].toInt(), n[0], n.getOrElse(1) { n[0] })
            }
            val mw = lines(ctx, "milkyway.txt").map { l ->
                val p = l.split(' ')
                Ring(p[0].toInt(), ring(p.drop(1).map { it.toDouble() }))
            }
            return SkyCatalog(stars, con, names, mw)
        }
    }
}

/**
 * Turns J2000 directions into camera space (x right, y up, z forward) for one moment, place and phone pose.
 * [r] is the phone's device→world matrix (world: east, magnetic north, up); [declination] in degrees.
 */
class SkyCamera(ms: Long, place: Place, r: FloatArray, declination: Float) {
    private val m = DoubleArray(9)

    init {
        val hor = rotationEqjHor(Sky.time(ms), place.observer)
        val d = Math.toRadians(declination.toDouble())
        val t = Sky.time(ms)
        // Columns of the full matrix: send each J2000 axis through the chain
        for (c in 0 until 3) {
            val e = Vector(if (c == 0) 1.0 else 0.0, if (c == 1) 1.0 else 0.0, if (c == 2) 1.0 else 0.0, t)
            val h = hor.rotate(e) // horizon frame: x north, y west, z up
            val east = -h.y; val north = h.x; val up = h.z
            // To magnetic north
            val e2 = east * cos(d) - north * sin(d)
            val n2 = north * cos(d) + east * sin(d)
            m[c] = r[0] * e2 + r[3] * n2 + r[6] * up
            m[3 + c] = r[1] * e2 + r[4] * n2 + r[7] * up
            m[6 + c] = -(r[2] * e2 + r[5] * n2 + r[8] * up)
        }
    }

    /** J2000 → camera rows; its transpose turns camera directions back into J2000. */
    val matrix: DoubleArray get() = m

    fun x(vx: Double, vy: Double, vz: Double) = m[0] * vx + m[1] * vy + m[2] * vz
    fun y(vx: Double, vy: Double, vz: Double) = m[3] * vx + m[4] * vy + m[5] * vz
    fun z(vx: Double, vy: Double, vz: Double) = m[6] * vx + m[7] * vy + m[8] * vz
}

/** Projection onto the screen with a focal length in pixels. */
class Screen(val w: Float, val h: Float, val f: Float) {
    fun at(x: Double, y: Double, z: Double): Offset? =
        if (z < NEAR) null else Offset((w / 2 + f * x / z).toFloat(), (h / 2 - f * y / z).toFloat())

    /** A closed outline in camera space, clipped to what is in front of the camera (Sutherland–Hodgman). */
    fun polygon(xs: DoubleArray, ys: DoubleArray, zs: DoubleArray, n: Int, into: Path): Boolean {
        var first = true
        var any = false
        for (i in 0 until n) {
            val j = (i + 1) % n
            val ain = zs[i] >= NEAR; val bin = zs[j] >= NEAR
            if (ain) { add(xs[i], ys[i], zs[i], into, first); first = false; any = true }
            if (ain != bin) {
                val t = (NEAR - zs[i]) / (zs[j] - zs[i])
                add(xs[i] + (xs[j] - xs[i]) * t, ys[i] + (ys[j] - ys[i]) * t, NEAR, into, first); first = false
            }
        }
        if (any) into.close()
        return any
    }

    private fun add(x: Double, y: Double, z: Double, p: Path, first: Boolean) {
        val sx = (w / 2 + f * x / z).toFloat().coerceIn(-1e5f, 1e5f)
        val sy = (h / 2 - f * y / z).toFloat().coerceIn(-1e5f, 1e5f)
        if (first) p.moveTo(sx, sy) else p.lineTo(sx, sy)
    }

    companion object { const val NEAR = 0.05 }
}

/** Builds the filled Milky Way, one path per brightness level. */
fun milkyWayPaths(cat: SkyCatalog, cam: SkyCamera, s: Screen): List<Path> {
    val paths = List(5) { Path().apply { fillType = PathFillType.EvenOdd } }
    var xs = DoubleArray(512); var ys = DoubleArray(512); var zs = DoubleArray(512)
    for (ring in cat.milkyWay) {
        val n = ring.v.size / 3
        if (xs.size < n) { xs = DoubleArray(n); ys = DoubleArray(n); zs = DoubleArray(n) }
        for (i in 0 until n) {
            val vx = ring.v[i * 3]; val vy = ring.v[i * 3 + 1]; val vz = ring.v[i * 3 + 2]
            xs[i] = cam.x(vx, vy, vz); ys[i] = cam.y(vx, vy, vz); zs[i] = cam.z(vx, vy, vz)
        }
        s.polygon(xs, ys, zs, n, paths[(ring.level - 1).coerceIn(0, 4)])
    }
    return paths
}

/** Star colour from its B−V index (blue-white to orange). */
fun starColor(bv: Float): Color = when {
    bv < 0.0f -> Color(0xFFBFD4FF)
    bv < 0.3f -> Color(0xFFE4ECFF)
    bv < 0.6f -> Color(0xFFFFF8EC)
    bv < 1.0f -> Color(0xFFFFE6C0)
    bv < 1.4f -> Color(0xFFFFD09A)
    else -> Color(0xFFFFB87A)
}

/** Background colour of a drawn sky for a Sun altitude. */
fun skyColor(sunAlt: Double): Color = when {
    sunAlt > 0 -> Color(0xFF3B6FA8)
    sunAlt > -6 -> Color(0xFF26386E)
    sunAlt > -12 -> Color(0xFF151F48)
    sunAlt > -18 -> Color(0xFF0C1232)
    else -> Color(0xFF060918)
}

/** The Milky Way's brightness on an RA/Dec map (from tools/make_milkyway_map.py). */
class MilkyWayMap private constructor(private val w: Int, private val h: Int, private val v: ByteArray) {
    /** 0..1 at a J2000 direction. */
    fun at(vx: Double, vy: Double, vz: Double): Float {
        var ra = atan2(vy, vx); if (ra < 0) ra += 2 * PI
        val dec = asin(vz.coerceIn(-1.0, 1.0))
        val x = ((ra / (2 * PI)) * w).toInt().coerceIn(0, w - 1)
        val y = ((0.5 - dec / PI) * h).toInt().coerceIn(0, h - 1)
        return (v[y * w + x].toInt() and 0xFF) / 255f
    }

    companion object {
        @Volatile private var cached: MilkyWayMap? = null
        fun get(ctx: Context): MilkyWayMap = cached ?: synchronized(this) {
            cached ?: run {
                val bmp = ctx.assets.open("sky/milkyway_map.png").use { android.graphics.BitmapFactory.decodeStream(it) }
                val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                MilkyWayMap(bmp.width, bmp.height, ByteArray(px.size) { (px[it] and 0xFF).toByte() }).also { bmp.recycle(); cached = it }
            }
        }
    }
}

/**
 * Paints the sky behind the stars, one small pixel block at a time, then shown smoothly enlarged: the sky's colour for the
 * Sun's height (twilight glows towards the Sun), moonlight, haze near the horizon, and the Milky Way's real shape.
 * In camera mode only the Milky Way is painted, see-through.
 */
class SkyPainter(private val mw: MilkyWayMap) {
    private var bmp: android.graphics.Bitmap? = null
    private var px = IntArray(0)

    class Light(
        /** Camera-space unit vectors (x right, y up, z forward). */
        val up: FloatArray, val sun: FloatArray, val moon: FloatArray,
        val sunAlt: Double, val moonAlt: Double, val moonLit: Double,
        /** 0..1 how strongly to show the Milky Way at least (when it is what we look for). */
        val mwAtLeast: Float,
    )

    fun paint(cam: SkyCamera, s: Screen, l: Light, drawn: Boolean, step: Int = 7): android.graphics.Bitmap {
        val bw = (s.w / step).toInt().coerceAtLeast(8); val bh = (s.h / step).toInt().coerceAtLeast(8)
        val b = bmp?.takeIf { it.width == bw && it.height == bh } ?: android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888).also { bmp = it; px = IntArray(bw * bh) }
        val m = cam.matrix
        // Darkness: 0 in daylight/civil twilight, 1 once the Sun is 18° down
        val dark = ((-6.0 - l.sunAlt) / 12.0).coerceIn(0.0, 1.0).toFloat()
        val twilight = (1f - dark) * if (l.sunAlt > -18) 1f else 0f
        val moonUp = if (l.moonAlt > -2) (l.moonLit * ((l.moonAlt + 2) / 20).coerceIn(0.0, 1.0)).toFloat() else 0f
        // A bright Moon or twilight washes out the Milky Way
        val mwVis = maxOf(dark * (1f - 0.75f * moonUp), l.mwAtLeast)
        val day = (l.sunAlt / 6.0 + 1).coerceIn(0.0, 1.0).toFloat()
        // Zenith colour: deep night → blue twilight → day
        val zr = lerp(lerp(0.02f, 0.10f, twilight), 0.24f, day); val zg = lerp(lerp(0.025f, 0.17f, twilight), 0.45f, day); val zb = lerp(lerp(0.06f, 0.36f, twilight), 0.72f, day)
        val f = s.f.toDouble(); val cx = s.w / 2.0; val cy = s.h / 2.0
        var i = 0
        for (yy in 0 until bh) {
            val dy = -(yy * step + step / 2 - cy) / f
            for (xx in 0 until bw) {
                val dx = (xx * step + step / 2 - cx) / f
                val n = 1.0 / sqrt(dx * dx + dy * dy + 1.0)
                val x = dx * n; val y = dy * n; val z = n
                // Camera → J2000 (the matrix is a rotation, so its transpose)
                val vx = m[0] * x + m[3] * y + m[6] * z; val vy = m[1] * x + m[4] * y + m[7] * z; val vz = m[2] * x + m[5] * y + m[8] * z
                val alt = (x * l.up[0] + y * l.up[1] + z * l.up[2]).toFloat() // sine of the altitude
                val haze = if (alt > 0) exp(-alt * 9f) else 1f
                val ext = (alt * 6f).coerceIn(0f, 1f) // the Milky Way fades into the haze
                val raw = mw.at(vx, vy, vz)
                val g = raw * sqrt(raw) * 0.8f * mwVis * ext
                if (!drawn) {
                    val a = (g * 0.55f * 255).toInt().coerceIn(0, 255)
                    px[i++] = (a shl 24) or (0xF0 shl 16) or (0xE8 shl 8) or 0xDC
                    continue
                }
                val cs = (x * l.sun[0] + y * l.sun[1] + z * l.sun[2]).toFloat()
                val cm = (x * l.moon[0] + y * l.moon[1] + z * l.moon[2]).toFloat()
                val sunGlow = twilight * exp((cs - 1f) * 2.2f) * haze
                val moonGlow = moonUp * exp((cm - 1f) * 14f)
                var r = zr + haze * lerp(0.07f, 0.20f, twilight) + sunGlow * 0.75f + moonUp * 0.04f + moonGlow * 0.16f
                var gg = zg + haze * lerp(0.08f, 0.15f, twilight) + sunGlow * 0.36f + moonUp * 0.06f + moonGlow * 0.17f
                var bb = zb + haze * lerp(0.13f, 0.10f, twilight) + sunGlow * 0.12f + moonUp * 0.11f + moonGlow * 0.2f
                r += g * 0.46f; gg += g * 0.45f; bb += g * 0.44f
                // A little noise so the gradients show no bands
                val d = (((xx * 73856093) xor (yy * 19349663)) and 7) / 2048f
                px[i++] = (0xFF shl 24) or (c(r + d) shl 16) or (c(gg + d) shl 8) or c(bb + d)
            }
        }
        b.setPixels(px, 0, bw, 0, 0, bw, bh)
        return b
    }

    private fun c(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}

/** Faint background stars (magnitude 5.3–7.5), placed at random but crowded into the Milky Way as in the real sky. */
class FaintStars private constructor(val x: DoubleArray, val y: DoubleArray, val z: DoubleArray, val mag: FloatArray, val warm: BooleanArray) {
    companion object {
        @Volatile private var cached: FaintStars? = null
        fun get(mw: MilkyWayMap): FaintStars = cached ?: synchronized(this) {
            cached ?: run {
                val n = 30000
                val x = DoubleArray(n); val y = DoubleArray(n); val z = DoubleArray(n); val mag = FloatArray(n); val warm = BooleanArray(n)
                val rnd = java.util.Random(42)
                var i = 0
                while (i < n) {
                    val vz = rnd.nextDouble() * 2 - 1; val a = rnd.nextDouble() * 2 * PI; val rr = sqrt(1 - vz * vz)
                    val vx = rr * cos(a); val vy = rr * sin(a)
                    if (rnd.nextFloat() > 0.12f + 0.88f * minOf(1f, mw.at(vx, vy, vz) * 1.6f)) continue
                    x[i] = vx; y[i] = vy; z[i] = vz
                    mag[i] = 5.3f + 2.2f * kotlin.math.sqrt(rnd.nextFloat()); warm[i] = rnd.nextFloat() < 0.35f
                    i++
                }
                FaintStars(x, y, z, mag, warm).also { cached = it }
            }
        }
    }
}
