package com.jpsums.reclaim.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.RecoveryStatus
import com.jpsums.reclaim.media.PreviewQuality
import com.jpsums.reclaim.media.Thumb
import com.jpsums.reclaim.media.ThumbnailLoader
import com.jpsums.reclaim.ui.theme.RC
import com.jpsums.reclaim.ui.theme.statusColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.verticalGradient(listOf(RC.Card, RC.Bg2.copy(alpha = 0.92f))))
            .border(1.dp, RC.Stroke, RoundedCornerShape(corner))
            .padding(16.dp),
        content = content
    )
}

@Composable
fun LogoMark(size: Dp = 40.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = s * 0.11f
        drawArc(
            brush = Brush.sweepGradient(listOf(RC.Accent2, RC.Accent, RC.Accent2)),
            startAngle = -90f, sweepAngle = 280f, useCenter = false,
            topLeft = Offset(stroke, stroke), size = Size(s - stroke * 2, s - stroke * 2),
            style = Stroke(stroke, cap = StrokeCap.Round)
        )
        drawCircle(RC.Accent2, radius = s * 0.16f)
    }
}

/** Animated circular scanning visual. Spins faster while a scan is running. */
@Composable
fun ScanOrb(active: Boolean, top: String, bottom: String, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "orb")
    val angle by t.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(if (active) 1600 else 9000, easing = LinearEasing)), label = "a"
    )
    val pulse by t.animateFloat(
        0.92f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "p"
    )
    Box(modifier.size(230.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(RC.Accent.copy(alpha = 0.10f), Color.Transparent)), radius = r)
            drawCircle(RC.Stroke, radius = r * 0.92f, style = Stroke(1.5f))
            drawCircle(RC.Stroke, radius = r * 0.70f, style = Stroke(1.5f))
            drawCircle(RC.Stroke, radius = r * 0.48f, style = Stroke(1.5f))
        }
        Canvas(Modifier.fillMaxSize().rotate(angle)) {
            val r = size.minDimension / 2
            val inset = r * 0.08f
            drawArc(
                brush = Brush.sweepGradient(listOf(Color.Transparent, RC.Accent.copy(alpha = 0.55f), RC.Accent)),
                startAngle = 0f, sweepAngle = 120f, useCenter = true,
                topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset * 2)
            )
        }
        Canvas(Modifier.fillMaxSize().rotate(-angle * 0.6f)) {
            val r = size.minDimension / 2
            val inset = r * 0.30f
            drawArc(
                color = RC.Accent2, startAngle = 0f, sweepAngle = 70f, useCenter = false,
                topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(5f, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(top, color = RC.Text, fontSize = (30 * pulse).sp, fontWeight = FontWeight.Bold)
            Text(bottom, color = RC.Text2, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun StatusBadge(status: RecoveryStatus, compact: Boolean = false) {
    val c = statusColor(status)
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(RC.Bg.copy(alpha = 0.78f))
            .border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(horizontal = if (compact) 5.dp else 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        if (!compact) {
            Spacer(Modifier.width(4.dp))
            Text(status.label, color = RC.Text, fontSize = 10.sp, maxLines = 1)
        }
    }
}

/** Real decoded thumbnail; a clear placeholder when no visual data exists. */
@Composable
fun MediaThumbnail(
    item: MediaItem,
    modifier: Modifier = Modifier,
    px: Int = 360,
    fit: Boolean = false,
    overlay: @Composable BoxScope.(Thumb?) -> Unit = {}
) {
    val ctx = LocalContext.current
    val thumb by produceState(ThumbnailLoader.cached(item, px), item.id, item.modifiedMillis, item.sizeBytes, px) {
        if (value == null) value = ThumbnailLoader.thumbnail(ctx, item, px)
    }
    Box(modifier.background(RC.Card), contentAlignment = Alignment.Center) {
        val t = thumb
        val bmp = t?.bitmap
        if (bmp != null) {
            val image = remember(bmp) { bmp.asImageBitmap() }
            Image(
                image, contentDescription = item.name,
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (t != null && t.quality == PreviewQuality.NONE) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.BrokenImage, null, tint = RC.Text2, modifier = Modifier.size(26.dp))
                Text("No preview", color = RC.Text2, fontSize = 10.sp)
            }
        }
        overlay(t)
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> String.format(Locale.US, "%.0f KB", bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

fun formatDate(ms: Long): String =
    if (ms <= 0) "Unknown date" else SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))

fun formatElapsed(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}
