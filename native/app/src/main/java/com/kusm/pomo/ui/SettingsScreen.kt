package com.kusm.pomo.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kusm.pomo.BuildConfig
import com.kusm.pomo.Engine
import com.kusm.pomo.R
import com.kusm.pomo.alarm.Notifications
import com.kusm.pomo.core.Settings
import com.kusm.pomo.data.AppData

@Composable
fun SettingsScreen(data: AppData, engine: Engine, modifier: Modifier = Modifier) {
    val s = data.settings
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf<String?>(null) }

    // Permissions can change while we are away in system settings; re-read on every return.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumes++; onPauseOrDispose {} }
    val notificationsOk = remember(resumes) { canPostNotifications(ctx) }
    val fullScreenOk = remember(resumes) { canUseFullScreenIntent(ctx) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Denied twice, Android stops showing the dialog; the app's notification settings still work.
        if (!granted) ctx.startActivity(
            Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, ctx.packageName),
        )
        resumes++
    }

    Column(modifier.imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(
            stringResource(R.string.settings), fontSize = 26.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(bottom = 20.dp),
        )

        val liveOk = remember(resumes, s.liveUpdate) { !s.liveUpdate || Notifications.canPostLiveUpdates(ctx) }
        if (!notificationsOk || !fullScreenOk || !liveOk) Section(stringResource(R.string.permissions)) {
            if (!liveOk) {
                ActionRow(
                    stringResource(R.string.live_update_perm_title), stringResource(R.string.live_update_perm_body), stringResource(R.string.allow),
                ) {
                    try {
                        ctx.startActivity(
                            Intent(SystemSettings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, ctx.packageName),
                        )
                    } catch (_: Exception) {
                        ctx.startActivity(
                            Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, ctx.packageName),
                        )
                    }
                }
                if (!notificationsOk || !fullScreenOk) Divider()
            }
            if (!notificationsOk) ActionRow(
                stringResource(R.string.notif_perm_title), stringResource(R.string.notif_perm_body), stringResource(R.string.allow),
            ) { requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
            if (!notificationsOk && !fullScreenOk) Divider()
            if (!fullScreenOk) ActionRow(
                stringResource(R.string.fsi_title), stringResource(R.string.fsi_body), stringResource(R.string.allow),
            ) { openFullScreenIntentSettings(ctx) }
        }

        Section(stringResource(R.string.timer_durations)) {
            DurationRow(stringResource(R.string.work), stringResource(R.string.work_desc), s.workDuration) { v ->
                engine.updateSettings { it.copy(workDuration = v) }
            }
            Divider()
            DurationRow(stringResource(R.string.session_short_break), stringResource(R.string.short_break_desc), s.shortBreakDuration) { v ->
                engine.updateSettings { it.copy(shortBreakDuration = v) }
            }
            Divider()
            DurationRow(stringResource(R.string.session_long_break), stringResource(R.string.long_break_desc), s.longBreakDuration) { v ->
                engine.updateSettings { it.copy(longBreakDuration = v) }
            }
        }

        Section(stringResource(R.string.behaviour)) {
            SwitchRow(stringResource(R.string.auto_start), stringResource(R.string.auto_start_desc), s.autoStart) { v ->
                engine.updateSettings { it.copy(autoStart = v) }
            }
            Divider()
            SwitchRow(stringResource(R.string.persistent_notif), stringResource(R.string.persistent_notif_desc), s.persistentNotification) { v ->
                engine.updateSettings { it.copy(persistentNotification = v) }
            }
            if (Build.VERSION.SDK_INT >= 36) {
                Divider()
                SwitchRow(stringResource(R.string.live_update), stringResource(R.string.live_update_desc), s.liveUpdate) { v ->
                    engine.updateSettings { it.copy(liveUpdate = v) }
                }
            }
            Divider()
            SwitchRow(stringResource(R.string.insistent_alarm), stringResource(R.string.insistent_alarm_desc), s.insistentAlarm) { v ->
                engine.updateSettings { it.copy(insistentAlarm = v) }
            }
            Divider()
            SwitchRow(stringResource(R.string.inline_challenge), stringResource(R.string.inline_challenge_desc), s.inlineChallenge) { v ->
                engine.updateSettings { it.copy(inlineChallenge = v) }
            }
            Divider()
            SwitchRow(stringResource(R.string.diverse_challenges), stringResource(R.string.diverse_challenges_desc), s.diverseGroups) { v ->
                engine.updateSettings { it.copy(diverseGroups = v) }
            }
        }

        Section(stringResource(R.string.language)) {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("en" to "English", "pl" to "Polski").forEach { (code, name) ->
                    val active = s.language == code
                    val shape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier.weight(1f).clip(shape)
                            .background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.5.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
                            .clickable { engine.updateSettings { it.copy(language = code) } }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        WideButton(stringResource(R.string.reset_defaults)) {
            // Durations and toggles only; the language is not something you reset by accident.
            engine.updateSettings { Settings(language = it.language) }
        }
        WideButton(stringResource(R.string.clear_history)) { confirm = "history" }
        WideButton(stringResource(R.string.clear_all_data), destructive = true) { confirm = "all" }
        Text(
            "v${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }

    when (confirm) {
        "history" -> ConfirmDialog(
            stringResource(R.string.clear_history_title), stringResource(R.string.clear_history_desc),
            stringResource(R.string.clear), onDismiss = { confirm = null },
        ) { engine.clearHistory(); confirm = null }

        "all" -> ConfirmDialog(
            stringResource(R.string.factory_reset_title), stringResource(R.string.factory_reset_desc),
            stringResource(R.string.reset), onDismiss = { confirm = null },
        ) { engine.factoryReset(); confirm = null }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
    ) {
        Column {
            Text(
                title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
            )
            content()
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

@Composable
private fun Labels(label: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Text(description, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun SwitchRow(label: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Labels(label, description, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ActionRow(label: String, description: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Labels(label, description, Modifier.weight(1f).padding(end = 8.dp))
        TextButton(onClick = onClick) { Text(action, fontWeight = FontWeight.Bold) }
    }
}

/** Minutes: step with −/+ or type a number. Saves as soon as the value is valid — no "commit on blur". */
@Composable
private fun DurationRow(label: String, description: String, value: Int, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    val range = Settings.MIN_MINUTES..Settings.MAX_MINUTES
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Labels(label, description, Modifier.weight(1f).padding(end = 8.dp))
        Stepper("−", enabled = value > range.first) { onChange(value - 1) }
        BasicTextField(
            value = text,
            onValueChange = { raw ->
                text = raw.filter(Char::isDigit).take(3)
                text.toIntOrNull()?.takeIf { it >= range.first }?.let { onChange(it.coerceAtMost(range.last)) }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .width(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                .padding(vertical = 7.dp)
                // Leaving the field half-typed (empty, "0") snaps back to the saved value.
                .onFocusChanged { if (!it.isFocused) text = value.toString() },
        )
        Stepper("+", enabled = value < range.last) { onChange(value + 1) }
        Text(stringResource(R.string.minutes), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Stepper(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 4.dp).size(36.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            symbol, fontSize = 22.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

@Composable
private fun WideButton(text: String, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, if (destructive) color.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
    ) { Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp)) }
}
