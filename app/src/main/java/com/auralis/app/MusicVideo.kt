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
            var folder by rememberSaveable { mutableStateOf<String?>(null) }
            val all = Library.videos
            val folders = all.map { it.folder }.distinct().sorted()
            val vids = if (folder in folders) all.filter { it.folder == folder } else all
            if (allowed && folders.size > 1) androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(folder !in folders, { folder = null }, { Text("All (${all.size})") }) }
                items(folders) { n -> FilterChip(folder == n, { folder = n }, { Text("$n (${all.count { it.folder == n }})") }) }
            }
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

