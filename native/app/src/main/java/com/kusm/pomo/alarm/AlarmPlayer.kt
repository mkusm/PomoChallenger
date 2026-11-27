package com.kusm.pomo.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.kusm.pomo.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The only thing in the app that makes noise. Every alarm — screen locked, unlocked, or app in
 * front — plays through here on the alarm stream, so there is exactly one sound per alarm and no
 * dependence on which UI the system decides to show. Main thread only.
 */
object AlarmPlayer {
    /** Insistent mode: one ding every REPEAT_MS until stopped, capped at TIMEOUT_MS. */
    const val REPEAT_MS = 5_000L
    const val TIMEOUT_MS = 60_000L
    private const val SINGLE_FALLBACK_MS = 6_000L
    private val INSISTENT_PATTERN = longArrayOf(0, 400, 300, 400, 1200)

    val ringing = MutableStateFlow(false)

    private val handler = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var onFinished: (() -> Unit)? = null

    /** [onFinished] runs when the alarm ends by itself (sound done / timeout), not on [stop]. */
    fun start(ctx: Context, breakEnded: Boolean, insistent: Boolean, onFinished: () -> Unit) {
        release()
        this.onFinished = onFinished
        ringing.value = true

        try {
            player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                ctx.resources.openRawResourceFd(if (breakEnded) R.raw.ding else R.raw.ding2).use {
                    setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
                prepare()
                if (!insistent) setOnCompletionListener { finish() }
                start()
            }
        } catch (e: Exception) {
            Log.w("Pomo", "Alarm sound failed; vibration only", e)
        }
        vibrate(ctx, insistent)

        if (insistent) {
            handler.postDelayed(object : Runnable {
                override fun run() {
                    try { player?.let { if (!it.isPlaying) { it.seekTo(0); it.start() } } } catch (e: Exception) {
                        Log.w("Pomo", "Re-ding failed", e)
                    }
                    handler.postDelayed(this, REPEAT_MS)
                }
            }, REPEAT_MS)
            handler.postDelayed(::finish, TIMEOUT_MS)
        } else {
            handler.postDelayed(::finish, SINGLE_FALLBACK_MS)
        }
    }

    fun stop() {
        onFinished = null
        release()
    }

    private fun finish() {
        val callback = onFinished
        onFinished = null
        release()
        callback?.invoke()
    }

    private fun release() {
        handler.removeCallbacksAndMessages(null)
        try { vibrator?.cancel() } catch (_: Exception) {}
        vibrator = null
        player?.let { p ->
            try { p.stop() } catch (_: Exception) {}
            p.release()
        }
        player = null
        ringing.value = false
    }

    private fun vibrate(ctx: Context, insistent: Boolean) {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
            else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
            vibrator = v ?: return
            val effect = if (insistent) VibrationEffect.createWaveform(INSISTENT_PATTERN, 0)
            else VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE)
            // Alarm-usage attributes keep the vibration alive while the app is in the background.
            @Suppress("DEPRECATION") v.vibrate(effect, attrs)
        } catch (e: Exception) {
            Log.w("Pomo", "Vibration failed", e)
        }
    }
}
