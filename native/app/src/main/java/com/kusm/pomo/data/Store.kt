package com.kusm.pomo.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.kusm.pomo.core.Challenge
import com.kusm.pomo.core.DEFAULT_CHALLENGES
import com.kusm.pomo.core.DEFAULT_GROUPS
import com.kusm.pomo.core.History
import com.kusm.pomo.core.Settings
import com.kusm.pomo.core.TimerState
import kotlinx.serialization.json.Json
import java.util.Locale

/** Everything the app knows. One immutable value, owned by the Engine. */
data class AppData(
    val settings: Settings = Settings(),
    val challenges: List<Challenge> = DEFAULT_CHALLENGES,
    val groups: List<String> = DEFAULT_GROUPS,
    val history: History = History(),
    val timer: TimerState = TimerState(),
) {
    val currentChallenge: Challenge? get() = challenges.firstOrNull { it.id == timer.challengeId }
}

/**
 * SharedPreferences-backed persistence. Deliberately synchronous: the alarm can start the
 * process cold, and it must know the timer state before it does anything else.
 */
class Store(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("pomo", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private inline fun <reified T> read(key: String, raw: String? = prefs.getString(key, null)): T? =
        raw?.let {
            try { json.decodeFromString<T>(it) } catch (e: Exception) {
                Log.w(TAG, "Unreadable $key, using default", e); null
            }
        }

    fun load(): AppData {
        if (!prefs.contains(K_SETTINGS)) importLegacy()?.let { save(null, it); return it }
        return AppData(
            settings = read(K_SETTINGS) ?: defaultSettings(),
            challenges = read(K_CHALLENGES) ?: DEFAULT_CHALLENGES,
            groups = read(K_GROUPS) ?: DEFAULT_GROUPS,
            history = read(K_HISTORY) ?: History(),
            timer = read(K_TIMER) ?: TimerState(),
        )
    }

    /** Writes only what changed since [old] (everything when [old] is null). */
    fun save(old: AppData?, new: AppData) {
        val e = prefs.edit()
        if (old?.settings != new.settings) e.putString(K_SETTINGS, json.encodeToString(new.settings))
        if (old?.challenges != new.challenges) e.putString(K_CHALLENGES, json.encodeToString(new.challenges))
        if (old?.groups != new.groups) e.putString(K_GROUPS, json.encodeToString(new.groups))
        if (old?.history != new.history) e.putString(K_HISTORY, json.encodeToString(new.history))
        if (old?.timer != new.timer) e.putString(K_TIMER, json.encodeToString(new.timer))
        e.apply()
    }

    /** One-shot flags, e.g. "we already asked about full-screen alerts". */
    fun flag(name: String): Boolean = prefs.getBoolean("flag_$name", false)
    fun setFlag(name: String) = prefs.edit().putBoolean("flag_$name", true).apply()

    private fun defaultSettings() =
        Settings(language = if (Locale.getDefault().language == "pl") "pl" else "en")

    /**
     * First run only: if this install replaced the React Native app (same application id), its
     * AsyncStorage database is still on disk. Carry settings, challenges, groups and history over.
     */
    private fun importLegacy(): AppData? = try {
        val file = ctx.getDatabasePath("RKStorage")
        if (!file.exists()) null else {
            val rows = HashMap<String, String>()
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT key, value FROM catalystLocalStorage WHERE key LIKE 'pomo_%'", null).use { c ->
                    while (c.moveToNext()) rows[c.getString(0)] = c.getString(1) ?: continue
                }
            }
            if (rows.isEmpty()) null else AppData(
                settings = read("settings", rows["pomo_settings"]) ?: defaultSettings(),
                challenges = read("challenges", rows["pomo_challenges"]) ?: DEFAULT_CHALLENGES,
                groups = read("groups", rows["pomo_groups"]) ?: DEFAULT_GROUPS,
                history = History(
                    lastGroup = rows["pomo_last_group"],
                    usedOn = read("dates", rows["pomo_challenge_dates"]) ?: emptyMap(),
                    recent = read("recent", rows["pomo_recent_challenges"]) ?: emptyList(),
                ),
            ).also { Log.i(TAG, "Imported data from the previous app") }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Legacy import failed", e); null
    }

    private companion object {
        const val TAG = "Pomo"
        const val K_SETTINGS = "settings"
        const val K_CHALLENGES = "challenges"
        const val K_GROUPS = "groups"
        const val K_HISTORY = "history"
        const val K_TIMER = "timer"
    }
}
