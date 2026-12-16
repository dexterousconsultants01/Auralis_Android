package com.auralis.app

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat

@Composable
fun AppRoot() {
    val p = pal()
    val view = LocalView.current
    SideEffect {
        val w = (view.context as android.app.Activity).window
        WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !p.dark; isAppearanceLightNavigationBars = !p.dark }
    }
    val stage = when { !Settings.onboarded -> 0; !Settings.setupDone -> 1; !Settings.signinAsked -> 2; else -> 3 }
    Crossfade(stage, animationSpec = tween(350), label = "stage") { s ->
        when (s) { 0 -> WelcomeScreen(); 1 -> SetupScreen(); 2 -> SignInScreen(); else -> RootScreen() }
    }
}

// ───────────── Onboarding ─────────────
@Composable
fun WelcomeScreen() {
    val ctx = LocalContext.current
    val p = Palettes.dark
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasMediaPermission(ctx)) Library.refresh(ctx)
        Settings.onboarded = true
    }
    ScreenBox(p = p) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.weight(1f))
            AuralisMark(120.dp, p)
            Text("AURALIS", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text("EVERY SOUND. EVERY MOMENT.", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
            Text("Auralis needs access to the music and videos on your device so it can list and play them. Nothing is uploaded.",
                color = Color.White.copy(alpha = .7f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.weight(1f))
            PillButton("SCAN MY DEVICE", modifier = Modifier.fillMaxWidth(), onClick = { launcher.launch(mediaPermissions()) })
            Text("Skip for now", color = p.sub, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable { Settings.onboarded = true }.padding(10.dp))
        }
    }
}

@Composable
fun SetupScreen() {
    val p = Palettes.dark
    var name by remember { mutableStateOf(Settings.username) }
    var region by remember { mutableStateOf(Settings.region.ifEmpty { Regions.defaultCode }) }
    var picking by remember { mutableStateOf(false) }
    ScreenBox(p = p) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.weight(1f))
            AuralisMark(84.dp, p)
            Text("Set up your profile", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = p.accent, focusedLabelColor = p.accent, cursorColor = p.accent))
            Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(p.surface).clickable { picking = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Region", color = Color.White, modifier = Modifier.weight(1f))
                Text("${Regions.flag(region)} ${Regions.name(region)}", color = p.accent)
            }
            Text("Your region is used to recommend trending music.", color = p.sub, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            PillButton("Continue", modifier = Modifier.fillMaxWidth()) { Settings.username = name.trim(); Settings.region = region; Settings.setupDone = true }
        }
        if (picking) RegionDialog({ region = it; picking = false }) { picking = false }
    }
}

@Composable
fun RegionDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val list = remember(q) { Regions.all.filter { it.second.contains(q, true) } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Region") }, confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Search") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(list, key = { it.first }) { (code, n) ->
                        Text("${Regions.flag(code)}  $n", Modifier.fillMaxWidth().clickable { onPick(code) }.padding(vertical = 12.dp, horizontal = 4.dp))
                    }
                }
            }
        })
}

@Composable
fun SignInScreen() {
    val p = Palettes.dark
    var login by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { YTAuth.refresh(); if (YTAuth.signedIn) Settings.signinAsked = true }
    if (login) { GoogleLoginScreen(onDone = { Settings.signinAsked = true }, onCancel = { login = false }); return }
    ScreenBox(p = p) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.weight(1f))
            AuralisMark(84.dp, p)
            Text("Sign in to unlock streaming", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text("Sign in once with Google so online music plays reliably. You type your password only on Google's own page; Auralis keeps nothing except the session on this phone.",
                color = p.sub, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
            PillButton("Continue with Google", Icons.Default.AccountCircle, Modifier.fillMaxWidth()) { login = true }
            Text("Later", color = p.sub, modifier = Modifier.clip(CircleShape).clickable { Settings.signinAsked = true }.padding(12.dp))
            Text("You can sign in any time from your profile.", color = p.sub, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleLoginScreen(onDone: () -> Unit, onCancel: () -> Unit) {
    var finishing by remember { mutableStateOf(false) }
    BackHandler { onCancel() }
    Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onCancel) { Text("Cancel") }
                Text("Sign in with Google", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                    settings.userAgentString = ANDROID_BROWSER_UA   // Google refuses sign-in inside "embedded" browsers
                    CookieManager.getInstance().setAcceptCookie(true); CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(v: WebView, url: String?, f: android.graphics.Bitmap?) { if (url?.contains("youtube.com") == true) finishing = true }
                        override fun onPageFinished(v: WebView, url: String?) {
                            if (url?.contains("youtube.com") == true) { CookieManager.getInstance().flush(); YTAuth.refresh(); if (YTAuth.signedIn) onDone() else finishing = false }
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&hl=en&continue=https%3A%2F%2Fwww.youtube.com%2F")
                }
            }, onRelease = { it.destroy() })
        }
        if (finishing) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(color = Color.White); Text("Signing you in…", color = Color.White)
            }
        }
    }
}

// ───────────── Main shell ─────────────
@Composable
fun RootScreen() {
    val p = pal()
    val ctx = LocalContext.current
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(Unit) { if (hasMediaPermission(ctx)) Library.refresh(ctx) }
    BackHandler(enabled = Nav.showPlayer || Nav.stack.isNotEmpty()) { if (Nav.showPlayer) Nav.showPlayer = false else Nav.pop() }
    val top = Nav.stack.lastOrNull()

    Box(Modifier.fillMaxSize().background(p.bgBottom)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                holder.SaveableStateProvider(Nav.tab) {
                    when (Nav.tab) { 0 -> MusicTab(); 1 -> VideosTab(); 2 -> OnlineTab(); else -> SettingsTab() }
                }
                AnimatedContent(top.takeUnless { it is Dest.Video }, Modifier.fillMaxSize(), transitionSpec = {
                    if (Nav.forward) (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(240))) togetherWith fadeOut(tween(160))
                    else fadeIn(tween(160)) togetherWith (slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 4 } + fadeOut(tween(200)))
                }, label = "nav") { d -> if (d != null) DestScreen(d) else Box(Modifier.fillMaxSize()) }
            }
            AnimatedVisibility(Player.current != null, enter = slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                MiniPlayer()
            }
            NavigationBar(containerColor = p.bgBottom.copy(alpha = .97f), contentColor = p.text) {
                val items = listOf("Music" to Icons.Default.MusicNote, "Videos" to Icons.Default.VideoLibrary, "Online" to Icons.Default.Cloud, "Settings" to Icons.Default.Settings)
                items.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(Nav.tab == i, { if (i == 2) Nav.onlineReset++; Nav.selectTab(i) }, { Icon(icon, label) }, label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.Black, selectedTextColor = p.accent, indicatorColor = p.accent, unselectedIconColor = p.sub, unselectedTextColor = p.sub))
                }
            }
        }
        AnimatedVisibility(Nav.showPlayer, enter = slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it }, exit = slideOutVertically(tween(260)) { it }) { FullPlayer() }
        (top as? Dest.Video)?.let { VideoPlayerScreen(it.uri, it.name) }
    }
}

@Composable
fun DestScreen(d: Dest) {
    when (d) {
        is Dest.TrackList -> DetailScreen(d.title) { TrackListBody(d.tracks, empty = { EmptyState(Icons.Default.MusicNote, "Nothing here yet") }) }
        is Dest.AlbumDetail -> AlbumDetailScreen(d.album)
        is Dest.AlbumGrid -> AlbumGridScreen(d.albums)
        is Dest.Artist -> ArtistSongsScreen(d.name)
        Dest.ArtistPicker -> ArtistPickerScreen()
        Dest.Downloads -> DownloadsScreen()
        Dest.Favourites -> DetailScreen("Favourites") { TrackListBody(Favorites.items, empty = { EmptyState(Icons.Default.FavoriteBorder, "No favourites yet", "Tap the heart on any online song.") }) }
        Dest.Playlists -> PlaylistsScreen()
        is Dest.PlaylistDetail -> PlaylistDetailScreen(d.id)
        Dest.Profile -> ProfileScreen()
        Dest.SignIn -> GoogleLoginScreen(onDone = { Nav.pop() }, onCancel = { Nav.pop() })
        is Dest.Settings -> SettingsPageScreen(d.page)
        is Dest.Video -> {}
    }
}

// ───────────── Avatar ─────────────
val AvatarIds = listOf(0, 1, 2, 3, 5, 6, 9, 10, 13, 16, 17, 19, 21, 22, 27, 29, 31, 35, 39, 41, 48, 50, 51, 56)

@Composable
fun AvatarView(size: androidx.compose.ui.unit.Dp = 44.dp) {
    val p = pal(); val ctx = LocalContext.current
    val bounce = rememberInfiniteTransition(label = "av").animateFloat(.97f, 1.07f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    Box(Modifier.size(size).clip(CircleShape).background(p.gradient).border(1.dp, Color.White.copy(alpha = .3f), CircleShape), contentAlignment = Alignment.Center) {
        val id = Settings.avatar.removePrefix("img:").toIntOrNull()?.takeIf { Settings.avatar.startsWith("img:") && it in AvatarIds }
        val res = id?.let { ctx.resources.getIdentifier("av%02d".format(it), "drawable", ctx.packageName) } ?: 0
        if (res != 0) Image(painterResource(res), null, Modifier.fillMaxSize().graphicsLayer { scaleX = bounce.value; scaleY = bounce.value })
        else {
            val ch = Settings.username.trim().take(1).uppercase()
            if (ch.isEmpty()) Icon(Icons.Default.Person, null, tint = Color.White) else Text(ch, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * .4f).sp)
        }
    }
}
