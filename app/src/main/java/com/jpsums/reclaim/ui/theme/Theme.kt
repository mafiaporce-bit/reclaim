package com.jpsums.reclaim.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.jpsums.reclaim.data.RecoveryStatus

object RC {
    val Bg = Color(0xFF080C10)
    val Bg2 = Color(0xFF111820)
    val Card = Color(0xFF172129)
    val Accent = Color(0xFF00E5A0)
    val Accent2 = Color(0xFF00BFE7)
    val Text = Color(0xFFFFFFFF)
    val Text2 = Color(0xFF8D9BA8)
    val Warning = Color(0xFFFFB547)
    val Error = Color(0xFFFF5252)
    val Stroke = Color(0x22FFFFFF)
    val Glass = Color(0x99172129)
}

fun statusColor(s: RecoveryStatus): Color = when (s) {
    RecoveryStatus.RECYCLE_BIN -> RC.Accent2
    RecoveryStatus.ORIGINAL_AVAILABLE -> RC.Accent
    RecoveryStatus.BACKUP_AVAILABLE -> Color(0xFF7C9CFF)
    RecoveryStatus.THUMBNAIL_ONLY -> RC.Warning
    RecoveryStatus.PARTIALLY_DAMAGED -> RC.Error
    RecoveryStatus.EXISTING -> RC.Text2
    RecoveryStatus.UNVERIFIED -> Color(0xFF5E6B77)
}

private val scheme = darkColorScheme(
    primary = RC.Accent,
    onPrimary = RC.Bg,
    secondary = RC.Accent2,
    onSecondary = RC.Bg,
    background = RC.Bg,
    onBackground = RC.Text,
    surface = RC.Bg2,
    onSurface = RC.Text,
    surfaceVariant = RC.Card,
    onSurfaceVariant = RC.Text2,
    surfaceContainer = RC.Bg2,
    surfaceContainerLow = RC.Bg2,
    surfaceContainerHigh = RC.Card,
    surfaceContainerHighest = RC.Card,
    error = RC.Error,
    outline = RC.Stroke,
    outlineVariant = RC.Stroke
)

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun ReclaimTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
