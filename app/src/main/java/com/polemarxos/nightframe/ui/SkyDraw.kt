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
import kotlin.math.cos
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
