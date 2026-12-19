package com.polemarxos.nightframe.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import com.polemarxos.nightframe.astro.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** The phone's location without Google services: last known fix, else one fresh fix. */
object Locator {
    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun locate(ctx: Context): Location? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val providers = lm.getProviders(true)
        val recent = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .filter { System.currentTimeMillis() - it.time < 30 * 60_000L }
            .minByOrNull { it.accuracy }
        if (recent != null) return recent
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { it in providers }
        val fresh = if (provider != null && Build.VERSION.SDK_INT >= 30) withTimeoutOrNull(20_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cancel = CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                lm.getCurrentLocation(provider, cancel, ctx.mainExecutor) { loc -> if (cont.isActive) cont.resume(loc) }
            }
        } else null
        return fresh ?: providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }

    /** Town name for a point, or "" when the phone has no geocoder (works offline-tolerant). */
    suspend fun name(ctx: Context, lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext ""
            @Suppress("DEPRECATION")
            val a = Geocoder(ctx, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull() ?: return@withContext ""
            listOfNotNull(a.locality ?: a.subAdminArea ?: a.adminArea, a.countryCode).joinToString(", ")
        } catch (_: Exception) { "" }
    }

    fun toPlace(l: Location, name: String = "") = Place(l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else 0.0, name)

    fun coords(p: Place) = String.format(com.polemarxos.nightframe.i18n.Lang.locale, "%.4f°%s, %.4f°%s",
        kotlin.math.abs(p.lat), if (p.lat >= 0) "N" else "S", kotlin.math.abs(p.lon), if (p.lon >= 0) "E" else "W")
}
