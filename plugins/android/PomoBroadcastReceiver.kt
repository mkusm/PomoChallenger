package PACKAGE_NAME

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PomoBroadcastReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    when (intent.action) {
      "${context.packageName}.PAUSE_TIMER"  -> AlarmSoundModule.instance?.emitEvent("POMO_PAUSE")
      "${context.packageName}.RESUME_TIMER" -> AlarmSoundModule.instance?.emitEvent("POMO_RESUME")
      // Insistent heads-up swiped away: the OS loop stopped with the notification — stop
      // AlarmService so its safety timeout doesn't re-post the dismissed card.
      "${context.packageName}.ALARM_DISMISSED" ->
        context.stopService(Intent(context, AlarmService::class.java))
    }
  }
}
