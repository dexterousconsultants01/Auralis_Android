package com.auralis.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import kotlin.math.absoluteValue

/** Online data lives here (not in the screen) so switching tabs never reloads it. */
object OnlineState {
    var trending by mutableStateOf<List<Track>>(emptyList())
    var albums by mutableStateOf<List<Album>>(emptyList())
    var forYou by mutableStateOf<List<Track>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private var loadedKey = ""

    suspend fun load(force: Boolean) {
        val key = Regions.current + Settings.apiKey + Artists.picks.joinToString { it.key }
        if (!force && key == loadedKey && trending.isNotEmpty()) return
        loading = true; error = null
        if (!loadedKey.startsWith(Regions.current)) { trending = emptyList(); albums = emptyList() }
        withContext(Dispatchers.Default) { coroutineScope {
            val tr = async { try { Catalog.trending() } catch (e: Exception) { error = e.message; emptyList<Track>() }
                .ifEmpty { try { Catalog.search("top songs ${Regions.name(Regions.current)}") } catch (e: Exception) { error = e.message; emptyList() } } }
            val al = async { Catalog.popularAlbums() }
            val fy = async {
                val picks = Artists.picks.take(5)
                val lists = picks.map { a -> async { try { Catalog.artistSongs(a.name).take(6) } catch (e: Exception) { emptyList() } } }.map { it.await() }
                val out = ArrayList<Track>(); var i = 0
                while (out.size < 20 && lists.any { i < it.size }) { lists.forEach { l -> if (i < l.size) out += l[i] }; i++ }
                out.distinctBy { it.id }
            }
            trending = tr.await(); albums = al.await(); forYou = fy.await()
        } }
        if (trending.isNotEmpty()) { error = null; loadedKey = key }
        else if (error == null) error = "Could not load trending songs. Check your connection."
        loading = false
    }
}

@Composable
fun OnlineTab() {
    val p = pal()
    var q by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Track>?>(null) }
    var resultAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Settings.region, Settings.apiKey, Artists.picks) { OnlineState.load(false) }
    LaunchedEffect(Nav.onlineReset) { if (Nav.onlineReset > 0) { q = ""; results = null } }

    fun doSearch() {
        val s = q.trim(); if (s.isEmpty()) return
        searching = true; searchError = null
        scope.launch {
            try {
                withContext(Dispatchers.Default) { coroutineScope {
                    val a = async { Catalog.albums(s) }
                    val r = Catalog.search(s); val al = a.await()
                    withContext(Dispatchers.Main) { results = r; resultAlbums = al }
                } }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { results = emptyList(); searchError = e.message }
            searching = false
        }
    }

    ScreenBox {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar(onLogoTap = { q = ""; results = null }) {
                Box(Modifier.clip(CircleShape).clickable { Nav.push(Dest.Profile) }) { AvatarView(46.dp) }
            }
            SearchField(q, { q = it; if (it.isEmpty()) results = null }, "Search songs, artists, albums", onSearch = ::doSearch)
            Spacer(Modifier.height(8.dp))
            val res = results
            if (res != null || searching) {
                if (searching) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
                else if (res!!.isEmpty()) EmptyState(Icons.Default.SearchOff, searchError ?: "No results")
                else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                    if (resultAlbums.isNotEmpty()) item(key = "albums") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader("Albums", { Nav.push(Dest.AlbumGrid(resultAlbums)) })
                            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(resultAlbums.take(12), key = { it.id }) { a -> AlbumTile(a) { Nav.push(Dest.AlbumDetail(a)) } }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    itemsIndexed(res, key = { i, t -> "${t.id}-$i" }) { i, t -> TrackRow(t) { Player.start(res, i) } }
                }
            } else BrowseContent()
        }
    }
}

@Composable
private fun BrowseContent() {
    val p = pal()
    val st = OnlineState
    PullToRefreshBoxCompat(st.loading) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (st.error != null && st.trending.isEmpty()) item(key = "err") {
                EmptyState(Icons.Default.CloudOff, st.error!!, null) { val s = rememberCoroutineScope(); PillButton("Retry") { s.launch { OnlineState.load(true) } } }
            }
            if (st.loading && st.trending.isEmpty()) item(key = "load") { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) } }

            // quick tiles
            item(key = "tiles") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("Favourites", Icons.Default.Favorite, Modifier.weight(1f)) { Nav.push(Dest.Favourites) }
                    QuickTile("Playlists", Icons.Default.QueueMusic, Modifier.weight(1f)) { Nav.push(Dest.Playlists) }
                }
            }
            item(key = "country") {
                var pick by remember { mutableStateOf(false) }
                Row(Modifier.padding(horizontal = 20.dp)) { PillButton("Trending in ${Regions.name(Regions.current)}  ▾") { pick = true } }
                if (pick) RegionDialog({ Settings.region = it; pick = false }) { pick = false }
            }
            if (st.trending.size >= 3) item(key = "hero") { Hero(st.trending.take(6)) }
            if (Recents.items.isNotEmpty()) item(key = "recent") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("Recently played", { Nav.push(Dest.TrackList("Recently played", Recents.items)) })
                    TrackStrip(Recents.items)
                }
            }
            if (Artists.picks.isEmpty()) item(key = "pickcta") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(RoundedCornerShape(16.dp)).background(p.surface).clickable { Nav.push(Dest.ArtistPicker) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PersonAdd, null, tint = p.accent); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text("Pick your artists", color = p.text, fontWeight = FontWeight.SemiBold); Text("Get songs picked for you", color = p.sub, fontSize = 12.sp) }
                    Icon(Icons.Default.ChevronRight, null, tint = p.sub)
                }
            } else {
                item(key = "artists") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader("Your artists", { Nav.push(Dest.ArtistPicker) })
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(Artists.picks, key = { it.key }) { a -> ArtistCircle(a.name) }
                        }
                    }
                }
                if (st.forYou.isNotEmpty()) item(key = "foryou") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader("Made for you", { Nav.push(Dest.TrackList("Made for you", st.forYou)) })
                        TrackStrip(st.forYou)
                    }
                }
            }
            if (st.trending.isNotEmpty()) {
                item(key = "trendh") { SectionHeader("Trending in ${Regions.name(Regions.current)}", { Nav.push(Dest.TrackList("Trending", st.trending)) }) }
                itemsIndexed(st.trending.take(10), key = { i, t -> "tr-${t.id}-$i" }) { i, t -> TrackRow(t, index = i) { Player.start(st.trending, i) } }
            }
            if (st.albums.isNotEmpty()) item(key = "albums") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("Popular albums", { Nav.push(Dest.AlbumGrid(st.albums)) })
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(st.albums.take(12), key = { it.id }) { a -> AlbumTile(a) { Nav.push(Dest.AlbumDetail(a)) } }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullToRefreshBoxCompat(loading: Boolean, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    PullToRefreshBox(loading, { scope.launch { OnlineState.load(true) } }, Modifier.fillMaxSize()) { content() }
}

@Composable
private fun QuickTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val p = pal()
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(p.surface).clickable(onClick = onClick).padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = p.accent); Text(label, color = p.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TrackStrip(list: List<Track>) {
    val p = pal()
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(list.take(15), key = { i, t -> "s-${t.id}-$i" }) { i, t ->
            Column(Modifier.width(140.dp).clip(RoundedCornerShape(14.dp)).clickable { Player.start(list, i) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Art(t, Modifier.size(140.dp), RoundedCornerShape(16.dp))
                Text(t.title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Hero(list: List<Track>) {
    val pager = rememberPagerState { list.size }
    HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 28.dp), pageSpacing = 12.dp) { page ->
        val t = list[page]
        val dist = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).graphicsLayer { val s = 1f - .06f * dist.coerceIn(0f, 1f); scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(22.dp)).clickable { Player.start(list, page) }) {
            Art(t.art, Modifier.fillMaxSize(), RoundedCornerShape(22.dp))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .78f)), startY = 120f)))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(t.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = Color.White.copy(alpha = .8f), fontSize = 13.sp, maxLines = 1)
            }
            Icon(Icons.Default.PlayCircle, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp).size(40.dp))
        }
    }
}

// Artist photo comes from the artist's own channel; loaded once and remembered.
private val channelCache = HashMap<String, String?>()

@Composable
fun ArtistCircle(name: String) {
    val p = pal()
    var thumb by remember(name) { mutableStateOf(channelCache[name.lowercase()]) }
    LaunchedEffect(name) {
        if (!channelCache.containsKey(name.lowercase())) { val t = try { withContext(Dispatchers.Default) { YouTube.artistPhoto(name) } } catch (e: Exception) { null }; channelCache[name.lowercase()] = t; thumb = t }
    }
    Column(Modifier.width(84.dp).clip(RoundedCornerShape(12.dp)).clickable { Nav.push(Dest.Artist(name)) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Art(thumb, Modifier.size(76.dp), CircleShape)
        Text(name, color = p.text, fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}

// ───────────── Detail screens ─────────────
@Composable
fun AlbumDetailScreen(a: Album) {
    val p = pal()
    var tracks by remember(a.id) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(a.id) { tracks = withContext(Dispatchers.Default) { Catalog.albumTracks(a.id) } }
    DetailScreen(a.name) {
        val l = tracks
        when {
            l == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
            l.isEmpty() -> EmptyState(Icons.Default.Album, "Couldn't load this album", "Check your connection and try again.")
            else -> TrackListBody(l, header = {
                Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Art(a.art ?: l.first().art, Modifier.size(180.dp), RoundedCornerShape(18.dp))
                    Text(a.artist, color = p.sub, fontSize = 14.sp); Text(fmtCount(l.size), color = p.sub, fontSize = 12.sp)
                    PlayAllBar(l)
                }
            })
        }
    }
}

@Composable
fun AlbumGridScreen(albums: List<Album>) = DetailScreen("Albums") {
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        items(albums, key = { it.id }) { a -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { AlbumTile(a) { Nav.push(Dest.AlbumDetail(a)) } } }
    }
}

@Composable
fun ArtistSongsScreen(name: String) {
    val p = pal()
    var tracks by remember(name) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(name) { tracks = try { withContext(Dispatchers.Default) { Catalog.artistSongs(name) } } catch (e: Exception) { emptyList() } }
    DetailScreen(name, actions = {
        val on = Artists.contains(name)
        IconBtn(if (on) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Follow", tint = p.accent) { Artists.toggle(name) }
    }) {
        val l = tracks
        if (l == null) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
        else TrackListBody(l, empty = { EmptyState(Icons.Default.MusicNote, "No songs found") })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistPickerScreen() {
    val p = pal()
    LaunchedEffect(Unit) { Settings.artistsAsked = true }
    DetailScreen("Pick your artists") {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Choose artists you like. Auralis fills “Made for you” with their songs.", color = p.sub, fontSize = 13.sp)
            var query by rememberSaveable { mutableStateOf("") }
            val typed = query.trim()
            fun add() { if (typed.isNotEmpty() && !Artists.contains(typed)) Artists.toggle(typed); query = "" }
            SearchField(query, { query = it }, "Search or type any artist", onSearch = { add() })
            if (typed.isNotEmpty()) PillButton("Add “$typed”", Icons.Default.PersonAdd) { add() }
            val suggested = if (Regions.current == "IN") Artists.india + Artists.world else Artists.world + Artists.india
            val names = (Artists.picks.map { it.name } + suggested).distinctBy { it.lowercase() }.filter { it.contains(typed, ignoreCase = true) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEach { n ->
                    val on = Artists.contains(n)
                    Text(n, color = if (on) Color.Black else p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(CircleShape).background(if (on) p.accent else p.surface).clickable { Artists.toggle(n) }.padding(horizontal = 14.dp, vertical = 9.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun DownloadsScreen() {
    val p = pal()
    DetailScreen("Downloads") {
        Downloads.lastError?.let { Text(it, color = Color(1f, .4f, .4f), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp).clickable { Downloads.lastError = null }) }
        val tracks = Downloads.tracks
        val busy = Downloads.progress.size
        if (busy > 0) Text("Downloading $busy…", color = p.accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        TrackListBody(tracks, empty = { EmptyState(Icons.Default.Download, "No downloads yet", "Tap the arrow next to an online song to save it for offline.") },
            onRemove = { i -> Downloads.items.getOrNull(i)?.let { Downloads.delete(it) } })
    }
}

@Composable
fun PlaylistsScreen() {
    val p = pal()
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    DetailScreen("Playlists", actions = { IconBtn(Icons.Default.Add, "New playlist", tint = p.accent) { creating = true } }) {
        if (Playlists.lists.isEmpty()) EmptyState(Icons.Default.QueueMusic, "No playlists yet", "Create one, then add songs from any song's menu.") { PillButton("New playlist", Icons.Default.Add) { creating = true } }
        else LazyColumn(Modifier.fillMaxSize()) {
            items(Playlists.lists, key = { it.id }) { pl ->
                Row(Modifier.fillMaxWidth().clickable { Nav.push(Dest.PlaylistDetail(pl.id)) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Art(pl.tracks.firstOrNull()?.withDefaults(), Modifier.size(56.dp), RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f)) { Text(pl.name, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(fmtCount(pl.tracks.size), color = p.sub, fontSize = 13.sp) }
                    Icon(Icons.Default.ChevronRight, null, tint = p.sub)
                }
            }
        }
    }
    if (creating) AlertDialog({ creating = false }, title = { Text("New playlist") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton({ Playlists.create(name); name = ""; creating = false }) { Text("Create") } },
        dismissButton = { TextButton({ creating = false }) { Text("Cancel") } })
}

@Composable
fun PlaylistDetailScreen(id: String) {
    val p = pal()
    val pl = Playlists.get(id)
    var rename by remember { mutableStateOf(false) }
    var name by remember(pl?.name) { mutableStateOf(pl?.name ?: "") }
    if (pl == null) { LaunchedEffect(Unit) { Nav.pop() }; return }
    DetailScreen(pl.name, actions = {
        IconBtn(Icons.Default.Edit, "Rename", tint = p.sub) { rename = true }
        IconBtn(Icons.Default.Delete, "Delete", tint = p.sub) { Playlists.delete(id); Nav.pop() }
    }) {
        TrackListBody(Playlists.tracks(id), empty = { EmptyState(Icons.Default.MusicNote, "Empty playlist", "Add songs from any song's menu.") }, onRemove = { i -> Playlists.removeAt(id, i) })
    }
    if (rename) AlertDialog({ rename = false }, title = { Text("Rename playlist") }, text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = { TextButton({ Playlists.rename(id, name); rename = false }) { Text("Save") } }, dismissButton = { TextButton({ rename = false }) { Text("Cancel") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen() {
    val p = pal()
    var picking by remember { mutableStateOf(false) }
    var region by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    DetailScreen("Profile") {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.clip(CircleShape).clickable { picking = !picking }) { AvatarView(96.dp) }
            Text(if (picking) "Choose an avatar" else "Tap to change avatar", color = p.sub, fontSize = 12.sp)
            if (picking) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 6) {
                AvatarIds.forEach { id ->
                    val res = ctx.resources.getIdentifier("av%02d".format(id), "drawable", ctx.packageName)
                    Image(androidx.compose.ui.res.painterResource(res), null, Modifier.size(48.dp).clip(CircleShape).clickable { Settings.avatar = "img:$id"; picking = false })
                }
                Box(Modifier.size(48.dp).clip(CircleShape).background(p.surface).clickable { Settings.avatar = ""; picking = false }, contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, null, tint = p.text) }
            }
            OutlinedTextField(Settings.username, { Settings.username = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SettingsRow("Region", "${Regions.flag(Regions.current)} ${Regions.name(Regions.current)}", Icons.Default.Public) { region = true }
            SettingsRow("Favourites", fmtCount(Favorites.items.size), Icons.Default.Favorite) { Nav.push(Dest.Favourites) }
            SettingsRow("Downloads", "${Downloads.items.size}", Icons.Default.Download) { Nav.push(Dest.Downloads) }
            SettingsRow("Playlists", "${Playlists.lists.size}", Icons.Default.QueueMusic) { Nav.push(Dest.Playlists) }
            SettingsRow("Your artists", "${Artists.picks.size}", Icons.Default.PersonAdd) { Nav.push(Dest.ArtistPicker) }
        }
    }
    if (region) RegionDialog({ Settings.region = it; region = false }) { region = false }
}
