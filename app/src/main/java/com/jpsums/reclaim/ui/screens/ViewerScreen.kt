package com.jpsums.reclaim.ui.screens

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.jpsums.reclaim.data.MediaItem
import com.jpsums.reclaim.data.MediaKind
import com.jpsums.reclaim.data.RecoveryStatus
import com.jpsums.reclaim.media.PreviewQuality
import com.jpsums.reclaim.media.Thumb
import com.jpsums.reclaim.media.ThumbnailLoader
import com.jpsums.reclaim.ui.components.MediaThumbnail
import com.jpsums.reclaim.ui.components.StatusBadge
import com.jpsums.reclaim.ui.components.formatDate
import com.jpsums.reclaim.ui.components.formatDuration
import com.jpsums.reclaim.ui.components.formatSize
import com.jpsums.reclaim.ui.theme.RC
import com.jpsums.reclaim.ui.theme.statusColor
import java.io.File
import androidx.media3.common.MediaItem as ExoMediaItem

@Composable
fun ViewerScreen(
    items: List<MediaItem>,
    start: Int,
    onBack: () -> Unit,
    onRecover: (MediaItem) -> Unit,
    onRestore: (MediaItem) -> Unit
) {
    val pager = rememberPagerState(initialPage = start) { items.size }
    var zoomed by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager, userScrollEnabled = !zoomed, beyondViewportPageCount = 1,
            key = { items[it].id }, modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            if (item.kind == MediaKind.PHOTO) {
                ZoomableImage(item, onZoomChange = { if (page == pager.currentPage) zoomed = it })
            } else {
                VideoPage(item, active = page == pager.currentPage)
            }
        }

        val current = items.getOrNull(pager.currentPage)
        // Top bar
        Row(
            Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(current?.name ?: "", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                Text("${pager.currentPage + 1} of ${items.size}", color = RC.Text2, fontSize = 11.sp)
            }
            IconButton(onClick = { showInfo = !showInfo }) { Icon(Icons.Filled.Info, "Details", tint = if (showInfo) RC.Accent else Color.White) }
        }

        // Bottom panel
        if (current != null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f)).navigationBarsPadding().padding(12.dp)
            ) {
                if (showInfo) {
                    Column(Modifier.height(260.dp).verticalScroll(rememberScrollState())) { Details(current) }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(current.status)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            listOfNotNull(
                                if (current.width > 0) "${current.width}×${current.height}" else null,
                                formatSize(current.sizeBytes),
                                if (current.durationMs > 0) formatDuration(current.durationMs) else null
                            ).joinToString(" · "),
                            color = RC.Text2, fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (current.status == RecoveryStatus.RECYCLE_BIN && current.contentUri != null) {
                        OutlinedButton(onClick = { onRestore(current) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.RestoreFromTrash, null, tint = RC.Accent2)
                            Spacer(Modifier.width(6.dp))
                            Text("Restore", color = RC.Accent2)
                        }
                    }
                    Button(
                        onClick = { onRecover(current) }, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = RC.Accent, contentColor = RC.Bg)
                    ) {
                        Icon(Icons.Filled.SaveAlt, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Recover a copy")
                    }
                }
            }
        }
    }
}

@Composable
private fun Details(item: MediaItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusBadge(item.status)
        Spacer(Modifier.width(8.dp))
        Text(item.status.description, color = statusColor(item.status), fontSize = 12.sp)
    }
    Spacer(Modifier.height(6.dp))
    D("Format", item.format + if (item.extensionMismatch) "  (extension doesn't match the file's bytes)" else "")
    D("Resolution", if (item.width > 0) "${item.width} × ${item.height}" else "Unknown")
    D("File size", formatSize(item.sizeBytes))
    if (item.kind == MediaKind.VIDEO) D("Duration", if (item.durationMs > 0) formatDuration(item.durationMs) else "Unknown")
    D("Date", formatDate(item.dateMillis))
    D("Date source", item.dateSource.label + if (item.dateSource.uncertain) "  ⚠ uncertain" else "")
    D("Source", item.source.label)
    if (item.hiddenLocation) D("Location", "Hidden folder or .nomedia — not shown in the Gallery")
    if (item.duplicateCount > 0) D("Duplicates", "${item.duplicateCount} identical cop${if (item.duplicateCount == 1) "y" else "ies"} found (SHA-256)")
    D("Path", item.path)
    item.note?.let { D("Notes", it) }
    if (!item.enriched) D("Validation", "Not validated yet — the scan is still checking this file.")
}

@Composable
private fun D(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(label, color = RC.Text2, fontSize = 12.sp, modifier = Modifier.width(96.dp))
        Text(value, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun ZoomableImage(item: MediaItem, onZoomChange: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val full by produceState<Thumb?>(null, item.id) { value = ThumbnailLoader.fullImage(ctx, item) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val t = full
        val bmp = t?.bitmap
        when {
            t == null -> {
                // show the grid thumbnail while the larger image decodes
                MediaThumbnail(item, Modifier.fillMaxSize(), px = 540, fit = true)
                CircularProgressIndicator(color = RC.Accent, modifier = Modifier.size(28.dp))
            }
            bmp != null -> {
                val image = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    image, item.name, contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(item.id) {
                            detectTapGestures(onDoubleTap = {
                                if (scale > 1f) { scale = 1f; offset = Offset.Zero; onZoomChange(false) }
                                else { scale = 2.5f; onZoomChange(true) }
                            })
                        }
                        .pointerInput(item.id) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val multi = event.changes.size > 1
                                    if (multi || scale > 1f) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        scale = (scale * zoom).coerceIn(1f, 6f)
                                        val maxX = size.width * (scale - 1) / 2
                                        val maxY = size.height * (scale - 1) / 2
                                        offset = if (scale <= 1f) Offset.Zero else Offset(
                                            (offset.x + pan.x * scale).coerceIn(-maxX, maxX),
                                            (offset.y + pan.y * scale).coerceIn(-maxY, maxY)
                                        )
                                        onZoomChange(scale > 1f)
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale; scaleY = scale
                            translationX = offset.x; translationY = offset.y
                        }
                )
                val q = t?.quality
                if (q != null && q != PreviewQuality.FULL) QualityBanner(q, Modifier.align(Alignment.Center))
            }
            else -> Unavailable()
        }
    }
}

@Composable
private fun QualityBanner(q: PreviewQuality, modifier: Modifier) {
    val label = q.label ?: return
    Box(modifier.fillMaxSize().padding(top = 90.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            label, color = RC.Bg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(RC.Warning).padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun Unavailable() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.BrokenImage, null, tint = RC.Text2, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(8.dp))
        Text("Preview unavailable", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text("No intact image data could be decoded from this file.", color = RC.Text2, fontSize = 12.sp)
    }
}

private fun playableUri(item: MediaItem): Uri {
    val f = File(item.path)
    return if (f.canRead() || item.contentUri == null) Uri.fromFile(f) else Uri.parse(item.contentUri)
}

@Composable
private fun VideoPage(item: MediaItem, active: Boolean) {
    if (!active) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MediaThumbnail(item, Modifier.fillMaxSize(), px = 540, fit = true)
            Icon(Icons.Filled.PlayCircle, null, tint = Color.White, modifier = Modifier.size(64.dp))
        }
        return
    }
    val ctx = LocalContext.current
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    val player = remember(item.id) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(ExoMediaItem.fromUri(playableUri(item)))
            prepare()
            playWhenReady = false
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "This video can't be played (${e.errorCodeName}). It may be damaged or use an unsupported codec."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    val frames by produceState<List<Pair<Long, android.graphics.Bitmap>>>(emptyList(), item.id) {
        value = ThumbnailLoader.filmstrip(ctx, item)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 56.dp, bottom = 150.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { c ->
                    PlayerView(c).apply {
                        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        this.player = player
                        useController = true
                        controllerAutoShow = true
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize()
            )
            error?.let {
                Text(
                    it, color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp).clip(RoundedCornerShape(10.dp))
                        .background(RC.Error.copy(alpha = 0.85f)).padding(12.dp)
                )
            }
        }
        if (frames.isNotEmpty()) {
            Text("Filmstrip — tap a frame to jump", color = RC.Text2, fontSize = 11.sp, modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
                items(frames, key = { it.first }) { (ms, bmp) ->
                    val img = remember(bmp) { bmp.asImageBitmap() }
                    Box(Modifier.size(width = 84.dp, height = 56.dp).clip(RoundedCornerShape(6.dp)).clickable { player.seekTo(ms) }) {
                        Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        Text(
                            formatDuration(ms), color = Color.White, fontSize = 9.sp,
                            modifier = Modifier.align(Alignment.BottomEnd).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
