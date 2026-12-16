package com.auralis.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlin.reflect.KProperty

object Prefs {
    lateinit var sp: SharedPreferences
    fun init(ctx: Context) { sp = ctx.getSharedPreferences("auralis", Context.MODE_PRIVATE) }
}

/** A SharedPreferences value that is also Compose state: changing it redraws everything that reads it. */
class Pref<T : Any>(private val key: String, private val def: T) {
    private var state: MutableState<T>? = null
    @Suppress("UNCHECKED_CAST")
    private fun read(): T = when (def) {
        is Boolean -> Prefs.sp.getBoolean(key, def)
        is Int -> Prefs.sp.getInt(key, def)
        is Float -> Prefs.sp.getFloat(key, def)
        is Long -> Prefs.sp.getLong(key, def)
        is String -> Prefs.sp.getString(key, def) ?: def
        else -> def
    } as T
    private fun st(): MutableState<T> = state ?: mutableStateOf(read()).also { state = it }
    operator fun getValue(r: Any?, p: KProperty<*>): T = st().value
    operator fun setValue(r: Any?, p: KProperty<*>, v: T) {
        st().value = v
        val e = Prefs.sp.edit()
        when (v) {
            is Boolean -> e.putBoolean(key, v)
            is Int -> e.putInt(key, v)
            is Float -> e.putFloat(key, v)
            is Long -> e.putLong(key, v)
            is String -> e.putString(key, v)
        }
        e.apply()
    }
}

object Settings {
    var theme by Pref("theme", 0)            // 0 System, 1 Light, 2 Dark, 3.. presets (same ids as the iOS app)
    var accent by Pref("accent", "")
    var region by Pref("region", "")
    var username by Pref("username", "")
    var avatar by Pref("avatar", "")
    var onboarded by Pref("onboarded", false)
    var setupDone by Pref("setupDone", false)
    var signinAsked by Pref("signinAsked", false)
    var artistsAsked by Pref("artistsAsked", false)
    var resumeLast by Pref("resumeLast", true)
    var hpPause by Pref("hpPause", true)
    var hpPlay by Pref("hpPlay", false)
    var playerLight by Pref("playerLight", false)
    var serverURL by Pref("serverURL", "")
    var speed by Pref("playSpeed", 1f)
    var lastBackup by Pref("lastBackup", 0L)
}
