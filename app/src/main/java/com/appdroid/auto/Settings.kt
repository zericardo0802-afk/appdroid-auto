package com.appdroid.auto

import android.content.Context

object Settings {
    private const val PREFS = "appdroid_settings"
    private const val KEY_ALLOW_IN_MOTION = "allow_in_motion"

    /** Quando ativo, o vídeo continua tocando com o carro em movimento. */
    fun allowInMotion(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ALLOW_IN_MOTION, false)

    fun setAllowInMotion(context: Context, allow: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ALLOW_IN_MOTION, allow).apply()
    }
}
