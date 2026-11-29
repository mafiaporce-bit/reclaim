package com.jpsums.reclaim

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.ScanType
import com.jpsums.reclaim.media.Destination
import com.jpsums.reclaim.ui.MainViewModel
import com.jpsums.reclaim.ui.Screen
import com.jpsums.reclaim.ui.screens.GalleryScreen
import com.jpsums.reclaim.ui.screens.HistoryScreen
import com.jpsums.reclaim.ui.screens.HomeScreen
import com.jpsums.reclaim.ui.screens.InfoScreen
import com.jpsums.reclaim.ui.screens.PlaceholderScreen
import com.jpsums.reclaim.ui.screens.ExportDialog
import com.jpsums.reclaim.ui.screens.ScanScreen
import com.jpsums.reclaim.ui.screens.ViewerScreen
import com.jpsums.reclaim.ui.theme.ReclaimTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ReclaimTheme { ReclaimRoot(vm) } }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshPermissions()
    }
}

@Composable
private fun ReclaimRoot(vm: MainViewModel) {
    val ctx = LocalContext.current
    val stack by vm.stack.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val perm by vm.perm.collectAsStateWithLifecycle()
    val showLimits by vm.showLimits.collectAsStateWithLifecycle()
    val all by vm.allItems.collectAsStateWithLifecycle()
    val gallery by vm.gallery.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val columns by vm.columns.collectAsStateWithLifecycle()
    val fit by vm.fit.collectAsStateWithLifecycle()
    val export by vm.export.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    val dupPlan by vm.dupPlan.collectAsStateWithLifecycle()
    val removing by vm.removing.collectAsStateWithLifecycle()
    val trashRequest by vm.trashRequest.collectAsStateWithLifecycle()

    LaunchedEffect(toast) {
        toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.consumeToast() }
    }

    var pendingScan by remember { mutableStateOf<ScanType?>(null) }
    var exportTargets by remember { mutableStateOf<List<MediaItem>?>(null) }
    var restoring by remember { mutableStateOf<MediaItem?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshPermissions()
        pendingScan?.let { vm.startScan(it) }
        pendingScan = null
    }

    fun requestAndScan(type: ScanType) {
        val wanted = mutableListOf(Manifest.permission.POST_NOTIFICATIONS)
        if (!perm.allFiles) {
            wanted += Manifest.permission.READ_MEDIA_IMAGES
            wanted += Manifest.permission.READ_MEDIA_VIDEO
        }
        pendingScan = type
        permLauncher.launch(wanted.toTypedArray())
    }

    fun openAllFilesSetting() {
        try {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        } catch (e: Exception) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val targets = exportTargets
        exportTargets = null
        if (uri != null && targets != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
            }
            val name = try { DocumentsContract.getTreeDocumentId(uri).substringAfterLast(':').ifBlank { "Selected folder" } } catch (e: Exception) { "Selected folder" }
            vm.exportItems(targets, Destination.Tree(uri, name))
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val item = restoring
        restoring = null
        if (res.resultCode == Activity.RESULT_OK && item != null) vm.onRestored(item)
    }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        vm.onTrashResult(res.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(trashRequest) {
        val sender = trashRequest
        if (sender != null) {
            vm.consumeTrashRequest()
            try {
                trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (e: Exception) {
                vm.onTrashResult(false)
            }
        }
    }

    fun recoverToFolder(items: List<MediaItem>) {
        exportTargets = items
        treeLauncher.launch(null)
    }

    BackHandler(enabled = stack.size > 1) { vm.back() }

    val top = stack.last()
    // The viewer is drawn above the screen below it so the gallery keeps its scroll position.
    val base = if (top is Screen.Viewer && stack.size >= 2) stack[stack.size - 2] else top

    Box(Modifier.fillMaxSize()) {
        when (base) {
            Screen.Home -> HomeScreen(
                scan = scan, totalItems = all.size, perm = perm, showLimits = showLimits,
                onDismissLimits = vm::dismissLimits,
                onGrantAllFiles = ::openAllFilesSetting,
                onQuickScan = { requestAndScan(ScanType.QUICK) },
                onDeepScan = { requestAndScan(ScanType.DEEP) },
                onOpenScan = { vm.go(Screen.Scan) },
                onGallery = vm::openGallery,
                onHistory = { vm.go(Screen.History) },
                onInfo = { vm.go(Screen.Info) },
                onPart2 = { t, b -> vm.go(Screen.Placeholder(t, b)) }
            )
            Screen.Scan -> ScanScreen(
                s = scan, onBack = { vm.back() }, onPause = vm::pauseScan, onResume = vm::resumeScan,
                onCancel = vm::cancelScan,
                onResults = { vm.openGallery(com.jpsums.reclaim.ui.GalleryPreset.ALL) }
            )
            is Screen.Gallery -> GalleryScreen(
                preset = base.preset, data = gallery, filter = filter, selection = selection,
                columns = columns, fit = fit, scan = scan, export = if (top is Screen.Viewer) null else export,
                onBack = { vm.back() }, onFilter = { vm.updateFilter(it) },
                onCycleColumns = vm::cycleColumns, onToggleFit = vm::toggleFit,
                onOpen = vm::openViewer, onToggleSelect = vm::toggleSelect,
                onSelectAll = vm::selectAll, onClearSelection = vm::clearSelection,
                onRecoverToReclaim = { vm.exportSelected(Destination.ReclaimFolder) },
                onRecoverToFolder = {
                    val ids = selection
                    recoverToFolder(gallery.flat.filter { it.id in ids })
                },
                onDismissExport = vm::dismissExport,
                onOpenScan = { vm.go(Screen.Scan) },
                onScanNow = { requestAndScan(ScanType.QUICK) },
                dupPlan = dupPlan,
                removing = removing,
                selectedPreview = { vm.previewFor(vm.selectedItems()) },
                onRemove = { trash, permanent -> vm.startRemoval(trash, permanent) }
            )
            Screen.History -> HistoryScreen(history) { vm.back() }
            Screen.Info -> InfoScreen(perm, onBack = { vm.back() }, onGrantAllFiles = ::openAllFilesSetting, onClear = vm::clearResults)
            is Screen.Placeholder -> PlaceholderScreen(base.title, base.body) { vm.back() }
            Screen.Viewer -> {}
        }
        if (top is Screen.Viewer) {
            var askDest by remember { mutableStateOf<MediaItem?>(null) }
            ViewerScreen(
                items = vm.viewerItems, start = vm.viewerStart, onBack = { vm.back() },
                onRecover = { askDest = it },
                onRestore = { item ->
                    val sender = vm.restoreRequest(item)
                    if (sender != null) {
                        restoring = item
                        restoreLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    }
                }
            )
            askDest?.let { item ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { askDest = null },
                    containerColor = com.jpsums.reclaim.ui.theme.RC.Card,
                    title = { androidx.compose.material3.Text("Recover a copy") },
                    text = {
                        androidx.compose.material3.Text(
                            "A verified copy is saved; the original stays exactly as it is. For important media, prefer an SD card or USB drive.",
                            color = com.jpsums.reclaim.ui.theme.RC.Text2
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = { askDest = null; recoverToFolder(listOf(item)) }) {
                            androidx.compose.material3.Text("Choose folder / USB", color = com.jpsums.reclaim.ui.theme.RC.Accent)
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = { askDest = null; vm.exportItems(listOf(item), Destination.ReclaimFolder) }) {
                            androidx.compose.material3.Text("RECLAIM folder", color = com.jpsums.reclaim.ui.theme.RC.Accent2)
                        }
                    }
                )
            }
            export?.let { ExportDialog(it, vm::dismissExport) }
        }
    }
}
