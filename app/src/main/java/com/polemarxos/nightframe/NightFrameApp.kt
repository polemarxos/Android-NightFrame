package com.polemarxos.nightframe

import android.app.Application
import com.polemarxos.nightframe.data.Prefs
import com.polemarxos.nightframe.i18n.Lang

/** Sets the app's language before any screen, widget or alert is made. */
class NightFrameApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Lang.apply(Prefs(this).language)
    }
}
