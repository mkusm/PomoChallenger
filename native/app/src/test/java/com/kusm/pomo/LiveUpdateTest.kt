package com.kusm.pomo

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kusm.pomo.alarm.Notifications
import com.kusm.pomo.core.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LiveUpdateTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private fun timerNotification(): Notification =
        shadowOf(ctx.getSystemService(NotificationManager::class.java)).getNotification(Notifications.TIMER_ID)

    @Test fun `pausing a live update swaps the countdown for a paused card`() {
        ctx.engine.updateSettings { it.copy(liveUpdate = true) }
        ctx.engine.dispatch(Event.Start)
        timerNotification().let {
            assertTrue(it.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertEquals("Pause", it.actions.single().title)
        }

        val service = org.robolectric.Robolectric.buildService(com.kusm.pomo.alarm.TimerService::class.java).create().startCommand(0, 1).get()

        ctx.engine.dispatch(Event.Pause)

        // What the stopping service hands back to Android is the paused card, not the running one.
        shadowOf(service).lastForegroundNotification.let {
            assertEquals("Start", it.actions.single().title)
        }

        timerNotification().let {
            assertFalse("chronometer still running", it.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertEquals("Start", it.actions.single().title)
        }
    }
}
