@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.jpsums.reclaim.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.MediaKind
import com.jpsums.reclaim.data.RecoveryStatus
import com.jpsums.reclaim.data.SourceCategory
import com.jpsums.reclaim.media.DuplicateCleaner
import com.jpsums.reclaim.media.PreviewQuality
import com.jpsums.reclaim.scan.ScanState
import com.jpsums.reclaim.ui.DateRange
import com.jpsums.reclaim.ui.ExportUi
import com.jpsums.reclaim.ui.GalleryData
import com.jpsums.reclaim.ui.GalleryFilter
import com.jpsums.reclaim.ui.GalleryPreset
import com.jpsums.reclaim.ui.GridEntry
import com.jpsums.reclaim.ui.MainViewModel
import com.jpsums.reclaim.ui.ResFilter
import com.jpsums.reclaim.ui.SizeFilter
import com.jpsums.reclaim.ui.SortOrder
import com.jpsums.reclaim.ui.components.MediaThumbnail
import com.jpsums.reclaim.ui.components.StatusBadge
import com.jpsums.reclaim.ui.components.formatDuration
import com.jpsums.reclaim.ui.components.formatSize
import com.jpsums.reclaim.ui.theme.RC

@Composable
fun GalleryScreen(
    preset: GalleryPreset,
    data: GalleryData,
    filter: GalleryFilter,
    selection: Set<Long>,
    columns: Int,
    fit: Boolean,
    scan: ScanState,
    export: ExportUi?,
    onBack: () -> Unit,
    onFilter: ((GalleryFilter) -> GalleryFilter) -> Unit,
    onCycleColumns: () -> Unit,
    onToggleFit: () -> Unit,
    onOpen: (Int) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRecoverToReclaim: () -> Unit,
    onRecoverToFolder: () -> Unit,
    onDismissExport: () -> Unit,
    onOpenScan: () -> Unit,
    onScanNow: () -> Unit,
    dupPlan: DuplicateCleaner.Plan,
    removing: Boolean,
    selectedPreview: () -> MainViewModel.RemovalPreview,
    onRemove: (List<MediaItem>, List<MediaItem>) -> Unit
) {
    var showSearch by remember { mutableStateOf(filter.query.isNotEmpty()) }
    var showFilters by remember { mutableStateOf(false) }
    var showDest by remember { mutableStateOf(false) }
    var showCleanup by remember { mutableStateOf(false) }
    var removePreview by remember { mutableStateOf<MainViewModel.RemovalPreview?>(null) }
    val selecting = selection.isNotEmpty()
    val gridState = rememberLazyGridState()

    Column(Modifier.fillMaxSize().background(RC.Bg)) {
        if (selecting) {
            TopBar("${selection.size} selected", onClearSelection) {
                IconButton(onClick = onSelectAll) { Icon(Icons.Filled.SelectAll, "Select all", tint = RC.Text) }
            }
        } else {
            TopBar(preset.title, onBack) {
                IconButton(onClick = { showSearch = !showSearch; if (!showSearch) onFilter { it.copy(query = "") } }) {
                    Icon(Icons.Filled.Search, "Search", tint = RC.Text)
                }
                IconButton(onClick = onToggleFit) {
                    Icon(if (fit) Icons.Filled.CropFree else Icons.Filled.FitScreen, "Thumbnail fit", tint = RC.Text)
                }
                IconButton(onClick = onCycleColumns) { Icon(Icons.Filled.GridView, "Columns: $columns", tint = RC.Text) }
                IconButton(onClick = { showFilters = true }) {
                    BadgedBox(badge = { if (filter.activeCount > 0) Badge { Text("${filter.activeCount}") } }) {
                        Icon(Icons.Filled.Tune, "Filters", tint = RC.Text)
                    }
                }
            }
        }
        if (showSearch && !selecting) {
            OutlinedTextField(
                value = filter.query, onValueChange = { q -> onFilter { it.copy(query = q) } },
                placeholder = { Text("Search file names and folders") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RC.Accent, unfocusedBorderColor = RC.Stroke, cursorColor = RC.Accent)
            )
        }
        // Kind tabs
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("All", filter.kind == null) { onFilter { it.copy(kind = null) } }
            Chip("Photos", filter.kind == MediaKind.PHOTO) { onFilter { it.copy(kind = MediaKind.PHOTO) } }
            Chip("Videos", filter.kind == MediaKind.VIDEO) { onFilter { it.copy(kind = MediaKind.VIDEO) } }
            Spacer(Modifier.width(6.dp))
            for (s in listOf(RecoveryStatus.RECYCLE_BIN, RecoveryStatus.ORIGINAL_AVAILABLE, RecoveryStatus.BACKUP_AVAILABLE, RecoveryStatus.THUMBNAIL_ONLY, RecoveryStatus.PARTIALLY_DAMAGED)) {
                Chip(s.label, s in filter.statuses) {
                    onFilter { f -> f.copy(statuses = if (s in f.statuses) f.statuses - s else f.statuses + s) }
                }
            }
        }
        if (preset == GalleryPreset.HISTORICAL) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in DateRange.entries) Chip(r.label, filter.dateRange == r) { onFilter { it.copy(dateRange = r) } }
            }
            Text(
                "Dates come from EXIF, video metadata, Android's index, file names or file-modified times — the source is shown on each item. Deletion dates are not recorded by Android.",
                color = RC.Text2, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )
        }
        if (scan.running) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenScan).background(RC.Card).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Scanning… ${scan.photos} photos · ${scan.videos} videos so far", color = RC.Accent, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(if (scan.paused) "Paused" else scan.stage, color = RC.Text2, fontSize = 11.sp, maxLines = 1)
            }
        }
        Text(
            "%,d shown · %,d total".format(data.flat.size, data.total),
            color = RC.Text2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        if (preset == GalleryPreset.DUPLICATES && !selecting && dupPlan.extraCount > 0) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                    .background(RC.Card).border(1.dp, RC.Accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("%,d extra copies · %s".format(dupPlan.extraCount, formatSize(dupPlan.bytes)), color = RC.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("${dupPlan.groups} groups. The best copy of each is kept (marked KEEP).", color = RC.Text2, fontSize = 11.sp)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { showCleanup = true }, enabled = !removing && !scan.running,
                    colors = ButtonDefaults.buttonColors(containerColor = RC.Accent, contentColor = RC.Bg)
                ) { Text(if (removing) "Working…" else "Clean up") }
            }
        }

        Box(Modifier.weight(1f)) {
            if (data.flat.isEmpty()) {
                EmptyState(data.total == 0, scan.running, onScanNow) { onFilter { GalleryFilter(kind = it.kind) } }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = if (selecting) 90.dp else 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        data.entries,
                        key = { e -> if (e is GridEntry.Header) "h:${e.key}" else "i:${(e as GridEntry.Cell).item.id}" },
                        span = { e -> if (e is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                        contentType = { e -> if (e is GridEntry.Header) 0 else 1 }
                    ) { e ->
                        when (e) {
                            is GridEntry.Header -> Row(Modifier.padding(start = 6.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                                Text(e.label, color = RC.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Spacer(Modifier.width(8.dp))
                                Text("${e.count}", color = RC.Text2, fontSize = 12.sp)
                            }
                            is GridEntry.Cell -> {
                                val item = e.item
                                val selected = item.id in selection
                                val px = when (columns) { 2 -> 540; 3 -> 360; else -> 280 }
                                MediaThumbnail(
                                    item = item, px = px, fit = fit,
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .then(if (selected) Modifier.border(2.dp, RC.Accent, RoundedCornerShape(10.dp)) else Modifier)
                                        .combinedClickable(
                                            onClick = { if (selecting) onToggleSelect(item.id) else onOpen(e.index) },
                                            onLongClick = { onToggleSelect(item.id) }
                                        )
                                ) { thumb ->
                                    Box(Modifier.fillMaxSize().padding(5.dp)) {
                                        Box(Modifier.align(Alignment.TopStart)) { StatusBadge(item.status, compact = columns >= 4) }
                                        if (selecting) {
                                            Icon(
                                                if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                                                tint = if (selected) RC.Accent else Color.White,
                                                modifier = Modifier.align(Alignment.TopEnd).size(22.dp)
                                            )
                                        }
                                        if (item.kind == MediaKind.VIDEO) {
                                            Row(
                                                Modifier.align(Alignment.BottomStart).clip(RoundedCornerShape(6.dp))
                                                    .background(RC.Bg.copy(alpha = 0.7f)).padding(horizontal = 4.dp, vertical = 1.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(Icons.Filled.PlayCircle, null, tint = Color.White, modifier = Modifier.size(13.dp))
                                                if (item.durationMs > 0) {
                                                    Spacer(Modifier.width(3.dp))
                                                    Text(formatDuration(item.durationMs), color = Color.White, fontSize = 10.sp)
                                                }
                                            }
                                        }
                                        val q = thumb?.quality
                                        if (q == PreviewQuality.PARTIAL || q == PreviewQuality.EMBEDDED) {
                                            Text(
                                                if (q == PreviewQuality.PARTIAL) "PARTIAL" else "EMBEDDED",
                                                color = RC.Bg, fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(4.dp))
                                                    .background(RC.Warning).padding(horizontal = 3.dp)
                                            )
                                        } else if (preset == GalleryPreset.DUPLICATES && item.id in dupPlan.keepers) {
                                            Text(
                                                "KEEP", color = RC.Bg, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(4.dp))
                                                    .background(RC.Accent).padding(horizontal = 4.dp)
                                            )
                                        } else if (item.duplicateCount > 0 && columns < 4) {
                                            Text(
                                                "×${item.duplicateCount + 1}", color = RC.Bg, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(4.dp))
                                                    .background(RC.Accent2).padding(horizontal = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (selecting) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(12.dp)
                        .clip(RoundedCornerShape(18.dp)).background(RC.Card).border(1.dp, RC.Stroke, RoundedCornerShape(18.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClearSelection) { Icon(Icons.Filled.Close, "Clear", tint = RC.Text) }
                    Text("${selection.size} selected", color = RC.Text, modifier = Modifier.weight(1f))
                    IconButton(onClick = { removePreview = selectedPreview() }, enabled = !removing && !scan.running) {
                        Icon(Icons.Filled.DeleteOutline, "Move to Recycle Bin", tint = RC.Error)
                    }
                    Button(onClick = { showDest = true }, colors = ButtonDefaults.buttonColors(containerColor = RC.Accent, contentColor = RC.Bg)) {
                        Text("Recover selected")
                    }
                }
            }
        }
    }

    if (showFilters) FilterSheet(filter, data.years, onFilter) { showFilters = false }
    if (showDest) DestinationDialog(
        count = selection.size,
        onReclaim = { showDest = false; onRecoverToReclaim() },
        onFolder = { showDest = false; onRecoverToFolder() },
        onDismiss = { showDest = false }
    )
    if (export != null) ExportDialog(export, onDismissExport)
    if (showCleanup) RemoveDialog(
        title = "Clean up duplicates",
        intro = "One copy of each identical group is kept — the one already in your Gallery when possible (marked KEEP). Only the extra copies are removed.",
        trashCount = dupPlan.trashable.size, untrackedCount = dupPlan.untracked.size, skipped = 0,
        onConfirm = { permanent ->
            showCleanup = false
            onRemove(dupPlan.trashable, if (permanent) dupPlan.untracked else emptyList())
        },
        onDismiss = { showCleanup = false }
    )
    removePreview?.let { p ->
        RemoveDialog(
            title = "Remove ${selection.size} selected",
            intro = "Make sure you keep at least one copy of anything you want. RECLAIM never removes anything without your approval.",
            trashCount = p.trashable.size, untrackedCount = p.untracked.size, skipped = p.skippedInBin,
            onConfirm = { permanent ->
                removePreview = null
                onRemove(p.trashable, if (permanent) p.untracked else emptyList())
            },
            onDismiss = { removePreview = null }
        )
    }
}

@Composable
private fun RemoveDialog(
    title: String,
    intro: String,
    trashCount: Int,
    untrackedCount: Int,
    skipped: Int,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var alsoPermanent by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RC.Card,
        title = { Text(title) },
        text = {
            Column {
                Text(intro, color = RC.Text2, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                if (trashCount > 0) Text(
                    "• %,d will move to Android's Recycle Bin. Android asks you to approve, and you can restore them for 30 days (RECLAIM → Recycle Bin).".format(trashCount),
                    color = RC.Text, fontSize = 13.sp
                )
                if (skipped > 0) Text("• $skipped already in the Recycle Bin — skipped.", color = RC.Text2, fontSize = 12.sp)
                if (untrackedCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { alsoPermanent = !alsoPermanent }) {
                        Checkbox(
                            checked = alsoPermanent, onCheckedChange = { alsoPermanent = it },
                            colors = CheckboxDefaults.colors(checkedColor = RC.Error)
                        )
                        Text(
                            "Also PERMANENTLY delete %,d copies in hidden folders. Android can't put these in the Recycle Bin, so this cannot be undone.".format(untrackedCount),
                            color = RC.Warning, fontSize = 12.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(alsoPermanent) }, enabled = trashCount > 0 || (untrackedCount > 0 && alsoPermanent)) {
                Text("Remove", color = RC.Error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = RC.Text2) } }
    )
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label, fontSize = 12.sp) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = RC.Card, labelColor = RC.Text2,
            selectedContainerColor = RC.Accent.copy(alpha = 0.2f), selectedLabelColor = RC.Accent
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected, borderColor = RC.Stroke, selectedBorderColor = RC.Accent.copy(alpha = 0.6f)
        )
    )
}

@Composable
private fun EmptyState(noData: Boolean, scanning: Boolean, onScan: () -> Unit, onReset: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(
            when {
                scanning -> "Looking… results appear here as soon as they are found."
                noData -> "No results yet."
                else -> "Nothing matches these filters."
            },
            color = RC.Text2
        )
        Spacer(Modifier.height(12.dp))
        if (noData && !scanning) Button(onClick = onScan, colors = ButtonDefaults.buttonColors(containerColor = RC.Accent, contentColor = RC.Bg)) { Text("Run Quick Scan") }
        if (!noData) TextButton(onClick = onReset) { Text("Reset filters", color = RC.Accent) }
    }
}

@Composable
private fun FilterSheet(
    filter: GalleryFilter,
    years: List<Int>,
    onFilter: ((GalleryFilter) -> GalleryFilter) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = RC.Bg2) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Section("Sort")
            Flow { for (s in SortOrder.entries) Chip(s.label, filter.sort == s) { onFilter { it.copy(sort = s) } } }
            Section("Date")
            Flow { for (r in DateRange.entries) Chip(r.label, filter.dateRange == r) { onFilter { it.copy(dateRange = r) } } }
            if (years.isNotEmpty()) {
                Section("Year")
                Flow {
                    Chip("Any year", filter.year == null) { onFilter { it.copy(year = null, month = null) } }
                    for (y in years) Chip("$y", filter.year == y) { onFilter { it.copy(year = y, month = null) } }
                }
                if (filter.year != null) {
                    Section("Month")
                    val names = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
                    Flow {
                        Chip("Any month", filter.month == null) { onFilter { it.copy(month = null) } }
                        names.forEachIndexed { i, n -> Chip(n, filter.month == i) { onFilter { it.copy(month = i) } } }
                    }
                }
            }
            Section("Recovery status")
            Flow {
                for (s in RecoveryStatus.entries) Chip(s.label, s in filter.statuses) {
                    onFilter { f -> f.copy(statuses = if (s in f.statuses) f.statuses - s else f.statuses + s) }
                }
            }
            Section("Source")
            Flow {
                for (s in SourceCategory.entries) Chip(s.label, s in filter.sources) {
                    onFilter { f -> f.copy(sources = if (s in f.sources) f.sources - s else f.sources + s) }
                }
            }
            Section("File size")
            Flow { for (s in SizeFilter.entries) Chip(s.label, filter.size == s) { onFilter { it.copy(size = s) } } }
            Section("Resolution")
            Flow { for (r in ResFilter.entries) Chip(r.label, filter.resolution == r) { onFilter { it.copy(resolution = r) } } }
            Section("Other")
            Flow {
                Chip("Hidden / renamed only", filter.hiddenOnly) { onFilter { it.copy(hiddenOnly = !it.hiddenOnly) } }
                Chip("Duplicates only", filter.duplicatesOnly) { onFilter { it.copy(duplicatesOnly = !it.duplicatesOnly) } }
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { onFilter { GalleryFilter(query = it.query) } }) { Text("Reset all filters", color = RC.Accent) }
        }
    }
}

@Composable
private fun Section(t: String) {
    Text(t, color = RC.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
private fun Flow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun DestinationDialog(count: Int, onReclaim: () -> Unit, onFolder: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RC.Card,
        title = { Text("Recover $count item${if (count == 1) "" else "s"}") },
        text = {
            Column {
                Text(
                    "Copies are made byte-for-byte (original metadata kept), never overwrite anything, and are checked with SHA-256 against the source. Your originals are not changed.",
                    color = RC.Text2, fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Tip: for important lost media, choose an SD card or USB drive so the phone's storage isn't written to.",
                    color = RC.Warning, fontSize = 12.sp
                )
                Spacer(Modifier.height(14.dp))
                DestRow(Icons.Filled.Usb, "Choose folder, SD card or USB drive", "Recommended for important media", onFolder)
                Spacer(Modifier.height(8.dp))
                DestRow(Icons.Filled.Folder, "RECLAIM folder", "Pictures/RECLAIM and Movies/RECLAIM — appears in Gallery", onReclaim)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = RC.Text2) } }
    )
}

@Composable
private fun DestRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RC.Bg2).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(RC.Accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = RC.Accent)
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = RC.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = RC.Text2, fontSize = 11.sp)
        }
    }
}

@Composable
fun ExportDialog(ui: ExportUi, onDismiss: () -> Unit) {
    val s = ui.summary
    AlertDialog(
        onDismissRequest = { if (s != null) onDismiss() },
        containerColor = RC.Card,
        title = { Text(if (s == null) "Recovering…" else "Recovery report") },
        text = {
            Column {
                if (s == null) {
                    val p = ui.progress
                    if (p != null && p.total > 0) {
                        LinearProgressIndicator(progress = { p.done.toFloat() / p.total }, modifier = Modifier.fillMaxWidth(), color = RC.Accent, trackColor = RC.Bg2)
                        Spacer(Modifier.height(8.dp))
                        Text("${p.done} of ${p.total}", color = RC.Text2, fontSize = 13.sp)
                        Text(p.current, color = RC.Text2, fontSize = 12.sp, maxLines = 1)
                    }
                } else {
                    Text("Recovered: ${s.succeeded}", color = RC.Text)
                    Text("Verified with SHA-256: ${s.verified}", color = RC.Accent)
                    if (s.skippedDuplicates > 0) Text("Skipped (already recovered): ${s.skippedDuplicates}", color = RC.Text2)
                    if (s.failed > 0) Text("Failed: ${s.failed}", color = RC.Error)
                    s.messages.take(6).forEach { Text("• $it", color = RC.Text2, fontSize = 12.sp) }
                    Spacer(Modifier.height(6.dp))
                    Text("Full details are in Recovery History.", color = RC.Text2, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { if (s != null) TextButton(onClick = onDismiss) { Text("Done", color = RC.Accent) } }
    )
}
