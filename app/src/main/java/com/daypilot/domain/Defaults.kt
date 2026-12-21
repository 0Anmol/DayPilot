package com.daypilot.domain

import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.TemplateTaskEntity

object Defaults {
    val categories = listOf(
        CategoryEntity(name = "Study", emoji = "📚", color = 0xFF6366F1.toInt(), productive = true),
        CategoryEntity(name = "Coding", emoji = "💻", color = 0xFF0EA5E9.toInt(), productive = true),
        CategoryEntity(name = "Work", emoji = "💼", color = 0xFF8B5CF6.toInt(), productive = true),
        CategoryEntity(name = "Exercise", emoji = "🏃", color = 0xFF22C55E.toInt(), productive = true),
        CategoryEntity(name = "Personal", emoji = "🌱", color = 0xFFEC4899.toInt(), productive = true),
        CategoryEntity(name = "Health", emoji = "❤️", color = 0xFFEF4444.toInt(), productive = true),
        CategoryEntity(name = "Meals", emoji = "🍽️", color = 0xFFF59E0B.toInt(), productive = false),
        CategoryEntity(name = "Meetings", emoji = "👥", color = 0xFF14B8A6.toInt(), productive = true),
        CategoryEntity(name = "Entertainment", emoji = "🎮", color = 0xFFA855F7.toInt(), productive = false),
        CategoryEntity(name = "Sleep", emoji = "😴", color = 0xFF64748B.toInt(), productive = false),
        CategoryEntity(name = "Other", emoji = "📌", color = 0xFF94A3B8.toInt(), productive = false),
    ).mapIndexed { i, c -> c.copy(isDefault = true, sortOrder = i) }

    const val SLEEP_CATEGORY = "Sleep"

    val taskColors = listOf(
        0xFF6366F1, 0xFF8B5CF6, 0xFFEC4899, 0xFFEF4444, 0xFFF59E0B,
        0xFF22C55E, 0xFF14B8A6, 0xFF0EA5E9, 0xFF64748B,
    ).map { it.toInt() }

    val emojis = listOf(
        "📚", "💻", "💼", "🏃", "🧘", "🍽️", "☕", "💧", "🛌", "🎯", "📝", "📞", "👥", "🧠", "🎧",
        "🎮", "🎬", "🛒", "🧹", "🚗", "✈️", "💊", "❤️", "🌱", "📖", "✍️", "🎨", "🎸", "⚽", "🏋️",
        "🚶", "🌅", "🌙", "📌", "⭐", "🔥", "💡", "🧪", "📊", "🎓",
    )

    private fun t(title: String, h: Int, m: Int, dur: Int, cat: String, p: Priority = Priority.MEDIUM, fixed: Boolean = false, icon: String = "") =
        TemplateTaskEntity(templateId = 0, title = title, startMinute = h * 60 + m, durationMinutes = dur, priority = p, categoryName = cat, isFixed = fixed, icon = icon)

    /** Built-in schedule templates: name, emoji, tasks. */
    val templates: List<Triple<String, String, List<TemplateTaskEntity>>> = listOf(
        Triple("College Day", "🎓", listOf(
            t("Wake up & freshen up", 6, 30, 30, "Personal", icon = "🌅"),
            t("Breakfast", 7, 0, 30, "Meals", icon = "☕"),
            t("Classes", 8, 30, 240, "Study", Priority.HIGH, fixed = true, icon = "🎓"),
            t("Lunch", 12, 30, 45, "Meals", icon = "🍽️"),
            t("Labs / Assignments", 14, 0, 120, "Study", Priority.HIGH, icon = "🧪"),
            t("Exercise", 17, 30, 60, "Exercise", icon = "🏃"),
            t("Self study", 19, 0, 120, "Study", icon = "📚"),
            t("Dinner", 21, 0, 45, "Meals", icon = "🍽️"),
        )),
        Triple("Office Day", "💼", listOf(
            t("Morning routine", 6, 30, 45, "Personal", icon = "🌅"),
            t("Commute", 8, 30, 45, "Other", icon = "🚗"),
            t("Deep work block", 9, 30, 150, "Work", Priority.HIGH, icon = "🎯"),
            t("Lunch", 12, 30, 45, "Meals", icon = "🍽️"),
            t("Meetings", 14, 0, 90, "Meetings", fixed = true, icon = "👥"),
            t("Email & admin", 15, 30, 60, "Work", Priority.LOW, icon = "📝"),
            t("Workout", 19, 0, 60, "Exercise", icon = "🏋️"),
            t("Dinner", 20, 30, 45, "Meals", icon = "🍽️"),
        )),
        Triple("Study Day", "📚", listOf(
            t("Wake up", 6, 0, 30, "Personal", icon = "🌅"),
            t("Revision session 1", 7, 0, 120, "Study", Priority.HIGH, icon = "📖"),
            t("Breakfast", 9, 0, 30, "Meals", icon = "☕"),
            t("Revision session 2", 9, 30, 150, "Study", Priority.HIGH, icon = "📚"),
            t("Lunch & rest", 12, 0, 90, "Meals", icon = "🍽️"),
            t("Practice problems", 13, 30, 150, "Study", icon = "✍️"),
            t("Walk", 17, 0, 45, "Exercise", icon = "🚶"),
            t("Mock test", 18, 30, 120, "Study", Priority.HIGH, icon = "📝"),
        )),
        Triple("Interview Preparation Day", "🧠", listOf(
            t("Wake up", 6, 0, 30, "Personal", icon = "🌅"),
            t("Exercise", 6, 30, 60, "Exercise", icon = "🏃"),
            t("Breakfast", 7, 30, 30, "Meals", icon = "☕"),
            t("DSA Practice", 8, 0, 120, "Coding", Priority.HIGH, icon = "💻"),
            t("Project Development", 10, 0, 180, "Coding", icon = "🧪"),
            t("Lunch", 13, 0, 60, "Meals", icon = "🍽️"),
            t("Interview Preparation", 14, 0, 180, "Study", Priority.HIGH, icon = "🎯"),
            t("Evening Walk", 18, 0, 45, "Exercise", icon = "🚶"),
            t("System design reading", 20, 0, 60, "Study", icon = "📖"),
        )),
        Triple("Weekend", "🌴", listOf(
            t("Slow morning", 8, 0, 60, "Personal", icon = "☕"),
            t("Long workout", 9, 30, 90, "Exercise", icon = "🏋️"),
            t("Brunch", 11, 0, 60, "Meals", icon = "🍽️"),
            t("Chores & groceries", 13, 0, 90, "Personal", icon = "🛒"),
            t("Hobby / side project", 15, 0, 120, "Personal", icon = "🎨"),
            t("Family & friends", 18, 0, 150, "Entertainment", icon = "❤️"),
            t("Plan next week", 21, 0, 30, "Personal", Priority.HIGH, icon = "📝"),
        )),
    )

    val suggestedHabits = listOf(
        "Wake up early" to "🌅", "Drink water" to "💧", "Exercise" to "🏃", "Read books" to "📖",
        "Practice coding" to "💻", "Meditation" to "🧘", "Sleep on time" to "🛌",
    )

    val goalSuggestions = listOf(
        "Study consistently", "Get fit", "Ship side projects", "Crack interviews",
        "Sleep better", "Read more", "Less screen time", "Build habits",
    )

    val encouragements = listOf(
        "Your next step towards your goal.",
        "Small steps, big results.",
        "Focus on this one thing.",
        "You planned it — now own it.",
        "Future you will thank you.",
        "One block at a time.",
    )

    private val quotes = listOf(
        "The secret of getting ahead is getting started." to "Mark Twain",
        "Well begun is half done." to "Aristotle",
        "It always seems impossible until it's done." to "Nelson Mandela",
        "Plans are nothing; planning is everything." to "Dwight D. Eisenhower",
        "Action is the foundational key to all success." to "Pablo Picasso",
        "Do what you can, with what you have, where you are." to "Theodore Roosevelt",
        "Quality is not an act, it is a habit." to "Will Durant",
        "The way to get started is to quit talking and begin doing." to "Walt Disney",
        "Lost time is never found again." to "Benjamin Franklin",
        "You don't have to be great to start, but you have to start to be great." to "Zig Ziglar",
        "Energy and persistence conquer all things." to "Benjamin Franklin",
        "Simplicity boils down to two steps: identify the essential, eliminate the rest." to "Leo Babauta",
        "Discipline is choosing between what you want now and what you want most." to "Abraham Lincoln (attributed)",
        "Small daily improvements are the key to staggering long-term results." to "Unknown",
        "Focus on being productive instead of busy." to "Tim Ferriss",
        "A goal without a plan is just a wish." to "Antoine de Saint-Exupéry",
        "The future depends on what you do today." to "Mahatma Gandhi",
        "Arise, awake, and stop not till the goal is reached." to "Swami Vivekananda",
        "Don't watch the clock; do what it does. Keep going." to "Sam Levenson",
        "Either you run the day or the day runs you." to "Jim Rohn",
        "Done is better than perfect." to "Sheryl Sandberg",
        "You will never find time for anything. If you want time, you must make it." to "Charles Buxton",
        "Motivation gets you going, but habit keeps you going." to "Jim Ryun",
        "Every morning we are born again. What we do today matters most." to "Buddha (attributed)",
        "Success is the sum of small efforts, repeated day in and day out." to "Robert Collier",
        "Dream big. Start small. Act now." to "Robin Sharma",
        "If you spend too much time thinking about a thing, you'll never get it done." to "Bruce Lee",
        "Excellence is not a singular act but a habit." to "Aristotle (paraphrased)",
        "The best time to plant a tree was 20 years ago. The second best time is now." to "Proverb",
        "Rest when you're weary. Refresh and renew yourself." to "Ralph Marston",
        "Start where you are. Use what you have. Do what you can." to "Arthur Ashe",
    )

    fun quoteFor(epochDay: Long): Pair<String, String> = quotes[(epochDay % quotes.size).toInt().let { if (it < 0) it + quotes.size else it }]
}
