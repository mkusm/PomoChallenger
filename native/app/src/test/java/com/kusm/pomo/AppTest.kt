package com.kusm.pomo

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.kusm.pomo.alarm.AlarmService
import com.kusm.pomo.alarm.Notifications
import com.kusm.pomo.core.Event
import com.kusm.pomo.core.SessionType
import com.kusm.pomo.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real app on the JVM: real Engine, real service, real Compose UI. Each test gets a fresh
 * application. Screenshots land in build/outputs/roborazzi.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h914dp-xxhdpi")
class AppTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val engine get() = ctx.engine
    private val alarms get() = shadowOf(ctx.getSystemService(AlarmManager::class.java))
    private val notifications get() = shadowOf(ctx.getSystemService(NotificationManager::class.java))
    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

    private fun fireAlarm(endAt: Long) =
        Robolectric.buildService(AlarmService::class.java, AlarmService.intent(ctx, endAt)).create().startCommand(0, 1)

    // AlarmPlayer is process-wide; do not let one test's ringing alarm leak into the next.
    @After fun quiet() = engine.silenceAlarm()

    @Test fun `starting schedules exactly one alarm and pausing removes it`() {
        engine.dispatch(Event.Start)
        val endAt = engine.data.value.timer.endAt
        assertNotNull(endAt)
        assertEquals(endAt, alarms.peekNextScheduledAlarm()?.triggerAtMs)
        assertEquals(1, alarms.scheduledAlarms.size)
        assertNotNull(notifications.getNotification(Notifications.TIMER_ID))

        engine.dispatch(Event.Pause)
        assertNull(alarms.peekNextScheduledAlarm())
    }

    @Test fun `the alarm advances the session without any ui and posts the alert`() {
        engine.dispatch(Event.Start)
        val endAt = engine.data.value.timer.endAt!!
        engine.uiVisible = false

        fireAlarm(endAt)

        val d = engine.data.value
        assertEquals(SessionType.SHORT_BREAK, d.timer.session)
        assertEquals(1, d.timer.completed)
        assertFalse(d.timer.running)
        assertNotNull("a break challenge was offered", d.currentChallenge)
        assertTrue(d.timer.challengePrompt)
        assertTrue("alarm is sounding", engine.ringing.value)
        val alert = notifications.getNotification(Notifications.ALARM_ID)
        assertNotNull(alert)
        assertNotNull("opens the lock-screen alarm", alert.fullScreenIntent)
    }

    @Test fun `with auto-start the alarm schedules the next session by itself`() {
        engine.updateSettings { it.copy(autoStart = true) }
        engine.dispatch(Event.Start)
        val first = engine.data.value.timer.endAt!!
        engine.uiVisible = false

        fireAlarm(first)

        // (The test fires the alarm early, so the 5-minute break ends before the original time.)
        val timer = engine.data.value.timer
        assertEquals(SessionType.SHORT_BREAK, timer.session)
        assertNotNull(timer.endAt)
        assertTrue(timer.endAt != first)
        assertEquals(timer.endAt, alarms.peekNextScheduledAlarm()?.triggerAtMs)
        assertEquals(1, alarms.scheduledAlarms.size)
    }

    @Test fun `a duplicate or outdated alarm is ignored`() {
        engine.dispatch(Event.Start)
        val endAt = engine.data.value.timer.endAt!!
        fireAlarm(endAt)
        val after = engine.data.value
        engine.silenceAlarm()

        fireAlarm(endAt)          // same alarm delivered twice
        fireAlarm(endAt - 5000)   // an alarm from before a seek

        assertEquals(after, engine.data.value)
        assertFalse(engine.ringing.value)
    }

    @Test fun `any control silences a ringing alarm`() {
        engine.updateSettings { it.copy(insistentAlarm = true) }
        engine.dispatch(Event.Start)
        fireAlarm(engine.data.value.timer.endAt!!)
        assertTrue(engine.ringing.value)

        engine.dispatch(Event.ChallengeDone)

        assertFalse(engine.ringing.value)
        assertNull(notifications.getNotification(Notifications.ALARM_ID))
    }

    @Test fun `state survives the process being killed`() {
        engine.dispatch(Event.Start)
        val before = engine.data.value
        assertEquals(before, Engine(ctx).data.value)
    }

    @Test fun `screens render`() {
        compose.onNodeWithText("Not now").performClick()   // the one-time full-screen-alert prompt
        compose.waitForIdle()
        shot("1-timer-idle")
        compose.onNodeWithText("Start").performClick()
        compose.waitForIdle()
        shot("2-timer-running")
        compose.onNodeWithText("Skip").performClick()
        compose.waitForIdle()
        shot("3-challenge-prompt")
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
        shot("4-short-break")

        compose.onNodeWithText("Challenges").performClick()
        compose.waitForIdle()
        shot("5-challenges")
        compose.onNodeWithText("Settings").performClick()
        compose.waitForIdle()
        shot("6-settings")

        compose.runOnUiThread { engine.updateSettings { it.copy(inlineChallenge = true) } }
        compose.onNodeWithText("Timer").performClick()
        compose.waitForIdle()
        shot("7-inline-challenge")
    }
}
