package com.jpsums.reclaim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpsums.reclaim.ui.PermState
import com.jpsums.reclaim.ui.components.GlassCard
import com.jpsums.reclaim.ui.theme.RC

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(RC.Bg).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = RC.Text) }
        Text(
            title, color = RC.Text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        actions()
    }
}

@Composable
fun PlaceholderScreen(title: String, body: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(RC.Bg)) {
        TopBar(title, onBack)
        GlassCard(Modifier.padding(18.dp).fillMaxWidth()) {
            Text("Coming in Part 2", color = RC.Accent, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(body, color = RC.Text2, fontSize = 14.sp)
        }
    }
}

@Composable
fun InfoScreen(perm: PermState, onBack: () -> Unit, onGrantAllFiles: () -> Unit, onClear: () -> Unit) {
    Column(Modifier.fillMaxSize().background(RC.Bg)) {
        TopBar("Recovery limits & privacy", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("What RECLAIM can find", color = RC.Accent, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "• Items in Android's Recycle Bin (restorable with your approval)\n" +
                        "• Media in hidden folders and folders containing .nomedia\n" +
                        "• Photos and videos with the wrong extension or no extension\n" +
                        "• WhatsApp, Telegram and other app media in shared storage\n" +
                        "• Cached thumbnails, backup folders, SD cards and USB drives\n" +
                        "• Damaged files, shown with partial or embedded previews when real data survives",
                    color = RC.Text2, fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Text("What no Android app can do", color = RC.Warning, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Modern Android encrypts internal storage, isolates each app, and the flash storage clears deleted space. " +
                        "A standard app cannot guarantee recovery of permanently erased internal-storage files, cannot read raw storage blocks, " +
                        "and cannot open other apps' private folders (Android/data, Android/obb). Even with all files access, Android blocks these.\n\n" +
                        "Recovering media from years ago is possible only where a copy, backup or thumbnail survives. RECLAIM never shows fake files, " +
                        "fabricated thumbnails or recovery percentages.",
                    color = RC.Text2, fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Protect your chances", color = RC.Accent2, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Installing apps and writing new files can overwrite data that might still survive. Recover important media to an SD card or USB drive when possible.",
                    color = RC.Text2, fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Privacy", color = RC.Accent, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "RECLAIM has no internet permission. Nothing is uploaded, no analytics are collected, and no passwords are ever requested. " +
                        "It never deletes, roots or modifies your system. Your original files are never changed.",
                    color = RC.Text2, fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Permissions", color = RC.Text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text("All files access: ${if (perm.allFiles) "granted" else "not granted"}", color = if (perm.allFiles) RC.Accent else RC.Warning, fontSize = 13.sp)
                Text("Photos & videos: ${if (perm.media || perm.allFiles) "granted" else "not granted"}", color = if (perm.media || perm.allFiles) RC.Accent else RC.Warning, fontSize = 13.sp)
                if (!perm.allFiles) {
                    androidx.compose.material3.TextButton(onClick = onGrantAllFiles) { Text("Open setting", color = RC.Accent) }
                }
            }
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.OutlinedButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
                Text("Clear scan results (files are not touched)", color = RC.Text2)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
