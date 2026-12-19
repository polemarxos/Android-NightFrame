package com.polemarxos.nightframe.i18n

import java.util.Locale

/**
 * The app's language: English or Greek. Texts are written in English in the code and looked up in [Greek.map];
 * a missing Greek text falls back to English. `{0}`, `{1}` … in a text are filled in by [tr].
 */
object Lang {
    @Volatile var greek: Boolean = false

    val locale: Locale get() = if (greek) Locale.forLanguageTag("el-GR") else Locale.ENGLISH

    /** [setting]: "auto" (follow the phone), "en" or "el". */
    fun apply(setting: String) {
        greek = when (setting) {
            "el" -> true
            "en" -> false
            else -> Locale.getDefault().language == "el"
        }
    }
}

/** The text in the app's language. */
fun tr(en: String): String = if (Lang.greek) Greek.map[en] ?: en else en

/** The text in the app's language with `{0}`, `{1}` … replaced by [args]. */
fun tr(en: String, vararg args: Any?): String {
    var s = tr(en)
    args.forEachIndexed { i, a -> s = s.replace("{$i}", a.toString()) }
    return s
}

/** Capitals for labels: Greek capitals take no accents (ΩΡΙΩΝ, not ΩΡΊΩΝ). */
fun caps(s: String): String {
    val up = s.uppercase(Lang.locale)
    return java.text.Normalizer.normalize(up, java.text.Normalizer.Form.NFD)
        .replace(Regex("[\\u0300\\u0301\\u0308\\u0342\\u0313\\u0314\\u0345]"), "")
        .let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFC) }
}
