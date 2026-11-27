package com.kusm.pomo.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import com.kusm.pomo.R
import com.kusm.pomo.core.SessionType
import com.kusm.pomo.core.Tag

val Red = Color(0xFFE53935)
val Green = Color(0xFF43A047)
val Blue = Color(0xFF1E88E5)
val Ink = Color(0xFF2B2828)

val SessionType.color: Color
    get() = when (this) {
        SessionType.WORK -> Red
        SessionType.SHORT_BREAK -> Green
        SessionType.LONG_BREAK -> Blue
    }

val Tag.color: Color
    get() = when (this) {
        Tag.LONG_BREAK_ONLY -> Blue
        Tag.SHORT_BREAK_ONLY -> Green
        Tag.ONCE_A_DAY -> Color(0xFFFB8C00)
    }

fun Color.darken(amount: Float = 0.12f): Color = lerp(this, Color.Black, amount)

@Composable
fun SessionType.label(): String = stringResource(
    when (this) {
        SessionType.WORK -> R.string.session_focus
        SessionType.SHORT_BREAK -> R.string.session_short_break
        SessionType.LONG_BREAK -> R.string.session_long_break
    },
)

@Composable
fun Tag.label(): String = stringResource(
    when (this) {
        Tag.LONG_BREAK_ONLY -> R.string.tag_long_break
        Tag.SHORT_BREAK_ONLY -> R.string.tag_short_break
        Tag.ONCE_A_DAY -> R.string.tag_once_per_day
    },
)

// Neutral, slightly warm surfaces; red is the only accent outside the timer screen.
private val Light = lightColorScheme(
    primary = Red, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3E0), onPrimaryContainer = Color(0xFF5F1412),
    secondary = Color(0xFF775653), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE3E0), onSecondaryContainer = Color(0xFF5F1412),
    background = Color(0xFFF6F4F3), onBackground = Color(0xFF1D1B1B),
    surface = Color(0xFFF6F4F3), onSurface = Color(0xFF1D1B1B),
    surfaceVariant = Color(0xFFEDE8E7), onSurfaceVariant = Color(0xFF6E6867),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBF9F8),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFEDE8E7),
    outline = Color(0xFF9A9392), outlineVariant = Color(0xFFE4DFDE),
    error = Red, onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF8A80), onPrimary = Color(0xFF5F1412),
    primaryContainer = Color(0xFF7A201D), onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFE7BDB8), onSecondary = Color(0xFF442927),
    secondaryContainer = Color(0xFF5A3431), onSecondaryContainer = Color(0xFFFFDAD6),
    background = Color(0xFF141212), onBackground = Color(0xFFEDE0DE),
    surface = Color(0xFF141212), onSurface = Color(0xFFEDE0DE),
    surfaceVariant = Color(0xFF2E2A2A), onSurfaceVariant = Color(0xFFA9A2A1),
    surfaceContainerLowest = Color(0xFF1F1C1C), surfaceContainerLow = Color(0xFF1F1C1C),
    surfaceContainer = Color(0xFF232020), surfaceContainerHigh = Color(0xFF2B2727),
    surfaceContainerHighest = Color(0xFF353131),
    outline = Color(0xFF8A8382), outlineVariant = Color(0xFF3A3535),
    error = Color(0xFFFF8A80), onError = Color(0xFF5F1412),
)

@Composable
fun PomoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
