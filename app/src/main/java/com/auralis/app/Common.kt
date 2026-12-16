package com.auralis.app

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── In-app navigation: a simple stack of detail screens drawn over the four tabs ──
sealed class Dest {
    data class TrackList(val title: String, val tracks: List<Track>) : Dest()
    data class AlbumDetail(val album: Album) : Dest()
    data class AlbumGrid(val albums: List<Album>) : Dest()
    data class Artist(val name: String) : Dest()
    object ArtistPicker : Dest()
    object Downloads : Dest()
    object Favourites : Dest()
    object Playlists : Dest()
    data class PlaylistDetail(val id: String) : Dest()
    object Profile : Dest()
    data class Settings(val page: String) : Dest()
    data class Video(val uri: String, val name: String) : Dest()
    data class YouTube(val id: String, val title: String, val next: String) : Dest()
}

object Nav {
    var stack by mutableStateOf<List<Dest>>(emptyList()); private set
    var forward = true; private set
    var tab by mutableIntStateOf(0)
    var onlineReset by mutableIntStateOf(0)
    var showPlayer by mutableStateOf(false)
    fun push(d: Dest) { forward = true; stack = stack + d }
    fun pop() { forward = false; if (stack.isNotEmpty()) stack = stack.dropLast(1) }
    fun clear() { forward = false; stack = emptyList() }
    fun selectTab(i: Int) { clear(); tab = i }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String?, modifier: Modifier = Modifier, tint: Color = pal().text, size: Dp = 24.dp, box: Dp = 44.dp, onClick: () -> Unit) {
    Box(modifier.size(box).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, desc, tint = tint, modifier = Modifier.size(size)) }
}

/** Screen scaffold for pushed screens: gradient, back arrow, title, content. */
@Composable
fun DetailScreen(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val p = pal()
    ScreenBox(modifier.pointerBlock()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Default.ArrowBack, "Back") { Nav.pop() }
                Text(title, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                actions()
            }
            content()
        }
    }
}
/** Stops taps on a pushed screen from reaching the screen underneath it. */
fun Modifier.pointerBlock(): Modifier = this.clickable(indication = null, interactionSource = MutableInteractionSource()) {}

fun fmtCount(n: Int) = if (n == 1) "1 song" else "$n songs"

@Composable
fun EmptyState(icon: ImageVector, title: String, sub: String? = null, action: (@Composable () -> Unit)? = null) {
    val p = pal()
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = p.sub, modifier = Modifier.size(48.dp))
        Text(title, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (sub != null) Text(sub, color = p.sub, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action?.invoke()
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = pal()
    Row(modifier.clip(CircleShape).background(p.gradient).clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) Icon(icon, null, tint = Color.Black, modifier = Modifier.size(20.dp))
        Text(text, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

// ── Download button (online songs only) ──
@Composable
fun DownloadButton(t: Track) {
    val yt = t.yt ?: return
    if (!Downloads.isDownloaded(yt)) return
    val p = pal()
    val prog = Downloads.progress[yt]
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(enabled = prog == null && !Downloads.isDownloaded(yt)) { }, contentAlignment = Alignment.Center) {
        when {
            Downloads.isDownloaded(yt) -> Icon(Icons.Default.DownloadDone, "Downloaded", tint = p.accent, modifier = Modifier.size(22.dp))
            prog != null -> CircularProgressIndicator(progress = { prog.coerceIn(0.03f, 1f) }, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = p.accent)
            else -> Icon(Icons.Default.ArrowCircleDown, "Download", tint = p.sub, modifier = Modifier.size(24.dp))
        }
    }
}

// ── Track row with overflow menu ──
@Composable
fun TrackRow(t: Track, modifier: Modifier = Modifier, index: Int? = null, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    val p = pal()
    val playing = Player.current?.id == t.id
    var menu by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (index != null) Text("${index + 1}", color = p.sub, fontSize = 14.sp, modifier = Modifier.width(22.dp))
        Art(t, Modifier.size(56.dp), RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = if (playing) p.accent else p.text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = p.sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (t.duration > 0) Text(fmtTime(t.duration), color = p.sub, fontSize = 12.sp)
        DownloadButton(t)
        Box {
            IconBtn(Icons.Default.MoreVert, "More", tint = p.sub, size = 22.dp, box = 40.dp) { menu = true }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Play next") }, { Player.playNext(t); menu = false }, leadingIcon = { Icon(Icons.Default.SkipNext, null) })
                DropdownMenuItem({ Text("Add to queue") }, { Player.enqueue(t); menu = false }, leadingIcon = { Icon(Icons.Default.QueueMusic, null) })
                DropdownMenuItem({ Text("Add to playlist") }, { menu = false; addDialog = true }, leadingIcon = { Icon(Icons.Default.PlaylistAdd, null) })
                if (t.yt != null) {
                    val liked = Favorites.contains(t)
                    DropdownMenuItem({ Text(if (liked) "Remove favourite" else "Favourite") }, { Favorites.toggle(t); menu = false },
                        leadingIcon = { Icon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null) })
                }
                if (onRemove != null) DropdownMenuItem({ Text("Remove") }, { onRemove(); menu = false }, leadingIcon = { Icon(Icons.Default.Delete, null) })
            }
        }
    }
    if (addDialog) AddToPlaylistDialog(t) { addDialog = false }
}

@Composable
fun AddToPlaylistDialog(t: Track, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Add to playlist") },
        text = {
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                if (creating) {
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Playlist name") }, modifier = Modifier.fillMaxWidth())
                } else {
                    TextButton({ creating = true }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("New playlist") }
                    Playlists.lists.forEach { pl ->
                        val has = Playlists.contains(t, pl.id)
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { Playlists.add(t, pl.id); onDismiss() }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(pl.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (has) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) else Text(fmtCount(pl.tracks.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { if (creating) TextButton({ val id = Playlists.create(name); Playlists.add(t, id); onDismiss() }) { Text("Create & add") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable
fun AlbumTile(a: Album, onClick: () -> Unit) {
    val p = pal()
    Column(Modifier.width(140.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Art(a.art, Modifier.size(140.dp), RoundedCornerShape(16.dp))
        Text(a.name, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(a.artist, color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Plays a whole list: big Play / Shuffle buttons under a title. */
@Composable
fun PlayAllBar(tracks: List<Track>) {
    if (tracks.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton("Play", Icons.Default.PlayArrow, Modifier.weight(1f)) { Player.start(tracks, 0) }
        val p = pal()
        Row(Modifier.weight(1f).clip(CircleShape).background(p.surface).border(1.dp, p.accent.copy(alpha = .5f), CircleShape)
            .clickable { Player.start(tracks, tracks.indices.random()); Player.toggleShuffleOn() }.padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Shuffle, null, tint = p.text, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text("Shuffle", color = p.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

/** A list of tracks (used by recents, trending, favourites, downloads, playlists, artists, albums). */
@Composable
fun TrackListBody(tracks: List<Track>, modifier: Modifier = Modifier, empty: @Composable () -> Unit = {}, onRemove: ((Int) -> Unit)? = null, header: @Composable () -> Unit = { PlayAllBar(tracks) }) {
    if (tracks.isEmpty()) { empty(); return }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "hdr") { header() }
        itemsIndexed(tracks, key = { i, t -> "${t.id}-$i" }) { i, t ->
            TrackRow(t, onRemove = onRemove?.let { f -> { f(i) } }) { Player.start(tracks, i) }
        }
    }
}
