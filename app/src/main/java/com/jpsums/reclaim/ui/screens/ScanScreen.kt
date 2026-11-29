package com.jpsums.reclaim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpsums.reclaim.scan.ScanState
import com.jpsums.reclaim.ui.components.GlassCard
import com.jpsums.reclaim.ui.components.ScanOrb
import com.jpsums.reclaim.ui.components.formatElapsed
import com.jpsums.reclaim.ui.theme.RC
import kotlinx.coroutines.delay

@Composable
fun ScanScreen(
    s: ScanState,
    onBack: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onResults: () -> Unit
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.running) {
        while (s.running) { now = System.currentTimeMillis(); delay(1000) }
        now = System.currentTimeMillis()
    }
    val elapsed = (if (s.running) now else s.endedAt.takeIf { it > 0 } ?: now) - s.startedAt

    Column(Modifier.fillMaxSize().background(RC.Bg)) {
        TopBar(s.type?.label ?: "Scan", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ScanOrb(
                    active = s.running && !s.paused,
                    top = "${s.photos + s.videos}",
                    bottom = if (s.running) (if (s.paused) "paused" else "media found") else s.stage
                )
            }
            Text(s.stage.ifBlank { "Idle" }, color = RC.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (s.currentSource.isNotBlank()) Text(s.currentSource, color = RC.Text2, fontSize = 13.sp, maxLines = 1)
            Spacer(Modifier.height(10.dp))
            val p = s.progress
            if (s.running) {
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = RC.Accent, trackColor = RC.Card)
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = RC.Accent, trackColor = RC.Card)
                Text(
                    if (p != null) "${(p * 100).toInt()}% of this stage" else "Progress can't be measured while folders are being walked",
                    color = RC.Text2, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)
                )
            }
            s.throttle?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = RC.Warning, fontSize = 12.sp)
            }
            s.error?.let {
                Spacer(Modifier.height(8.dp))
                Text("Error: $it", color = RC.Error, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Stat("Duration", formatElapsed(elapsed))
                Stat("Files examined", "%,d".format(s.filesExamined))
                Stat("Photos discovered", "%,d".format(s.photos))
                Stat("Videos discovered", "%,d".format(s.videos))
                Stat("In Recycle Bin", "%,d".format(s.trashed))
                Stat("Hidden / .nomedia", "%,d".format(s.hidden))
                Stat("Thumbnails only", "%,d".format(s.thumbnails))
                Stat("Damaged files", "%,d".format(s.damaged), if (s.damaged > 0) RC.Error else RC.Text)
                Stat("Backup copies", "%,d".format(s.backups))
            }
            if (s.warnings.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("Notes", color = RC.Warning, fontWeight = FontWeight.SemiBold)
                    s.warnings.forEach { Text("• $it", color = RC.Text2, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (s.running) {
                OutlinedButton(onClick = if (s.paused) onResume else onPause, modifier = Modifier.weight(1f)) {
                    Icon(if (s.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null, tint = RC.Text)
                    Spacer(Modifier.width(6.dp))
                    Text(if (s.paused) "Resume" else "Pause", color = RC.Text)
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Close, null, tint = RC.Error)
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel", color = RC.Error)
                }
            }
            Button(
                onClick = onResults, modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = RC.Accent, contentColor = RC.Bg)
            ) {
                Icon(Icons.Filled.PhotoLibrary, null)
                Spacer(Modifier.width(6.dp))
                Text("Results")
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, color: androidx.compose.ui.graphics.Color = RC.Text) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = RC.Text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
