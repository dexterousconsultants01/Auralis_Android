package com.auralis.app

import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage

@Composable
fun PermissionPrompt(what: String) {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { Library.refresh(ctx) }
    EmptyState(Icons.Default.Lock, "$what access needed", "Allow access so Auralis can list the files on your device.") {
        PillButton("Allow access") { launcher.launch(mediaPermissions()) }
    }
}

// ───────────── Music tab ─────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicTab() {
    val p = pal(); val ctx = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    val allowed = hasMediaPermission(ctx)
    val songs = Library.songs
    val shown = remember(songs, q) { if (q.isBlank()) songs else songs.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) } }
    ScreenBox {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar()
            SearchField(q, { q = it }, "Search your music")
            Spacer(Modifier.height(8.dp))
            if (!allowed) PermissionPrompt("Music")
            else PullToRefreshBox(Library.scanning, { Library.refresh(ctx) }, Modifier.fillMaxSize()) {
                if (shown.isEmpty()) {
                    if (!Library.scanning) EmptyState(Icons.Default.MusicNote, if (q.isBlank()) "No songs found" else "No matches", if (q.isBlank()) "Add music to your phone, then pull down to rescan." else null)
                } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                    item(key = "bar") {
                        Column {
                            Text(fmtCount(shown.size), color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
                            PlayAllBar(shown)
                        }
                    }
                    items(shown, key = { it.id }) { t -> TrackRow(t) { Player.start(shown, shown.indexOf(t)) } }
                }
            }
        }
    }
}

// ───────────── Videos tab ─────────────
@Composable
fun VideosTab() {
    val p = pal(); val ctx = LocalContext.current
    val allowed = hasMediaPermission(ctx)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val type = ctx.contentResolver.getType(uri) ?: ""
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Media"
        if (type.startsWith("audio")) Player.playOne(Track(fnv(uri.toString()), name.substringBeforeLast('.'), "Unknown Artist", "Unknown Album", 0.0, uri.toString()))
        else Nav.push(Dest.Video(uri.toString(), name))
    }
    ScreenBox {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar { IconBtn(Icons.Default.FolderOpen, "Open a file", tint = p.accent) { picker.launch(arrayOf("video/*", "audio/*")) } }
            Spacer(Modifier.height(8.dp))
            val vids = Library.videos
            when {
                !allowed -> PermissionPrompt("Video")
                vids.isEmpty() -> EmptyState(Icons.Default.VideoLibrary, "No videos found", "Videos on your phone appear here. You can also open any file.") {
                    PillButton("Open a file", Icons.Default.FolderOpen) { picker.launch(arrayOf("video/*", "audio/*")) }
                }
                else -> LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(vids, key = { it.id }) { v ->
                        Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color.Gray.copy(alpha = .25f)).clickable { Nav.push(Dest.Video(v.uri.toString(), v.name)) }) {
                            AsyncImage(v.uri, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                            Text(fmtTime(v.duration / 1000.0), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = .6f)).padding(horizontal = 5.dp, vertical = 1.dp))
                        }
                    }
                }
            }
        }
    }
}

// ───────────── Video player (own ExoPlayer: MKV, WebM, TS, FLV, OGG, MP4, MOV, 3GP… + subtitles + audio tracks) ─────────────
@Composable
fun VideoPlayerScreen(uri: String, name: String) {
    val ctx = LocalContext.current
    val activity = ctx as android.app.Activity
    val exo = remember(uri) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(uri)); prepare(); playWhenReady = true } }
    var barVisible by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler { Nav.pop() }
    DisposableEffect(exo) {
        Player.pause()   // the music pauses while a video plays
        val l = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = "This file can't be played here (${e.errorCodeName}). Try opening it with a video app." }
        }
        exo.addListener(l)
        val w = activity.window
        val c = WindowCompat.getInsetsController(w, w.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            exo.removeListener(l); exo.release()
            c.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerBlock()) {
        AndroidView({ c ->
            PlayerView(c).apply {
                player = exo; setShowSubtitleButton(true); controllerShowTimeoutMs = 3000
                setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { barVisible = it == View.VISIBLE })
            }
        }, Modifier.fillMaxSize(), onRelease = { it.player = null })
        AnimatedVisibilityBar(barVisible) {
            Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .45f)).statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Default.ArrowBack, "Back", tint = Color.White) { Nav.pop() }
                Text(name, color = Color.White, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f), overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                IconBtn(Icons.Default.ScreenRotation, "Rotate", tint = Color.White) {
                    val land = ctx.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    activity.requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }
        }
        error?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(32.dp), fontSize = 14.sp) }
    }
}

@Composable
private fun BoxScope.AnimatedVisibilityBar(visible: Boolean, content: @Composable () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(visible, Modifier.align(Alignment.TopCenter), enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) { content() }
}
