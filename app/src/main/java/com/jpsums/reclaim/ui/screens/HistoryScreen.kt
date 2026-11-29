package com.jpsums.reclaim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpsums.reclaim.data.ExportRecord
import com.jpsums.reclaim.media.ExportManager
import com.jpsums.reclaim.ui.components.GlassCard
import com.jpsums.reclaim.ui.components.formatDate
import com.jpsums.reclaim.ui.components.formatSize
import com.jpsums.reclaim.ui.theme.RC

@Composable
fun HistoryScreen(records: List<ExportRecord>, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(RC.Bg)) {
        TopBar("Recovery History", onBack)
        if (records.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("Nothing recovered yet. Select items in the results and tap Recover.", color = RC.Text2)
            }
            return@Column
        }
        val verified = records.count { it.verified && it.message?.startsWith(ExportManager.DUP_PREFIX) != true }
        val failed = records.count { !it.success }
        Text(
            "${records.size} entries · $verified verified copies · $failed failed",
            color = RC.Text2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(records, key = { it.id }) { r ->
                GlassCard(Modifier.fillMaxWidth(), corner = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dup = r.message?.startsWith(ExportManager.DUP_PREFIX) == true
                        Icon(
                            when { !r.success -> Icons.Filled.Error; dup -> Icons.Filled.Info; else -> Icons.Filled.CheckCircle },
                            null,
                            tint = when { !r.success -> RC.Error; dup -> RC.Text2; r.verified -> RC.Accent; else -> RC.Warning }
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.sourceName, color = RC.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                            Text("${formatDate(r.timestamp)} · ${formatSize(r.sizeBytes)}", color = RC.Text2, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.padding(top = 6.dp))
                    Text("To: ${r.destination}${r.destName?.let { " → $it" } ?: ""}", color = RC.Text2, fontSize = 12.sp)
                    r.message?.let { Text(it, color = if (r.success) RC.Text2 else RC.Error, fontSize = 12.sp) }
                    r.sourceHash?.let { Text("SHA-256 ${it.take(16)}…", color = RC.Text2, fontSize = 10.sp) }
                }
            }
        }
    }
}
