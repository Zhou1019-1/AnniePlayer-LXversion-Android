package com.annieplayer.annie_music.kt.core.state

import android.content.Context
import android.content.SharedPreferences

object LandscapeLockSettings {

    private const val PREFS_NAME = "annie_shared_prefs"
    private const val KEY_LOCKED = "player-landscape-locked"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    var locked: Boolean
        get() = prefs?.getBoolean(KEY_LOCKED, false) ?: false
        set(value) {
            runCatching { prefs?.edit()?.putBoolean(KEY_LOCKED, value)?.apply() }
        }
}
