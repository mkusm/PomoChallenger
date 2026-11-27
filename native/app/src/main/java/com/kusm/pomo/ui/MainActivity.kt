package com.kusm.pomo.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kusm.pomo.Engine
import com.kusm.pomo.Locales
import com.kusm.pomo.R
import com.kusm.pomo.alarm.Notifications
import com.kusm.pomo.engine
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var attachedLanguage = "en"

    override fun attachBaseContext(newBase: Context) {
        attachedLanguage = newBase.engine.data.value.settings.language
        super.attachBaseContext(Locales.wrap(newBase, attachedLanguage))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        acknowledgeAlarm(intent)
        setContent {
            PomoTheme {
                PomoRoot(engine, attachedLanguage, onLanguageChanged = ::recreate)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        acknowledgeAlarm(intent)
    }

    /** Arriving by tapping the alarm notification counts as dismissing it. */
    private fun acknowledgeAlarm(intent: Intent?) {
        if (intent?.getBooleanExtra(Notifications.EXTRA_DISMISS_ALARM, false) == true) {
            intent.removeExtra(Notifications.EXTRA_DISMISS_ALARM)
            engine.silenceAlarm()
        }
    }

    override fun onStart() {
        super.onStart()
        engine.uiVisible = true
        engine.catchUp()
        // The app is on screen now, so a leftover "session done" card has nothing more to say.
        if (!engine.ringing.value) Notifications.cancelAlarm(this)
    }

    override fun onStop() {
        engine.uiVisible = false
        super.onStop()
    }
}

fun canUseFullScreenIntent(ctx: Context): Boolean =
    Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

fun openFullScreenIntentSettings(ctx: Context) {
    if (Build.VERSION.SDK_INT < 34) return
    try {
        ctx.startActivity(
            Intent(SystemSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")),
        )
    } catch (_: Exception) {
        ctx.startActivity(
            Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, ctx.packageName),
        )
    }
}

fun canPostNotifications(ctx: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private enum class Tab { TIMER, CHALLENGES, SETTINGS }

@Composable
private fun PomoRoot(engine: Engine, attachedLanguage: String, onLanguageChanged: () -> Unit) {
    val data by engine.data.collectAsStateWithLifecycle()
    val ringing by engine.ringing.collectAsStateWithLifecycle()
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = Tab.entries[tabIndex]

    // Strings come from a context fixed at creation; a language change needs a fresh activity.
    LaunchedEffect(data.settings.language) {
        if (data.settings.language != attachedLanguage) onLanguageChanged()
    }

    // The clock the UI renders from. Only ticks while a session runs and the app is on screen.
    val endAt = data.timer.endAt
    val lifecycleOwner = LocalLifecycleOwner.current
    val now by produceState(System.currentTimeMillis(), endAt, lifecycleOwner) {
        value = System.currentTimeMillis()
        if (endAt != null) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    value = System.currentTimeMillis()
                    engine.catchUp()
                    delay(200)
                }
            }
        }
    }

    val sessionColor by animateColorAsState(data.timer.session.color, tween(500), label = "session")
    val challenge = data.currentChallenge
    val prompting = data.timer.challengePrompt && challenge != null && data.timer.session.isBreak
    val onColor = tab == Tab.TIMER || prompting

    val dark = isSystemInDarkTheme()
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !onColor && !dark
            isAppearanceLightNavigationBars = !onColor && !dark
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = if (tab == Tab.TIMER) sessionColor else MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(
                    containerColor = if (tab == Tab.TIMER) sessionColor.darken() else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Tab.entries.forEach { item ->
                        val label = stringResource(
                            when (item) {
                                Tab.TIMER -> R.string.tab_timer
                                Tab.CHALLENGES -> R.string.tab_challenges
                                Tab.SETTINGS -> R.string.tab_settings
                            },
                        )
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tabIndex = item.ordinal },
                            label = { Text(label) },
                            icon = {
                                when (item) {
                                    Tab.TIMER -> Icon(painterResource(R.drawable.ic_timer), null)
                                    Tab.CHALLENGES -> Icon(painterResource(R.drawable.ic_challenges), null)
                                    Tab.SETTINGS -> Icon(Icons.Filled.Settings, null)
                                }
                            },
                            colors = if (tab == Tab.TIMER) NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White, selectedTextColor = Color.White,
                                indicatorColor = Color.White.copy(alpha = 0.22f),
                                unselectedIconColor = Color.White.copy(alpha = 0.65f),
                                unselectedTextColor = Color.White.copy(alpha = 0.65f),
                            ) else NavigationBarItemDefaults.colors(),
                        )
                    }
                }
            },
        ) { padding ->
            val screen = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
            when (tab) {
                Tab.TIMER -> TimerScreen(data, now, ringing, engine, screen)
                Tab.CHALLENGES -> ChallengesScreen(data, engine, screen)
                Tab.SETTINGS -> SettingsScreen(data, engine, screen)
            }
        }

        AnimatedVisibility(prompting, enter = fadeIn(), exit = fadeOut()) {
            // Keep the last challenge on screen while the overlay fades out.
            val shown = remember { mutableStateOf(challenge) }
            if (challenge != null) shown.value = challenge
            shown.value?.let { ChallengeOverlay(it, data, now, sessionColor, engine) }
        }
    }

    PermissionPrompts(engine)
}

/** Ask once for notifications, and once (Android 14+) for showing the alarm over the lock screen. */
@Composable
private fun PermissionPrompts(engine: Engine) {
    val ctx = LocalContext.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (!canPostNotifications(ctx)) request.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    var askFullScreen by remember {
        mutableStateOf(!canUseFullScreenIntent(ctx) && !engine.store.flag("asked_full_screen"))
    }
    if (askFullScreen) {
        val close = { engine.store.setFlag("asked_full_screen"); askFullScreen = false }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.fsi_title)) },
            text = { Text(stringResource(R.string.fsi_body)) },
            confirmButton = {
                TextButton(onClick = { close(); openFullScreenIntentSettings(ctx) }) { Text(stringResource(R.string.open_settings)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.not_now)) } },
        )
    }
}
