package com.kusm.pomo.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kusm.pomo.core.Event
import com.kusm.pomo.engine

/** Buttons on our notifications. Works with the app closed: the Engine loads state on demand. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            START -> ctx.engine.dispatch(Event.Start)
            PAUSE -> ctx.engine.dispatch(Event.Pause)
            DISMISS -> ctx.engine.silenceAlarm()
        }
    }

    companion object {
        const val START = "com.kusm.pomo.action.START"
        const val PAUSE = "com.kusm.pomo.action.PAUSE"
        const val DISMISS = "com.kusm.pomo.action.DISMISS"
    }
}

/**
 * Reboot, app update, clock change. Alarms do not survive a reboot or an update, and creating
 * the process already re-armed a still-pending one (Engine.onProcessStart); what is left is a
 * session that ended while we were away.
 */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = ctx.engine.catchUp()
}
