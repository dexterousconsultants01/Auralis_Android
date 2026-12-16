package com.auralis.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader

@Composable
fun SettingsRow(title: String, sub: String? = null, icon: ImageVector? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    val p = pal()
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (icon != null) Icon(icon, null, tint = p.accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (sub != null) Text(sub, color = p.sub, fontSize = 12.sp)
        }
        if (trailing != null) trailing() else if (onClick != null) Icon(Icons.Default.ChevronRight, null, tint = p.sub)
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = pal()
    SettingsRow(title, sub, null, trailing = { Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = Color.Black)) }, onClick = { onChange(!checked) })
}

@Composable
fun SettingsTab() {
    val p = pal()
    ScreenBox {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            TopBar()
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.surface).clickable { Nav.push(Dest.Profile) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AvatarView(56.dp)
                    Column(Modifier.weight(1f)) {
                        Text(Settings.username.ifEmpty { "Your profile" }, color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("${Regions.flag(Regions.current)} ${Regions.name(Regions.current)}", color = p.sub, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = p.sub)
                }
                SettingsRow("Appearance", themeName(Settings.theme), Icons.Default.Palette) { Nav.push(Dest.Settings("theme")) }
                SettingsRow("Playback", null, Icons.Default.PlayCircle) { Nav.push(Dest.Settings("playback")) }
                SettingsRow("Backup & restore", "Favourites, playlists, settings", Icons.Default.Backup) { Nav.push(Dest.Settings("backup")) }
                SettingsRow("Storage", "Downloads and cache", Icons.Default.Storage) { Nav.push(Dest.Settings("storage")) }
                SettingsRow("Advanced", "Own server for online music", Icons.Default.Tune) { Nav.push(Dest.Settings("advanced")) }
                SettingsRow("What's new", null, Icons.Default.NewReleases) { Nav.push(Dest.Settings("whatsnew")) }
                SettingsRow("Privacy", null, Icons.Default.PrivacyTip) { Nav.push(Dest.Settings("privacy")) }
                SettingsRow("About Auralis", null, Icons.Default.Info) { Nav.push(Dest.Settings("about")) }
                SettingsRow("Open-source licenses", null, Icons.Default.Description) { Nav.push(Dest.Settings("licenses")) }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

val ThemeNames = listOf("System", "Light", "Dark", "Purple", "Blue", "Green", "Sunset", "Rose", "Midnight", "AMOLED", "Ocean", "Gold", "Aurora", "Crimson")
fun themeName(i: Int) = ThemeNames.getOrElse(i) { "System" }
private val AccentChoices = listOf("", "40D9E6", "3D8BFF", "A84DFF", "FF5FA8", "FF8C33", "FFC73D", "40F28C", "FF4050")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsPageScreen(page: String) {
    val p = pal(); val ctx = LocalContext.current
    when (page) {
        "theme" -> DetailScreen("Appearance") {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeNames.forEachIndexed { i, n ->
                    val pr = Palettes.preset(i, true)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface).clickable { Settings.theme = i }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(if (i == 0) Brush.linearGradient(listOf(Palettes.light.bgTop, Palettes.dark.bgTop)) else pr.background).border(2.dp, pr.accent, CircleShape))
                        Text(n, color = p.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (Settings.theme == i) Icon(Icons.Default.CheckCircle, null, tint = p.accent)
                    }
                }
                Text("Accent colour", color = p.text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AccentChoices.forEach { hex ->
                        val col = if (hex.isEmpty()) p.sub else Color(hex.toLong(16) or 0xFF000000)
                        Box(Modifier.size(44.dp).clip(CircleShape).background(col).border(if (Settings.accent == hex) 3.dp else 0.dp, p.text, CircleShape).clickable { Settings.accent = hex }, contentAlignment = Alignment.Center) {
                            if (hex.isEmpty()) Icon(Icons.Default.Restore, "Theme default", tint = Color.Black)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        "playback" -> DetailScreen("Playback") {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwitchRow("Resume last song", "Show the last song when you open the app", Settings.resumeLast) { Settings.resumeLast = it }
                SwitchRow("Pause when headphones disconnect", null, Settings.hpPause) { Settings.hpPause = it }
                SwitchRow("Play when headphones connect", null, Settings.hpPlay) { Settings.hpPlay = it }
                Text("Speed", color = p.text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                        val on = Player.speed == s
                        Text(if (s == 1f) "Normal" else "%g×".format(s), color = if (on) Color.Black else p.text, modifier = Modifier.clip(CircleShape).background(if (on) p.accent else p.surface).clickable { Player.setSpeed(s) }.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                }
            }
        }
        "backup" -> {
            var msg by remember { mutableStateOf<String?>(null) }
            val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
                u?.let { try { ctx.contentResolver.openOutputStream(it)?.use { o -> o.write(Backup.create().toByteArray()) }; msg = "Backup saved." } catch (e: Exception) { msg = "Couldn't save the backup." } }
            }
            val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
                u?.let { try { msg = Backup.restore(ctx.contentResolver.openInputStream(it)!!.bufferedReader().readText()) } catch (e: Exception) { msg = "Couldn't read that file." } }
            }
            DetailScreen("Backup & restore") {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("A backup holds your favourites, playlists, artists and settings in one small file. Restoring adds what is missing and never deletes anything.", color = p.sub, fontSize = 13.sp)
                    SettingsRow("Create backup", if (Settings.lastBackup > 0) "Last: " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(Settings.lastBackup)) else null, Icons.Default.Upload) { save.launch("auralis-backup.json") }
                    SettingsRow("Restore from file", null, Icons.Default.Download) { load.launch(arrayOf("application/json", "text/plain", "*/*")) }
                    msg?.let { Text(it, color = p.accent, fontSize = 14.sp) }
                }
            }
        }
        "storage" -> {
            var tick by remember { mutableIntStateOf(0) }
            DetailScreen("Storage") {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val mb = remember(tick, Downloads.items.size) { Downloads.sizeBytes() / 1048576.0 }
                    SettingsRow("Downloads", "%.1f MB · %d songs".format(mb, Downloads.items.size), Icons.Default.Download) { Nav.push(Dest.Downloads) }
                    SettingsRow("Clear image cache", "Artwork is downloaded again when needed", Icons.Default.Delete) {
                        ctx.imageLoader.memoryCache?.clear(); ctx.imageLoader.diskCache?.clear(); tick++
                    }
                    SettingsRow("Reset stream cache", "Forget saved stream links and failed sources", Icons.Default.Refresh) { Resolver.reset(); tick++ }
                    SettingsRow("Delete all downloads", null, Icons.Default.DeleteForever) { Downloads.items.toList().forEach { Downloads.delete(it) }; tick++ }
                }
            }
        }
        "advanced" -> DetailScreen("Advanced") {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Optional: if you run your own audio server (for example yt-dlp on a PC), enter its address. Auralis will try it first, then the built-in sources.", color = p.sub, fontSize = 13.sp)
                OutlinedTextField(Settings.serverURL, { Settings.serverURL = it; Resolver.reset() }, label = { Text("Server address") }, placeholder = { Text("http://192.168.1.20:8000") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Auralis requests <address>/audio?id=<video id> and expects an audio file back.", color = p.sub, fontSize = 12.sp)
            }
        }
        "whatsnew" -> TextPage("What's new", "Auralis for Android\n\n• Native Android app: smooth Jetpack Compose interface, 120 Hz ready\n• Background playback with notification, lock-screen and Bluetooth controls\n• Gapless, pre-buffered queue with shuffle, repeat, sleep timer and speed control\n• Online music, albums, artists, charts, downloads\n• All 14 themes and custom accent colours\n• Backup and restore")
        "privacy" -> TextPage("Privacy", "Your library, favourites, playlists and settings stay on this phone.\n\nOnline features contact music services (YouTube, Piped, Audius) directly from your device to search and stream. Auralis has no account system and no analytics.\n\nGoogle sign-in happens on Google's own page; Auralis never sees your password.")
        "licenses" -> TextPage("Open-source licenses", "Auralis is built with:\n\n• AndroidX Jetpack Compose, Media3 (ExoPlayer, MediaSession) — Apache 2.0\n• OkHttp — Apache 2.0\n• Coil — Apache 2.0\n• kotlinx.coroutines, kotlinx.serialization — Apache 2.0")
        else -> TextPage("About Auralis", "Auralis 1.0 for Android\nEvery sound. Every moment.\n\nA local and online music and video player.")
    }
}

@Composable
private fun TextPage(title: String, body: String) {
    val p = pal()
    DetailScreen(title) { Text(body, color = p.text, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) }
}
