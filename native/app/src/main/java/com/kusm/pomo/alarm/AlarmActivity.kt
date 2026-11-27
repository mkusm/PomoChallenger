package com.kusm.pomo.alarm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kusm.pomo.Locales
import com.kusm.pomo.R
import com.kusm.pomo.engine
import com.kusm.pomo.ui.Ink
import kotlinx.coroutines.delay

/**
 * What a locked phone shows when a session ends. Display only: AlarmPlayer is already making the
 * sound, so nothing is lost if the system shows a heads-up notification instead of this.
 */
class AlarmActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Locales.wrap(newBase, newBase.engine.data.value.settings.language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val breakEnded = intent.getBooleanExtra(Notifications.EXTRA_BREAK_ENDED, false)
        val insistent = intent.getBooleanExtra(Notifications.EXTRA_INSISTENT, false)
        val challenge = engine.data.value.let { d -> d.currentChallenge?.text?.takeIf { d.timer.session.isBreak } }
        val dismiss = { engine.silenceAlarm(); finish() }

        setContent {
            val ringing by engine.ringing.collectAsStateWithLifecycle()
            BackHandler(onBack = dismiss)
            LaunchedEffect(Unit) {
                // A plain alarm is one ding; show the result briefly and get out of the way.
                if (!insistent) { delay(SINGLE_ALARM_SHOW_MS); finish() }
            }
            LaunchedEffect(ringing) {
                // Insistent alarm hit its time cap: stay up as a record, but let the screen sleep.
                if (!ringing) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            AlarmScreen(breakEnded, pulsing = insistent && ringing, challenge, dismiss)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private companion object {
        const val SINGLE_ALARM_SHOW_MS = 6_000L
    }
}

private val Night = Color(0xFF141212)

@Composable
private fun AlarmScreen(breakEnded: Boolean, pulsing: Boolean, challenge: String?, onDismiss: () -> Unit) {
    val accent = Color(Notifications.sessionColor(if (breakEnded) com.kusm.pomo.core.SessionType.SHORT_BREAK else com.kusm.pomo.core.SessionType.WORK))
    val pulse by rememberInfiniteTransition(label = "pulse").animateColor(
        Night, accent, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "pulse",
    )
    Column(
        Modifier.fillMaxSize().background(if (pulsing) pulse else Night).safeDrawingPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(if (pulsing) Color.White else accent))
        Text(
            stringResource(if (breakEnded) R.string.alarm_headline_break else R.string.alarm_headline_work),
            color = Color.White, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp),
        )
        if (challenge != null) {
            Text(
                stringResource(R.string.break_challenge).uppercase(), color = Color.White.copy(alpha = 0.6f),
                fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.padding(top = 40.dp),
            )
            Text(
                challenge, color = Color.White, fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp),
            )
        }
        Button(
            onClick = onDismiss,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
            contentPadding = PaddingValues(horizontal = 60.dp, vertical = 16.dp),
            modifier = Modifier.padding(top = 48.dp),
        ) { Text(stringResource(R.string.dismiss), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    }
}
