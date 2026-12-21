package com.daypilot

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daypilot.domain.DayTime
import com.daypilot.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.junit.FixMethodOrder

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class UiFlowTest {
    companion object {
        init {
            // Runs before the activity rule launches MainActivity.
            val c = ApplicationProvider.getApplicationContext<DayPilotApp>().container
            runBlocking {
                c.settings.update { it.copy(onboarded = false, biometricLock = false, name = "") }
                // Start from an empty tomorrow so the first-schedule guide is shown.
                c.tasks.getDay(DayTime.today() + 1).forEach { c.tasks.delete(it, wholeSeries = true, today = DayTime.today()) }
            }
        }
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val c = ApplicationProvider.getApplicationContext<DayPilotApp>().container

    private fun waitText(t: String, substring: Boolean = false) {
        try { rule.waitUntilAtLeastOneExists(hasText(t, substring = substring), 10_000) }
        catch (e: Throwable) { rule.onRoot().printToLog("DPTREE"); throw e }
    }

    @Test fun a_onboardingThenFirstScheduleThenQuickAdd() {
        // 1. First-time setup
        rule.waitUntilAtLeastOneExists(hasText("Welcome to DayPilot"), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput("Anmol")
        rule.onNodeWithText("Step 1 of 8").assertExists()
        for (step in 2..8) {
            rule.onNodeWithText("Continue").performClick()
            rule.waitUntilAtLeastOneExists(hasText("Step $step of 8"), 5_000)
        }
        rule.onNodeWithText("Create my first schedule").performClick()

        // 2. Guided first schedule in the planner (tomorrow)
        rule.waitUntilAtLeastOneExists(hasText("Plan tomorrow"), 10_000)
        waitText("Let's create your first schedule ✨")

        // 3. Home: greeting + natural-language quick add
        rule.onNodeWithText("Home").performClick()
        waitText("Anmol", substring = true)
        rule.onNode(hasSetTextAction()).performTextInput("Study Python tomorrow at 8 AM for 2 hours")
        rule.onNodeWithContentDescription("Add task").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Added “Study Python”", substring = true), 10_000)

        val task = runBlocking { c.tasks.getDay(DayTime.today() + 1).last { it.title == "Study Python" } }
        assertEquals(8 * 60, task.startMinute)
        assertEquals(120, task.durationMinutes)
        runBlocking { c.tasks.delete(task, today = DayTime.today()) }
    }

    /** Lets a test start on the main UI regardless of whether the onboarding test ran first. */
    private fun ensureOnboarded() {
        runBlocking { c.settings.update { it.copy(onboarded = true) } }
        rule.waitUntilAtLeastOneExists(hasText("Insights"), 10_000)
    }

    @Test fun b_bottomNavigationReachesEverySection() {
        ensureOnboarded()
        rule.onNodeWithText("Planner").performClick(); rule.waitUntilAtLeastOneExists(hasText("Checklist"), 5_000)
        rule.onNodeWithText("Focus").performClick(); rule.waitUntilAtLeastOneExists(hasText("Pomodoro"), 5_000)
        rule.onNodeWithText("Insights").performClick(); rule.waitUntilAtLeastOneExists(hasText("Streaks 🔥"), 5_000)
        rule.onNodeWithText("Settings").performClick(); rule.waitUntilAtLeastOneExists(hasText("Profile"), 5_000)
    }

    @Test fun c_focusTimerStartsAndPauses() {
        ensureOnboarded()
        rule.onNodeWithText("Focus").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Ready"), 5_000)
        rule.onNodeWithContentDescription("Start").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Running"), 5_000)
        rule.onNodeWithContentDescription("Pause").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Paused"), 5_000)
        rule.onNodeWithContentDescription("Reset").performClick()
        rule.waitUntilAtLeastOneExists(hasText("Ready"), 5_000)
    }
}
