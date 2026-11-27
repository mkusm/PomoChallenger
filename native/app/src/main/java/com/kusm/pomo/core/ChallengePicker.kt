package com.kusm.pomo.core

object ChallengePicker {
    const val RECENT_LIMIT = 3
    private const val DIFFERENT_GROUP_BIAS = 0.75

    /**
     * Choose the next break challenge: honour tag filters, avoid recently shown ones, and
     * (optionally) lean toward a different group than last time. Null only when nothing is eligible.
     */
    fun pick(
        challenges: List<Challenge>,
        breakType: SessionType,
        history: History,
        today: String,
        diverseGroups: Boolean,
        lastGroup: String? = history.lastGroup,
        random: () -> Double = Math::random,
    ): Challenge? {
        var eligible = challenges.filter { c ->
            !(Tag.LONG_BREAK_ONLY in c.tags && breakType != SessionType.LONG_BREAK) &&
                !(Tag.SHORT_BREAK_ONLY in c.tags && breakType != SessionType.SHORT_BREAK) &&
                !(Tag.ONCE_A_DAY in c.tags && history.usedOn[c.id] == today)
        }
        // Skip recently shown challenges unless that would leave nothing.
        eligible.filter { it.id !in history.recent }.takeIf { it.isNotEmpty() }?.let { eligible = it }
        if (eligible.isEmpty()) return null

        fun List<Challenge>.any() = this[(random() * size).toInt().coerceAtMost(size - 1)]

        val groups = eligible.map { it.group }.distinct()
        if (!diverseGroups || lastGroup == null || groups.size <= 1) return eligible.any()

        val (same, different) = eligible.partition { it.group == lastGroup }
        val useDifferent = random() < DIFFERENT_GROUP_BIAS && different.isNotEmpty()
        return (if (useDifferent || same.isEmpty()) different else same).any()
    }

    /** History after [shown] has been put in front of the user on [today]. */
    fun record(history: History, shown: Challenge, today: String): History = History(
        lastGroup = shown.group,
        // Entries from earlier days are useless to the once-a-day check; drop them as we go.
        usedOn = history.usedOn.filterValues { it == today } + (shown.id to today),
        recent = (listOf(shown.id) + history.recent.filter { it != shown.id }).take(RECENT_LIMIT),
    )
}
