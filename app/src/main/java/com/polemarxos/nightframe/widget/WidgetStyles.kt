package com.polemarxos.nightframe.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.polemarxos.nightframe.data.Prefs
import java.util.concurrent.TimeUnit

/** Each widget's settings, kept by widget id, and how often the widgets refresh. */
object WidgetStyles {
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("widget_styles", Context.MODE_PRIVATE)

    fun get(ctx: Context, id: Int): WStyle = WStyle.decode(prefs(ctx).getString("w$id", null))
    fun put(ctx: Context, id: Int, st: WStyle) = prefs(ctx).edit().putString("w$id", st.encode()).apply()
    fun remove(ctx: Context, id: Int) = prefs(ctx).edit().remove("w$id").apply()

    /** Refresh choices in minutes. */
    val REFRESH = listOf(30, 60, 180, 360)

    /** Redraws the widgets every [Prefs.widgetRefresh] minutes. */
    fun scheduleRefresh(ctx: Context) {
        val min = Prefs(ctx).widgetRefresh.toLong()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("nightframe-widgets", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<WidgetWorker>(min, TimeUnit.MINUTES).build())
    }
}

class WidgetWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { Widgets.updateAll(applicationContext) }
        return Result.success()
    }
}
