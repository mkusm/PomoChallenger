package PACKAGE_NAME

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.modules.core.DeviceEventManagerModule

class AlarmSoundModule(private val ctx: ReactApplicationContext) : ReactContextBaseJavaModule(ctx) {
  override fun getName() = "AlarmSound"

  init { instance = this }

  fun emitEvent(eventName: String) {
    try {
      if (!ctx.hasActiveReactInstance()) return
      ctx.getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
        ?.emit(eventName, null)
    } catch (e: Exception) { Log.w("Pomo", "emitEvent failed", e) }
  }

  private var player: MediaPlayer? = null
  private val insistentHandler = Handler(Looper.getMainLooper())

  companion object {
    private const val ALARM_REQUEST_CODE = 1001
    const val COUNTDOWN_NOTIF_ID = 9003
    // Insistent-mode escalation, shared with AlarmActivity and AlarmService: hard safety cap so a
    // phone left on a desk doesn't blare for an hour, the re-ding cadence (one ding, not a
    // continuous loop), and the repeating vibration waveform (two pulses, then a pause).
    const val INSISTENT_TIMEOUT_MS = 60_000L
    const val INSISTENT_REPEAT_MS = 5_000L
    val VIBRATION_PATTERN = longArrayOf(0, 400, 300, 400, 1200)
    @Volatile var instance: AlarmSoundModule? = null

    fun getVibrator(ctx: Context): Vibrator? =
      if (Build.VERSION.SDK_INT >= 31) {
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      }

    fun startRepeatingVibration(ctx: Context) {
      try {
        val v = getVibrator(ctx) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
          v.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, 0))
        } else {
          @Suppress("DEPRECATION")
          v.vibrate(VIBRATION_PATTERN, 0)
        }
      } catch (e: Exception) { Log.w("Pomo", "startRepeatingVibration failed", e) }
    }

    fun stopVibration(ctx: Context) {
      try { getVibrator(ctx)?.cancel() } catch (e: Exception) { Log.w("Pomo", "stopVibration failed", e) }
    }
  }

  // Play the alarm sound immediately on STREAM_ALARM. Called by AlarmService when the app is in
  // the foreground (the single sound authority — see AlarmService); JS never calls this on Android.
  @ReactMethod
  fun play(fileName: String) {
    try {
      player?.release()
      val resId = ctx.resources.getIdentifier(
        fileName.substringBeforeLast('.'), "raw", ctx.packageName
      )
      if (resId == 0) return
      player = MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        setDataSource(ctx, Uri.parse("android.resource://${ctx.packageName}/$resId"))
        prepare()
        start()
        setOnCompletionListener { release(); player = null }
      }
    } catch (e: Exception) { Log.w("Pomo", "play failed", e) }
  }

  // Insistent variant of play(): re-dings every INSISTENT_REPEAT_MS (not a continuous loop) and
  // repeats vibration until stopInsistent() or the shared hard timeout. Called by AlarmService
  // when the app is in the foreground and the insistent flag was snapshotted at schedule time;
  // JS stops it from the session-end UI.
  fun playInsistent(fileName: String) {
    try {
      stopInsistent()
      val resId = ctx.resources.getIdentifier(
        fileName.substringBeforeLast('.'), "raw", ctx.packageName
      )
      if (resId == 0) return
      player = MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        setDataSource(ctx, Uri.parse("android.resource://${ctx.packageName}/$resId"))
        prepare()
        start()
      }
      startRepeatingVibration(ctx)
      val reDing = object : Runnable {
        override fun run() {
          try {
            player?.let { p -> if (!p.isPlaying) { p.seekTo(0); p.start() } }
          } catch (e: Exception) { Log.w("Pomo", "insistent re-ding failed", e) }
          insistentHandler.postDelayed(this, INSISTENT_REPEAT_MS)
        }
      }
      insistentHandler.postDelayed(reDing, INSISTENT_REPEAT_MS)
      insistentHandler.postDelayed({ stopInsistent() }, INSISTENT_TIMEOUT_MS)
    } catch (e: Exception) { Log.w("Pomo", "playInsistent failed", e) }
  }

  // No-op when nothing is looping — safe to call defensively from every timer control.
  @ReactMethod
  fun stopInsistent() {
    try {
      insistentHandler.removeCallbacksAndMessages(null)
      stopVibration(ctx)
      player?.let { p ->
        try { p.stop() } catch (_: Exception) {}
        p.release()
      }
      player = null
    } catch (e: Exception) { Log.w("Pomo", "stopInsistent failed", e) }
  }

  // Schedule AlarmService via setAlarmClock() — uses getForegroundService() so the service
  // can start AlarmActivity even when the app is in the background (Android 10+ restriction bypass)
  @ReactMethod
  fun scheduleAlarm(
    triggerAtMs: Double, title: String, body: String, sound: String, isBreak: Boolean,
    insistent: Boolean, headline: String, dismissLabel: String,
  ) {
    try {
      val intent = Intent(ctx, AlarmService::class.java).apply {
        putExtra("title", title)
        putExtra("body", body)
        putExtra("sound", sound)
        putExtra("isBreak", isBreak)
        putExtra("insistent", insistent)
        // Localized AlarmActivity strings, snapshotted at schedule time like everything else —
        // the native side has no access to the JS language setting at fire time.
        putExtra("headline", headline)
        putExtra("dismissLabel", dismissLabel)
      }
      val pi = if (Build.VERSION.SDK_INT >= 26) {
        PendingIntent.getForegroundService(
          ctx, ALARM_REQUEST_CODE, intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
      } else {
        PendingIntent.getService(
          ctx, ALARM_REQUEST_CODE, intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
      }
      // Show intent: open the app when user taps alarm clock icon in status bar
      val showIntent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
      val showPi = PendingIntent.getActivity(
        ctx, ALARM_REQUEST_CODE + 1,
        showIntent ?: intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      )
      val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
      am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMs.toLong(), showPi), pi)
    } catch (e: Exception) { Log.w("Pomo", "scheduleAlarm failed", e) }
  }

  // Start CountdownService as a foreground service so the Handler keeps ticking
  // even when the app process is throttled in the background.
  @ReactMethod
  fun showCountdownNotification(endTimeMs: Double, totalDurationMs: Double, label: String, isBreak: Boolean) {
    try {
      val intent = Intent(ctx, CountdownService::class.java).apply {
        putExtra("endTimeMs",  endTimeMs.toLong())
        putExtra("totalMs",    totalDurationMs.toLong())
        putExtra("label",      label)
        putExtra("isBreak",    isBreak)
      }
      if (Build.VERSION.SDK_INT >= 26) {
        ctx.startForegroundService(intent)
      } else {
        ctx.startService(intent)
      }
    } catch (e: Exception) { Log.w("Pomo", "showCountdownNotification failed", e) }
  }

  @ReactMethod
  fun pauseCountdownNotification(remainingMs: Double) {
    try {
      CountdownService.instance?.pause(remainingMs.toLong())
    } catch (e: Exception) { Log.w("Pomo", "pauseCountdownNotification failed", e) }
  }

  @ReactMethod
  fun cancelCountdownNotification() {
    try {
      val svc = CountdownService.instance
      if (svc != null) {
        svc.cancel()
      } else {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(COUNTDOWN_NOTIF_ID)
      }
    } catch (e: Exception) { Log.w("Pomo", "cancelCountdownNotification failed", e) }
  }

  // Show a static "ready to start" notification when the timer is idle (not running): the shared
  // countdown layout with a full progress bar and a resume button. Stops CountdownService first
  // (no service needed — the idle notification doesn't update), then posts directly.
  @ReactMethod
  fun showIdleNotification(label: String, timeText: String, isBreak: Boolean) {
    try {
      CountdownService.instance?.cancel()
      val notif = CountdownService.buildNotification(ctx, label, timeText, 1000, isBreak, true)
      val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      nm.notify(COUNTDOWN_NOTIF_ID, notif)
    } catch (e: Exception) { Log.w("Pomo", "showIdleNotification failed", e) }
  }

  @ReactMethod
  fun cancelAlarm() {
    try {
      val intent = Intent(ctx, AlarmService::class.java)
      val pi = if (Build.VERSION.SDK_INT >= 26) {
        PendingIntent.getForegroundService(
          ctx, ALARM_REQUEST_CODE, intent,
          PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
      } else {
        PendingIntent.getService(
          ctx, ALARM_REQUEST_CODE, intent,
          PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
      }
      if (pi != null) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pi)
        pi.cancel()
      }
    } catch (e: Exception) { Log.w("Pomo", "cancelAlarm failed", e) }
  }
}
