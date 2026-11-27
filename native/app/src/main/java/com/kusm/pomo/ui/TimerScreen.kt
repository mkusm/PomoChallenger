package com.kusm.pomo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kusm.pomo.Engine
import com.kusm.pomo.R
import com.kusm.pomo.alarm.Notifications.formatClock
import com.kusm.pomo.core.Challenge
import com.kusm.pomo.core.Event
import com.kusm.pomo.core.TimerMachine
import com.kusm.pomo.data.AppData
import kotlin.math.roundToInt

private val Faint = Color.White.copy(alpha = 0.3f)
private val Soft = Color.White.copy(alpha = 0.7f)
private val Eyebrow = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)

@Composable
fun TimerScreen(data: AppData, now: Long, ringing: Boolean, engine: Engine, modifier: Modifier = Modifier) {
    val timer = data.timer
    val totalSec = (data.settings.durationMs(timer.session) / 1000).toInt()
    val remainingMs = TimerMachine.remainingMs(timer, data.settings, now)
    val elapsedSec = totalSec - ((remainingMs + 999) / 1000).toInt()

    // While the thumb is being dragged the display follows the finger, not the clock.
    var scrub by remember { mutableStateOf<Float?>(null) }
    fun scrubRemainingMs(v: Float) = (totalSec - v.roundToInt()).coerceAtLeast(1) * 1000L
    val shownMs = scrub?.let(::scrubRemainingMs) ?: remainingMs

    Column(
        modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // An insistent alarm keeps going until acknowledged; any control does that, this says so.
        AnimatedVisibility(ringing) {
            OutlinedButton(
                onClick = engine::silenceAlarm,
                border = BorderStroke(1.5.dp, Color.White),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                modifier = Modifier.padding(bottom = 28.dp),
            ) { Text(stringResource(R.string.dismiss), fontWeight = FontWeight.Bold) }
        }

        Text(timer.session.label().uppercase(), color = Color.White.copy(alpha = 0.85f), style = Eyebrow.copy(fontSize = 18.sp))
        Text(
            formatClock(shownMs),
            color = Color.White,
            fontSize = 92.sp,
            fontWeight = FontWeight.ExtraLight,
            letterSpacing = (-2).sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )

        Row(Modifier.padding(top = 12.dp, bottom = 32.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(TimerMachine.LONG_BREAK_EVERY) { i ->
                val filled = i < timer.completed % TimerMachine.LONG_BREAK_EVERY
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (filled) Color.White else Faint))
            }
        }

        val challenge = data.currentChallenge
        if (data.settings.inlineChallenge && timer.session.isBreak && challenge != null) {
            Column(
                Modifier
                    .padding(bottom = 20.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = engine::nextChallenge)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "${stringResource(R.string.challenge)} · ${challenge.group} · ${stringResource(R.string.tap_for_another)}".uppercase(),
                    color = Color.White.copy(alpha = 0.65f),
                    style = Eyebrow.copy(fontSize = 11.sp, letterSpacing = 1.sp),
                    textAlign = TextAlign.Center,
                )
                Text(
                    challenge.text, color = Color.White, fontSize = 24.sp, lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        // Runs forward (elapsed) while the clock counts down.
        Slider(
            value = scrub ?: elapsedSec.toFloat(),
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.let { engine.dispatch(Event.Seek(scrubRemainingMs(it))) }
                scrub = null
            },
            valueRange = 0f..totalSec.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White.copy(alpha = 0.9f),
                inactiveTrackColor = Faint,
            ),
            modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
        )

        Button(
            onClick = { engine.dispatch(if (timer.running) Event.Pause else Event.Start) },
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
            contentPadding = PaddingValues(horizontal = 64.dp, vertical = 18.dp),
        ) {
            Text(stringResource(if (timer.running) R.string.pause else R.string.start), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (timer.previous != null) GhostButton(stringResource(R.string.back)) { engine.dispatch(Event.Back) }
            GhostButton(stringResource(R.string.reset)) { engine.dispatch(Event.Reset) }
            GhostButton(stringResource(R.string.skip)) { engine.dispatch(Event.Skip) }
        }
    }
}

@Composable
private fun GhostButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.6f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White.copy(alpha = 0.92f)),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
    ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** The break challenge, full screen in the session colour, when a break starts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChallengeOverlay(challenge: Challenge, data: AppData, now: Long, color: Color, engine: Engine) {
    BackHandler { engine.dispatch(Event.ChallengeDone) }
    // Surface, not Box: it swallows touches so the timer underneath cannot be tapped through.
    Surface(color = color, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(horizontal = 32.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.break_challenge).uppercase(), color = Soft, style = Eyebrow.copy(fontSize = 15.sp))
            Text(
                challenge.group.uppercase(), color = Color.White.copy(alpha = 0.5f),
                style = Eyebrow.copy(letterSpacing = 1.sp), modifier = Modifier.padding(top = 8.dp),
            )
            if (challenge.tags.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    challenge.tags.forEach { tag ->
                        Text(
                            tag.label(), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    challenge.text, color = Color.White, fontSize = 46.sp, lineHeight = 56.sp,
                    fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                )
            }

            Button(
                onClick = { engine.dispatch(Event.ChallengeDone) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
                contentPadding = PaddingValues(vertical = 20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.done), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(14.dp))
            GhostButton(stringResource(R.string.try_different), engine::nextChallenge)
            Text(
                formatClock(TimerMachine.remainingMs(data.timer, data.settings, now)),
                color = Color.White.copy(alpha = 0.5f), fontSize = 16.sp,
                style = TextStyle(fontFeatureSettings = "tnum"), modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}
