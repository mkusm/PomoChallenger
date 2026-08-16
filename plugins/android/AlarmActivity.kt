package PACKAGE_NAME

import android.animation.ValueAnimator
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

class AlarmActivity : Activity() {
  private var player: MediaPlayer? = null
  private var pulseAnimator: ValueAnimator? = null
  private val handler = Handler(Looper.getMainLooper())
  private var insistent = false
  private var skipSound = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Show over lock screen without dismissing it
    if (Build.VERSION.SDK_INT >= 27) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
    } else {
      @Suppress("DEPRECATION")
      window.addFlags(
        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
      )
    }
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    // Session type and sound are passed explicitly by AlarmService (no body-text sniffing).
    val isBreak = intent.getBooleanExtra("isBreak", false)
    val sound = intent.getStringExtra("sound") ?: if (isBreak) "ding.wav" else "ding2.wav"
    insistent = intent.getBooleanExtra("insistent", false)
    // skipSound is true when screen was unlocked at alarm time — the notification channel owns
    // the audio (looping via FLAG_INSISTENT in insistent mode), so this activity must not play.
    skipSound = intent.getBooleanExtra("skipSound", false)
    val sessionColor = Color.parseColor(if (isBreak) "#43A047" else "#E53935")
    val dp = resources.displayMetrics.density

    // ── Root layout ──────────────────────────────────────────────────────────
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      gravity = Gravity.CENTER
      setBackgroundColor(Color.parseColor("#121212"))
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
      )
      setPadding(
        (32 * dp).toInt(), (48 * dp).toInt(),
        (32 * dp).toInt(), (48 * dp).toInt()
      )
    }

    // ── Emoji icon ───────────────────────────────────────────────────────────
    root.addView(TextView(this).apply {
      text = if (isBreak) "\u2615" else "\uD83C\uDF45"
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
      gravity = Gravity.CENTER
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
      ).also { it.bottomMargin = (24 * dp).toInt() }
    })

    // ── Title ────────────────────────────────────────────────────────────────
    // Localized by JS at schedule time; English fallback if the extra is missing.
    root.addView(TextView(this).apply {
      text = intent.getStringExtra("headline")
        ?: if (isBreak) "Break over!" else "Focus session done!"
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
      setTextColor(Color.WHITE)
      typeface = Typeface.DEFAULT_BOLD
      gravity = Gravity.CENTER
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
      )
    })

    // ── Dismiss button (insistent mode only) — white pill like the Timer screen's ──
    if (insistent) {
      root.addView(TextView(this).apply {
        text = intent.getStringExtra("dismissLabel") ?: "Dismiss"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTextColor(Color.parseColor("#333333"))
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = GradientDrawable().also {
          it.cornerRadius = 50 * dp
          it.setColor(Color.WHITE)
        }
        setPadding((60 * dp).toInt(), (16 * dp).toInt(), (60 * dp).toInt(), (16 * dp).toInt())
        layoutParams = LinearLayout.LayoutParams(
          LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).also { it.topMargin = (40 * dp).toInt() }
        setOnClickListener { dismissAlarm() }
      })
    }

    setContentView(root)

    if (insistent) {
      // Escalate until the user dismisses: a ding every few seconds + repeating vibration (unless
      // the notification channel owns them), and a background pulse toward the session color.
      if (!skipSound) {
        playAlarmSound(sound, repeating = true)
        AlarmSoundModule.startRepeatingVibration(this)
      }
      pulseAnimator = ValueAnimator.ofArgb(Color.parseColor("#121212"), sessionColor).apply {
        duration = 650
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { a -> root.setBackgroundColor(a.animatedValue as Int) }
        start()
      }
      handler.postDelayed({ timeoutStop() }, AlarmSoundModule.INSISTENT_TIMEOUT_MS)
    } else if (skipSound) {
      // No sound to wait for — dismiss immediately
      dismissAlarm()
    } else {
      playAlarmSound(sound, repeating = false)
      // Fallback auto-dismiss after 5 s in case sound completion never fires
      handler.postDelayed({ if (!isFinishing) dismissAlarm() }, 5_000)
    }
  }

  // Stop every escalation mechanism; safe to call repeatedly.
  private fun stopEscalation() {
    handler.removeCallbacksAndMessages(null)
    pulseAnimator?.cancel()
    pulseAnimator = null
    AlarmSoundModule.stopVibration(this)
    player?.let { p ->
      try { p.stop() } catch (_: Exception) {}
      p.release()
    }
    player = null
  }

  // Safety timeout: stop the noise but keep the activity + notification so the user still sees
  // what happened, and let the screen sleep again.
  private fun timeoutStop() {
    stopEscalation()
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    // FSI path: this activity owns the service lifecycle, so stop it (releases the wakelock and
    // removes the silent FGS notification). On the skipSound path AlarmService runs its own
    // timeout to quiet the channel loop — leave it alone.
    if (!skipSound) {
      stopService(Intent(this, AlarmService::class.java))
    }
  }

  private fun dismissAlarm() {
    stopEscalation()
    // Cancel the alarm notification so it doesn't linger in the shade (in insistent mode this is
    // also what stops the OS channel loop on the unlocked path)
    (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
      .cancel(AlarmService.ALARM_NOTIF_ID)
    stopService(Intent(this, AlarmService::class.java))
    finish()
  }

  private fun playAlarmSound(fileName: String, repeating: Boolean) {
    try {
      val resId = resources.getIdentifier(
        fileName.substringBeforeLast('.'), "raw", packageName
      )
      if (resId == 0) return
      player = MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        setDataSource(this@AlarmActivity, Uri.parse("android.resource://$packageName/$resId"))
        prepare()
        start()
        if (!repeating) {
          setOnCompletionListener { release(); player = null; runOnUiThread { dismissAlarm() } }
        }
      }
      if (repeating) {
        // One ding every few seconds — not a continuous loop. stopEscalation() clears this
        // (shared handler) along with the safety timeout.
        val reDing = object : Runnable {
          override fun run() {
            try {
              player?.let { p -> if (!p.isPlaying) { p.seekTo(0); p.start() } }
            } catch (e: Exception) { Log.w("Pomo", "AlarmActivity re-ding failed", e) }
            handler.postDelayed(this, AlarmSoundModule.INSISTENT_REPEAT_MS)
          }
        }
        handler.postDelayed(reDing, AlarmSoundModule.INSISTENT_REPEAT_MS)
      }
    } catch (e: Exception) {
      Log.w("Pomo", "AlarmActivity sound failed", e)
      // In insistent mode vibration + pulse still escalate and the user has a Dismiss button;
      // otherwise there is nothing left to wait for.
      if (!repeating) dismissAlarm()
    }
  }

  @Deprecated("Deprecated in Java")
  override fun onBackPressed() {
    if (insistent) {
      // Back-gesture escape counts as a dismiss — never leave sound looping headless.
      dismissAlarm()
      return
    }
    @Suppress("DEPRECATION")
    super.onBackPressed()
  }

  override fun onPause() {
    super.onPause()
    // User may be leaving via home/recents — stop the physical annoyances that make no sense
    // off-screen. The re-dinging sound (FSI path) keeps going until timeout/dismiss.
    if (insistent) {
      AlarmSoundModule.stopVibration(this)
      pulseAnimator?.cancel()
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    stopEscalation()
    AlarmService.wakeLock?.let { if (it.isHeld) it.release() }
    AlarmService.wakeLock = null
  }
}
