package com.daypilot.domain

import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

data class ParsedTask(
    val title: String,
    val epochDay: Long,
    val startMinute: Int?,
    val durationMinutes: Int?,
    val priority: Priority?,
    val categoryName: String?,
    val repeat: RepeatRule,
    val repeatDays: Int,
)

/**
 * Offline rule-based parser for quick task entry, e.g.
 * "Study Python tomorrow at 8 AM for 2 hours", "Gym every weekday 6:30am 1h #exercise",
 * "Team sync from 3 to 4pm on friday !high".
 * No network, no AI APIs: plain regular expressions over common English phrasing.
 */
class NaturalLanguageParser(private val categoryNames: List<String> = emptyList()) {

    private class Work(text: String) {
        var original = StringBuilder(text)
        var lower = StringBuilder(text.lowercase())
        val sameLength = original.length == lower.length
        fun find(r: Regex): MatchResult? = r.find(lower)
        fun blank(m: MatchResult) {
            val range = m.range
            for (i in range) {
                lower.setCharAt(i, ' ')
                if (sameLength) original.setCharAt(i, ' ')
            }
        }
        fun title(): String = (if (sameLength) original else lower).toString()
    }

    fun parse(input: String, today: LocalDate, nowMinute: Int = 9 * 60): ParsedTask {
        val w = Work(input.trim())
        var date: LocalDate? = null
        var start: Int? = null
        var duration: Int? = null
        var priority: Priority? = null
        var category: String? = null
        var repeat = RepeatRule.NONE
        var repeatDays = 0

        // ---- priority
        w.find(Regex("""(\b(high|top)\s+priority\b|\burgent\b|\bimportant\b|!high\b|!{2,})"""))?.let { priority = Priority.HIGH; w.blank(it) }
        if (priority == null) w.find(Regex("""(\blow\s+priority\b|!low\b)"""))?.let { priority = Priority.LOW; w.blank(it) }
        if (priority == null) w.find(Regex("""(\b(medium|normal)\s+priority\b|!med(ium)?\b)"""))?.let { priority = Priority.MEDIUM; w.blank(it) }

        // ---- explicit category: #coding
        w.find(Regex("""#([\p{L}\d_]+)"""))?.let { m ->
            val tag = m.groupValues[1]
            category = categoryNames.firstOrNull { it.lowercase().startsWith(tag) } ?: categoryNames.firstOrNull { tag.startsWith(it.lowercase()) }
            w.blank(m)
        }

        // ---- repeat
        val dayNames = """(monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|tues|wed|thu|thur|thurs|fri|sat|sun)"""
        w.find(Regex("""\b(every\s*day|daily)\b"""))?.let { repeat = RepeatRule.DAILY; w.blank(it) }
        if (repeat == RepeatRule.NONE) w.find(Regex("""\b(every\s+weekdays?|on\s+weekdays|weekdays)\b"""))?.let { repeat = RepeatRule.WEEKDAYS; w.blank(it) }
        if (repeat == RepeatRule.NONE) w.find(Regex("""\b(every\s+weekends?|on\s+weekends|weekends)\b"""))?.let { repeat = RepeatRule.WEEKENDS; w.blank(it) }
        if (repeat == RepeatRule.NONE) w.find(Regex("""\b(every\s+month|monthly)\b"""))?.let { repeat = RepeatRule.MONTHLY; w.blank(it) }
        if (repeat == RepeatRule.NONE) w.find(Regex("""\bevery\s+($dayNames(?:\s*(?:,|and|&)\s*$dayNames)*)\b"""))?.let { m ->
            Regex(dayNames).findAll(m.groupValues[1]).forEach { repeatDays = repeatDays or DayMask.bit(dayOf(it.value).value) }
            repeat = RepeatRule.CUSTOM_DAYS; w.blank(m)
        }
        if (repeat == RepeatRule.NONE) w.find(Regex("""\b(every\s+week|weekly)\b"""))?.let { repeat = RepeatRule.WEEKLY; w.blank(it) }

        // ---- relative start "in 30 minutes" / "in 2 hours" (today, from now)
        w.find(Regex("""\bin\s+(\d+)\s*(minutes?|mins?|hours?|hrs?)\b"""))?.let { m ->
            val n = m.groupValues[1].toInt()
            val mins = if (m.groupValues[2].startsWith("h")) n * 60 else n
            val abs = nowMinute + mins
            date = today.plusDays((abs / DayTime.MINUTES_PER_DAY).toLong())
            start = DayTime.roundUp(abs % DayTime.MINUTES_PER_DAY)
            w.blank(m)
        }

        // ---- dates
        if (date == null) w.find(Regex("""\b(the\s+)?day\s+after\s+tomorrow\b"""))?.let { date = today.plusDays(2); w.blank(it) }
        if (date == null) w.find(Regex("""\b(tomorrow|tmrw|tmr|tomorow)\b"""))?.let { date = today.plusDays(1); w.blank(it) }
        if (date == null) w.find(Regex("""\btoday\b"""))?.let { date = today; w.blank(it) }
        if (date == null) w.find(Regex("""\bin\s+(\d{1,3})\s+days?\b"""))?.let { date = today.plusDays(it.groupValues[1].toLong()); w.blank(it) }
        if (date == null) w.find(Regex("""\bnext\s+week\b"""))?.let { date = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)); w.blank(it) }
        val months = """(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*"""
        if (date == null) w.find(Regex("""\b(?:on\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?$months\b"""))?.let { m ->
            date = futureDate(today, monthOf(m.groupValues[2]), m.groupValues[1].toInt()); if (date != null) w.blank(m)
        }
        if (date == null) w.find(Regex("""\b(?:on\s+)?$months\s+(\d{1,2})(?:st|nd|rd|th)?\b"""))?.let { m ->
            date = futureDate(today, monthOf(m.groupValues[1]), m.groupValues[2].toInt()); if (date != null) w.blank(m)
        }
        if (date == null) w.find(Regex("""\b(?:on\s+)?(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b"""))?.let { m ->
            // Day/month order (common outside the US).
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            date = if (y != null) runCatching { LocalDate.of(y, mo, d) }.getOrNull() else futureDate(today, mo, d)
            if (date != null) w.blank(m)
        }
        if (date == null && repeat == RepeatRule.NONE) w.find(Regex("""\b(?:on\s+|next\s+|this\s+)?$dayNames\b"""))?.let { m ->
            val dow = dayOf(Regex(dayNames).find(m.value)!!.value)
            date = if (m.value.startsWith("next")) today.with(TemporalAdjusters.next(dow)) else today.with(TemporalAdjusters.nextOrSame(dow))
            w.blank(m)
        }

        // ---- time range "from 8 to 10am", "8-10 pm", "14:00-15:30"
        w.find(Regex("""\b(from\s+)?(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?\s*(?:-|–|to|until|till)\s*(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?(?!\w)"""))?.let { m ->
            val g = m.groupValues
            val hasSignal = g[1].isNotEmpty() || g[4].isNotEmpty() || g[7].isNotEmpty() || g[3].isNotEmpty() || g[6].isNotEmpty()
            if (hasSignal) {
                val endMer = g[7].ifEmpty { null }
                val startMer = g[4].ifEmpty { null }
                var e = toMinute(g[5].toInt(), g[6].toIntOrNull() ?: 0, endMer, guess = startMer == null)
                var s = toMinute(g[2].toInt(), g[3].toIntOrNull() ?: 0, startMer ?: endMer, guess = endMer == null)
                if (s != null && e != null) {
                    // "11-1pm" => 11am-1pm
                    if (startMer == null && s > e && s - 12 * 60 >= 0 && s - 12 * 60 < e) s -= 12 * 60
                    if (e <= s) e += DayTime.MINUTES_PER_DAY
                    start = s; duration = e - s
                    w.blank(m)
                }
            }
        }

        // ---- single time
        if (start == null) w.find(Regex("""\b(?:at\s+|@\s*)?(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)(?!\w)"""))?.let { m ->
            start = toMinute(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull() ?: 0, m.groupValues[3], false); if (start != null) w.blank(m)
        }
        if (start == null) w.find(Regex("""\b(?:at\s+)?([01]?\d|2[0-3]):([0-5]\d)\b"""))?.let { m ->
            start = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt(); w.blank(m)
        }
        if (start == null) w.find(Regex("""(?:\bat\s+|@\s*)(\d{1,2})\b(?!\s*(?:h|hours?|hrs?|min|minutes?|mins?|days?|%))"""))?.let { m ->
            start = toMinute(m.groupValues[1].toInt(), 0, null, guess = true); if (start != null) w.blank(m)
        }
        if (start == null) w.find(Regex("""\b(?:at\s+)?noon\b"""))?.let { start = 12 * 60; w.blank(it) }
        if (start == null) w.find(Regex("""\b(in\s+the\s+|this\s+)morning\b"""))?.let { start = 9 * 60; w.blank(it) }
        if (start == null) w.find(Regex("""\b(in\s+the\s+|this\s+)afternoon\b"""))?.let { start = 14 * 60; w.blank(it) }
        if (start == null) w.find(Regex("""\b(in\s+the\s+|this\s+)evening\b"""))?.let { start = 18 * 60; w.blank(it) }
        if (start == null) w.find(Regex("""\btonight\b"""))?.let { start = 20 * 60; if (date == null) date = today; w.blank(it) }

        // ---- duration
        if (duration == null) w.find(Regex("""\bfor\s+half\s+an?\s+hour\b"""))?.let { duration = 30; w.blank(it) }
        if (duration == null) w.find(Regex("""\bfor\s+an?\s+hour\b"""))?.let { duration = 60; w.blank(it) }
        if (duration == null) w.find(Regex("""\b(?:for\s+)?(\d+)\s*h(?:ours?|rs?)?\s*(?:and\s*)?(\d+)\s*m(?:in(?:ute)?s?)?\b"""))?.let { m ->
            duration = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt(); w.blank(m)
        }
        if (duration == null) w.find(Regex("""\b(?:for\s+)?(\d+(?:\.\d+)?)\s*(hours?|hrs?|h|minutes?|mins?|min|m)\b"""))?.let { m ->
            val n = m.groupValues[1].toDouble()
            duration = if (m.groupValues[2].startsWith("h")) (n * 60).toInt() else n.toInt()
            w.blank(m)
        }

        // ---- category from keywords
        if (category == null) category = guessCategory(input.lowercase())

        val title = cleanTitle(w.title()).ifBlank { input.trim() }
        return ParsedTask(
            title = title,
            epochDay = (date ?: if (start != null && start!! < nowMinute && repeat == RepeatRule.NONE) today.plusDays(1) else today).toEpochDay(),
            startMinute = start,
            durationMinutes = duration?.coerceIn(1, DayTime.MINUTES_PER_DAY),
            priority = priority,
            categoryName = category,
            repeat = repeat,
            repeatDays = repeatDays,
        )
    }

    private fun toMinute(h: Int, m: Int, meridiem: String?, guess: Boolean): Int? {
        if (m !in 0..59) return null
        val mer = meridiem?.replace(".", "")
        return when {
            mer == "am" -> if (h !in 1..12) null else (h % 12) * 60 + m
            mer == "pm" -> if (h !in 1..12) null else (h % 12 + 12) * 60 + m
            h !in 0..23 -> null
            // Without am/pm, small hours are usually afternoon ("at 3" => 3 PM).
            guess && h in 1..6 -> (h + 12) * 60 + m
            else -> h * 60 + m
        }
    }

    private fun dayOf(s: String): DayOfWeek = when (s.take(3)) {
        "mon" -> DayOfWeek.MONDAY; "tue" -> DayOfWeek.TUESDAY; "wed" -> DayOfWeek.WEDNESDAY
        "thu" -> DayOfWeek.THURSDAY; "fri" -> DayOfWeek.FRIDAY; "sat" -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }

    private fun monthOf(s: String): Int =
        listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(s.take(3)) + 1

    private fun futureDate(today: LocalDate, month: Int, day: Int): LocalDate? {
        val d = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
        return if (d.isBefore(today)) runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull() else d
    }

    private fun cleanTitle(s: String): String {
        var t = s.replace(Regex("""\s+"""), " ").trim()
        val connectors = Regex("""^(?:(at|on|for|from|to|by|in|and|every|-|,)\s+)+|(?:\s+(at|on|for|from|to|by|in|and|every|-|,))+$""", RegexOption.IGNORE_CASE)
        repeat(3) { t = t.replace(connectors, "").trim().trimEnd(',', '-', '.').trim() }
        return t.replaceFirstChar { it.uppercase() }
    }

    private fun guessCategory(text: String): String? {
        val rules = listOf(
            "Coding" to listOf("code", "coding", "program", "dsa", "leetcode", "debug", "develop", "kotlin", "android", "github", "project development", "hackerrank"),
            "Study" to listOf("study", "learn", "revise", "revision", "exam", "homework", "lecture", "course", "read", "python", "interview prep", "class"),
            "Exercise" to listOf("gym", "exercise", "workout", "run ", "running", "jog", "yoga", "walk", "cycling", "swim", "cardio", "push-up", "pushup"),
            "Meetings" to listOf("meeting", "call", "standup", "stand-up", "sync", "interview", "1:1", "zoom"),
            "Meals" to listOf("breakfast", "lunch", "dinner", "meal", "snack", "eat", "cook"),
            "Health" to listOf("doctor", "medicine", "meditat", "dentist", "health", "therapy", "pills"),
            "Work" to listOf("work", "office", "report", "email", "client", "presentation", "deadline"),
            "Entertainment" to listOf("movie", "netflix", "game", "gaming", "series", "music", "party"),
            "Sleep" to listOf("sleep", "nap", "bed"),
            "Personal" to listOf("family", "call mom", "call dad", "shopping", "groceries", "laundry", "clean"),
        )
        val padded = " $text "
        val name = rules.firstOrNull { (_, keys) -> keys.any { padded.contains(it) } }?.first ?: return null
        return if (categoryNames.isEmpty()) name else categoryNames.firstOrNull { it.equals(name, true) }
    }
}
