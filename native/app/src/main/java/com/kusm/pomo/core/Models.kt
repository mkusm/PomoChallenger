package com.kusm.pomo.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Serial names match the React Native app's stored JSON, so LegacyImport can decode it as-is.

@Serializable
enum class SessionType {
    @SerialName("work") WORK,
    @SerialName("shortBreak") SHORT_BREAK,
    @SerialName("longBreak") LONG_BREAK;

    val isBreak: Boolean get() = this != WORK
}

@Serializable
data class Settings(
    val workDuration: Int = 25,        // minutes
    val shortBreakDuration: Int = 5,
    val longBreakDuration: Int = 15,
    val autoStart: Boolean = false,
    val persistentNotification: Boolean = false,
    val diverseGroups: Boolean = true,
    val insistentAlarm: Boolean = false,
    val inlineChallenge: Boolean = false,
    /** Android 16+: show the countdown as a system Live Update instead of the custom bar. */
    val liveUpdate: Boolean = false,
    val language: String = "en",       // "en" | "pl"
) {
    fun durationMs(type: SessionType): Long = 60_000L * when (type) {
        SessionType.WORK -> workDuration
        SessionType.SHORT_BREAK -> shortBreakDuration
        SessionType.LONG_BREAK -> longBreakDuration
    }

    companion object {
        const val MIN_MINUTES = 1
        const val MAX_MINUTES = 120
    }
}

@Serializable
enum class Tag {
    @SerialName("long-break-only") LONG_BREAK_ONLY,
    @SerialName("short-break-only") SHORT_BREAK_ONLY,
    @SerialName("once-a-day") ONCE_A_DAY,
}

@Serializable
data class Challenge(
    val id: String,
    val text: String,
    val group: String,
    val tags: List<Tag> = emptyList(),
)

/** What the picker needs to remember between breaks. */
@Serializable
data class History(
    val lastGroup: String? = null,
    /** challenge id → ISO local date it was last shown; drives the once-a-day tag. */
    val usedOn: Map<String, String> = emptyMap(),
    /** Most recent first. */
    val recent: List<String> = emptyList(),
)

/** The state before the last transition, kept so it can be undone (depth 1). */
@Serializable
data class Snapshot(
    val session: SessionType,
    val completed: Int,
    val challengeId: String? = null,
)

@Serializable
data class TimerState(
    val session: SessionType = SessionType.WORK,
    val completed: Int = 0,
    /** Wall-clock ms when the session ends. Non-null exactly when the timer is running. */
    val endAt: Long? = null,
    /** Time left when paused mid-session; null means a fresh, full-length session. */
    val pausedRemainingMs: Long? = null,
    val previous: Snapshot? = null,
    /** The break challenge currently on offer. */
    val challengeId: String? = null,
    /** True while the full-screen challenge prompt should be showing. */
    val challengePrompt: Boolean = false,
) {
    val running: Boolean get() = endAt != null
}

val DEFAULT_GROUPS = listOf("Fitness", "Home")

val DEFAULT_CHALLENGES = listOf(
    Challenge("1", "Do 20 pushups", "Fitness"),
    Challenge("3", "30 squats", "Fitness"),
    Challenge("4", "10 pull ups", "Fitness"),
    Challenge("5", "Clean something nearby", "Home"),
    Challenge("6", "Dishes", "Home"),
    Challenge("7", "Laundry", "Home"),
)
