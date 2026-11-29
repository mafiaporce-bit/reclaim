package com.jpsums.reclaim.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpsums.reclaim.scan.ScanState
import com.jpsums.reclaim.ui.GalleryPreset
import com.jpsums.reclaim.ui.PermState
import com.jpsums.reclaim.ui.components.GlassCard
import com.jpsums.reclaim.ui.components.LogoMark
import com.jpsums.reclaim.ui.components.ScanOrb
import com.jpsums.reclaim.ui.theme.RC

@Composable
fun HomeScreen(
    scan: ScanState,
    totalItems: Int,
    perm: PermState,
    showLimits: Boolean,
    onDismissLimits: () -> Unit,
    onGrantAllFiles: () -> Unit,
    onQuickScan: () -> Unit,
    onDeepScan: () -> Unit,
    onOpenScan: () -> Unit,
    onGallery: (GalleryPreset) -> Unit,
    onHistory: () -> Unit,
    onInfo: () -> Unit,
    onPart2: (String, String) -> Unit
) {
    if (showLimits) LimitsDialog(onDismissLimits)

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(RC.Bg2, RC.Bg, RC.Bg)))
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoMark(38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("RECLAIM", color = RC.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                Text("Advanced Media Recovery", color = RC.Text2, fontSize = 12.sp)
            }
            Icon(
                Icons.Filled.Info, "Recovery limits", tint = RC.Text2,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onInfo).padding(8.dp)
            )
        }

        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).clickable(enabled = scan.running, onClick = onOpenScan), contentAlignment = Alignment.Center) {
            ScanOrb(
                active = scan.running && !scan.paused,
                top = if (scan.running) "${scan.photos + scan.videos}" else "$totalItems",
                bottom = when {
                    scan.running && scan.paused -> "Paused · tap to view"
                    scan.running -> "found · ${scan.stage}\ntap to view"
                    totalItems > 0 -> "items in results"
                    else -> "Ready to scan"
                }
            )
        }

        if (!perm.allFiles) {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, tint = RC.Warning)
                    Spacer(Modifier.width(10.dp))
                    Text("All files access is off", color = RC.Text, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Without it RECLAIM can only see media that Android already shows in the Gallery. " +
                        "Turn it on to find hidden, .nomedia, renamed and extension-less files. This is a normal Android setting — no root, no hacks.",
                    color = RC.Text2, fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onGrantAllFiles, colors = ButtonDefaults.buttonColors(containerColor = RC.Warning, contentColor = RC.Bg)) {
                    Text("Allow all files access")
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigAction("Quick Scan", "Gallery, trash, camera, apps", Icons.Filled.Bolt, Modifier.weight(1f), onQuickScan)
            BigAction("Deep Scan", "Every readable file, by signature", Icons.Filled.ManageSearch, Modifier.weight(1f), onDeepScan)
        }
        Spacer(Modifier.height(12.dp))

        val tiles = listOf(
            Tile("Historical Recovery", "Find media by age", Icons.Filled.Schedule) { onGallery(GalleryPreset.HISTORICAL) },
            Tile("Photo Recovery", "Photos only", Icons.Filled.Image) { onGallery(GalleryPreset.PHOTOS) },
            Tile("Video Recovery", "Videos only", Icons.Filled.Movie) { onGallery(GalleryPreset.VIDEOS) },
            Tile("Hidden Media", "Hidden, .nomedia, renamed", Icons.Filled.VisibilityOff) { onGallery(GalleryPreset.HIDDEN) },
            Tile("Recycle Bin", "Trashed items", Icons.Filled.DeleteOutline) { onGallery(GalleryPreset.TRASH) },
            Tile("Duplicates", "Identical copies", Icons.Filled.ContentCopy) { onGallery(GalleryPreset.DUPLICATES) },
            Tile("Cloud & Backups", "Google Photos, OneDrive, Smart Switch", Icons.Filled.CloudQueue) {
                onPart2("Cloud & Backups", "The guided Cloud & Backup center (Google Photos, Google Drive, OneDrive, Samsung Cloud, Smart Switch backups, USB drives and computer backup folders) arrives in Part 2.\n\nFor now, Deep Scan already reads any Smart Switch export or backup folder you have copied onto the phone, an SD card or a connected USB drive.")
            },
            Tile("Media Repair", "Damaged photos & videos", Icons.Filled.Build) {
                onPart2("Media Repair Studio", "The Media Repair Studio (video remuxing, reference-video repair, frame extraction and photo structure repair) arrives in Part 2.\n\nAlready working now: damaged files are detected during scanning, labelled \"Partially damaged\" with the exact problem, and shown with partial or embedded previews when any real image data survives.")
            },
            Tile("Recovery History", "Every export, verified", Icons.Filled.History, onHistory)
        )
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                row.forEach { t -> FeatureTile(t, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (totalItems > 0) {
            TextButton(onClick = { onGallery(GalleryPreset.ALL) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Browse all $totalItems results", color = RC.Accent)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            buildAnnotatedString {
                append("Copyright © 2026 Jim Porce Sumicad. All rights reserved. Developed by ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = RC.Text)) { append("JPSums") }
            },
            color = RC.Text2, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(18.dp))
    }
}

private class Tile(val title: String, val sub: String, val icon: ImageVector, val onClick: () -> Unit)

@Composable
private fun BigAction(title: String, sub: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(RC.Accent.copy(alpha = 0.22f), RC.Accent2.copy(alpha = 0.10f))))
            .border(1.dp, RC.Accent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Icon(icon, null, tint = RC.Accent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, color = RC.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(sub, color = RC.Text2, fontSize = 12.sp)
    }
}

@Composable
private fun FeatureTile(t: Tile, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(RC.Card)
            .border(1.dp, RC.Stroke, RoundedCornerShape(18.dp))
            .clickable(onClick = t.onClick)
            .padding(14.dp)
    ) {
        Icon(t.icon, null, tint = RC.Accent2, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Text(t.title, color = RC.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(t.sub, color = RC.Text2, fontSize = 11.sp, maxLines = 2)
    }
}

@Composable
fun LimitsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = { TextButton(onClick = onDismiss) { Text("I understand", color = RC.Accent) } },
        title = { Text("Before you start") },
        text = {
            Text(
                "RECLAIM finds every photo and video that still survives on this phone: Recycle Bin items, hidden and renamed files, " +
                    "app media folders, thumbnails, backups and damaged files.\n\n" +
                    "It cannot bring back files that were permanently erased from internal storage. Modern Android encrypts storage " +
                    "and clears deleted space, and no app can read it without root.\n\n" +
                    "Tip: installing apps or saving new files can reduce recovery chances. Recover important media to an SD card or USB drive when you can.",
                color = RC.Text2
            )
        },
        containerColor = RC.Card
    )
}
