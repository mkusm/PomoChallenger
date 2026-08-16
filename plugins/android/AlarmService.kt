package PACKAGE_NAME

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat

class AlarmService : Service() {
  companion object {
    var wakeLock: PowerManager.WakeLock? = null
    private const val SVC_CHANNEL_ID   = "pomo-alarm-service"  // IMPORTANCE_LOW, silent — for startForeground
    private const val FSI_CHANNEL_ID   = "pomo-alarm-fsi"      // IMPORTANCE_HIGH, silent — FSI when device is locked
    private const val WORK_CHANNEL_ID  = "pomo-work-4"         // IMPORTANCE_MAX, with sound — heads-up when unlocked
    private const val BREAK_CHANNEL_ID = "pomo-break-4"
    // Insistent variants: same as work/break but with a vibration pattern, because FLAG_INSISTENT
    // loops the *channel* sound/vibration and existing channel settings are frozen after creation.
    private const val INSISTENT_WORK_CHANNEL_ID  = "pomo-work-5-insistent"
    private const val INSISTENT_BREAK_CHANNEL_ID = "pomo-break-5-insistent"
    private const val SVC_NOTIF_ID     = 9001
    const val ALARM_NOTIF_ID           = 9002
  }

  private val handler = Handler(Looper.getMainLooper())

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    // A new alarm supersedes any pending cleanup/timeout from a previous one.
    handler.removeCallbacksAndMessages(null)
    // Must call startForeground() before any early return on Android 8+ — a getForegroundService()
    // PendingIntent requires startForeground() within 5 s or the system throws an exception.
    if (Build.VERSION.SDK_INT >= 26) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      if (nm.getNotificationChannel(SVC_CHANNEL_ID) == null) {
        NotificationChannel(SVC_CHANNEL_ID, "Alarm Service", NotificationManager.IMPORTANCE_LOW).also {
          it.setSound(null, null)
          it.enableVibration(false)
          nm.createNotificationChannel(it)
        }
      }
    }
    val silentNotif = NotificationCompat.Builder(this, SVC_CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
      .setContentTitle("Timer ended")
      .setOngoing(true)
      .setSilent(true)
      .build()
    if (Build.VERSION.SDK_INT >= 34) {
      startForeground(SVC_NOTIF_ID, silentNotif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
      // FGS type isn't enforced before Android 14; the manifest declaration covers those versions.
      startForeground(SVC_NOTIF_ID, silentNotif)
    }

    val title = intent?.getStringExtra("title") ?: "Pomodoro"
    val body  = intent?.getStringExtra("body")  ?: ""
    // Session type is passed explicitly (see usePomodoro) — never sniffed from the body text.
    val isBreak = intent?.getBooleanExtra("isBreak", false) ?: false
    val sound = intent?.getStringExtra("sound") ?: if (isBreak) "ding.wav" else "ding2.wav"
    // Snapshotted at schedule time by JS — the JS engine may be frozen when this fires.
    val insistent = intent?.getBooleanExtra("insistent", false) ?: false
    val headline = intent?.getStringExtra("headline")
    val dismissLabel = intent?.getStringExtra("dismissLabel")

    // AlarmService is the single end-of-session sound authority on Android; JS never plays (see
    // usePomodoro). This removes the JS-vs-native double-sound race: the countdown foreground-
    // service keeps the JS timer ticking while locked, and JS can't reliably tell it's backgrounded
    // because MainActivity is showWhenLocked (the wakelock brings it "active" over the keyguard).
    // If the app is in the foreground, play the sound in-process (JS shows the break UI but stays
    // silent) and stop — no full-screen activity or notification needed while the app is open.
    if (isAppInForeground()) {
      if (insistent) {
        AlarmSoundModule.instance?.playInsistent(sound)
      } else {
        AlarmSoundModule.instance?.play(sound)
      }
      stopForeground(true)
      stopSelf()
      return START_NOT_STICKY
    }

    // Backgrounded/locked: AlarmActivity (locked) or the notification channel (unlocked) plays.
    // Acquire WakeLock with ACQUIRE_CAUSES_WAKEUP so the screen turns on
    val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
    wakeLock?.let { if (it.isHeld) it.release() }
    @Suppress("DEPRECATION")
    wakeLock = pm.newWakeLock(
      PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
      "pomo:alarmwakelock"
    ).also { it.acquire(10 * 60 * 1000L) }

    // Create remaining notification channels if needed
    if (Build.VERSION.SDK_INT >= 26) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      // Silent HIGH-importance channel for the FSI notification.
      // FSI requires high (or max) importance to fire; we silence it so only
      // AlarmActivity's MediaPlayer plays audio (avoids double sound).
      if (nm.getNotificationChannel(FSI_CHANNEL_ID) == null) {
        NotificationChannel(FSI_CHANNEL_ID, "Alarm Alert", NotificationManager.IMPORTANCE_HIGH).also {
          it.setSound(null, null)
          it.enableVibration(false)
          nm.createNotificationChannel(it)
        }
      }
    }

    // Choose notification channel based on keyguard state:
    //   Locked   → FSI_CHANNEL_ID (silent, IMPORTANCE_HIGH): FSI delivers AlarmActivity, which plays sound
    //   Unlocked → alarm channel (IMPORTANCE_MAX, USAGE_ALARM sound): shows as heads-up with sound
    // This avoids double sound when locked (notification + MediaPlayer) while ensuring sound when unlocked.
    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val isLocked = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
    // On Android 14+ the full-screen intent needs a runtime grant. If it's missing, the FSI
    // never fires and AlarmActivity never plays the sound — so only take the (silent) FSI path
    // when we can actually use it, otherwise fall back to the sounding heads-up channel.
    val canFsi = if (Build.VERSION.SDK_INT >= 34) nm.canUseFullScreenIntent() else true
    val useFsiPath = isLocked && canFsi

    // PendingIntent that opens AlarmActivity when the user taps the notification.
    // Only the FSI path expects AlarmActivity to play sound; every other path lets the
    // notification channel sound, so tell the activity to skip its own MediaPlayer.
    val activityPi = PendingIntent.getActivity(
      this, 0,
      Intent(this, AlarmActivity::class.java).apply {
        setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra("title", title)
        putExtra("body",  body)
        putExtra("isBreak", isBreak)
        putExtra("sound", sound)
        putExtra("skipSound", !useFsiPath)
        putExtra("insistent", insistent)
        putExtra("headline", headline)
        putExtra("dismissLabel", dismissLabel)
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    // Insistent + no FSI: this service re-posts the notification every INSISTENT_REPEAT_MS —
    // each post plays one channel ding + vibration pattern — until dismissal or the hard cap.
    // Posted on the insistent channel pair (created lazily below), which adds the vibration
    // pattern the frozen regular channels lack.
    val insistentHeadsUp = insistent && !useFsiPath
    val notifChannel = when {
      useFsiPath        -> FSI_CHANNEL_ID
      insistentHeadsUp  -> if (isBreak) INSISTENT_BREAK_CHANNEL_ID else INSISTENT_WORK_CHANNEL_ID
      else              -> if (isBreak) BREAK_CHANNEL_ID else WORK_CHANNEL_ID
    }
    if (insistentHeadsUp && Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(notifChannel) == null) {
      NotificationChannel(
        notifChannel,
        if (isBreak) "Break alarm (insistent)" else "Work alarm (insistent)",
        NotificationManager.IMPORTANCE_MAX
      ).also {
        val resId = resources.getIdentifier(sound.substringBeforeLast('.'), "raw", packageName)
        if (resId != 0) {
          it.setSound(
            Uri.parse("android.resource://$packageName/$resId"),
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ALARM)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build()
          )
        }
        it.enableVibration(true)
        it.vibrationPattern = AlarmSoundModule.VIBRATION_PATTERN
        it.setBypassDnd(true)
        nm.createNotificationChannel(it)
      }
    }

    val builder = NotificationCompat.Builder(this, notifChannel)
      .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
      .setContentTitle(title)
      .setContentText(body)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setContentIntent(activityPi)
      .setFullScreenIntent(activityPi, true)
      // On the FSI path the activity dismisses the notification; otherwise let the user
      // swipe it away, since nothing else will remove it.
      .setOngoing(useFsiPath)
      .setAutoCancel(!useFsiPath)
    if (insistentHeadsUp) {
      // Swiping the card away acknowledges the alarm; tell this service so it stops re-posting.
      builder.setDeleteIntent(
        PendingIntent.getBroadcast(
          this, 2,
          Intent(this, PomoBroadcastReceiver::class.java).setAction("$packageName.ALARM_DISMISSED"),
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
      )
    }
    nm.notify(ALARM_NOTIF_ID, builder.build())
    // Stop CountdownService (foreground service — nm.cancel won't remove its notification)
    CountdownService.instance?.cancel()
      ?: nm.cancel(AlarmSoundModule.COUNTDOWN_NOTIF_ID)

    // On the FSI path, AlarmActivity plays the sound and stops this service when it dismisses.
    if (!useFsiPath) {
      if (insistentHeadsUp) {
        // Release the wakelock once the screen is awake, but keep the service alive: re-post the
        // card every INSISTENT_REPEAT_MS so the channel dings again (one ding per post), until
        // the user dismisses it (deleteIntent/AlarmActivity stop this service) or the hard cap.
        // Strip the FSI from re-posts so a phone locked mid-window doesn't get surprise
        // full-screen launches every cycle.
        handler.postDelayed({ releaseWakeLock() }, 3000)
        builder.setFullScreenIntent(null, false)
        val rePost = object : Runnable {
          override fun run() {
            try {
              if (nm.activeNotifications.none { it.id == ALARM_NOTIF_ID }) {
                // Dismissed but the deleteIntent hasn't reached us — stop instead of resurrecting.
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
              }
              nm.notify(ALARM_NOTIF_ID, builder.build())
            } catch (e: Exception) { Log.w("Pomo", "insistent re-post failed", e) }
            handler.postDelayed(this, AlarmSoundModule.INSISTENT_REPEAT_MS)
          }
        }
        handler.postDelayed(rePost, AlarmSoundModule.INSISTENT_REPEAT_MS)
        handler.postDelayed({
          // Hard cap: stop re-posting (onDestroy clears the runnable); the last card stays.
          stopForeground(STOP_FOREGROUND_REMOVE)
          stopSelf()
        }, AlarmSoundModule.INSISTENT_TIMEOUT_MS)
      } else {
        // No full-screen activity will run — the notification channel plays the sound. Release the
        // wakelock and stop this foreground service shortly after the screen has woken; the alarm
        // notification (a separate id) stays in the shade.
        handler.postDelayed({
          try {
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
          } catch (e: Exception) {
            Log.w("Pomo", "AlarmService cleanup failed", e)
          }
        }, 3000)
      }
    }

    return START_NOT_STICKY
  }

  private fun releaseWakeLock() {
    wakeLock?.let { if (it.isHeld) it.release() }
    wakeLock = null
  }

  override fun onDestroy() {
    // Covers stopService() from AlarmActivity/PomoBroadcastReceiver and system kills alike:
    // drop any pending timeout so a dismissed notification can't be re-posted.
    handler.removeCallbacksAndMessages(null)
    releaseWakeLock()
    super.onDestroy()
  }

  private fun isAppInForeground(): Boolean {
    val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return am.runningAppProcesses?.any {
      it.processName == packageName &&
      it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    } ?: false
  }
}
