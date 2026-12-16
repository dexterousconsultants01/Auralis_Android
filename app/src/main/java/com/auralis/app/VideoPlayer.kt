package com.auralis.app

import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun VideoPlayerScreen(uri: String, name: String) {
    val ctx = LocalContext.current
    val activity = ctx as android.app.Activity
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val key = "pos_$uri"
    val exo = remember(uri) {
        ExoPlayer.Builder(ctx).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setMediaItem(MediaItem.fromUri(uri), Prefs.sp.getLong(key, 0L)); prepare(); playWhenReady = true
        }
    }
    var controls by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(0L) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var hud by remember { mutableStateOf<String?>(null) }
    var hudTick by remember { mutableStateOf(0) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var error by remember { mutableStateOf<String?>(null) }
    fun flash(t: String) { hud = t; hudTick++ }
    fun seek(ms: Long) { exo.seekTo(ms.coerceIn(0L, maxOf(dur, 0L))) }
    fun toggle() { if (exo.isPlaying) exo.pause() else { if (exo.playbackState == androidx.media3.common.Player.STATE_ENDED) exo.seekTo(0); exo.play() } }
    fun save() {
        val p = exo.currentPosition
        Prefs.sp.edit().apply { if (p > 5000 && p < exo.duration - 10000) putLong(key, p) else remove(key) }.apply()
    }
    BackHandler { if (locked) flash("Screen locked") else Nav.pop() }
    LaunchedEffect(exo) { while (true) { pos = exo.currentPosition; dur = exo.duration.coerceAtLeast(0L); playing = exo.isPlaying; delay(300) } }
    LaunchedEffect(hudTick) { delay(800); hud = null }
    LaunchedEffect(controls, playing, scrub) { if (controls && playing && scrub == null) { delay(4000); controls = false } }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(exo) {
        Player.pause()
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(e: PlaybackException) { error = "This file could not be played (${e.errorCodeName})." }
            override fun onTracksChanged(t: Tracks) { tracks = t }
        }
        exo.addListener(listener)
        val background = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) { save(); exo.pause() } }
        owner.lifecycle.addObserver(background)
        val w = activity.window
        val bars = WindowCompat.getInsetsController(w, w.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        val oldOrientation = activity.requestedOrientation
        val oldBrightness = w.attributes.screenBrightness
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        onDispose {
            save(); owner.lifecycle.removeObserver(background); exo.removeListener(listener); exo.release()
            bars.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = oldOrientation
            w.attributes = w.attributes.apply { screenBrightness = oldBrightness }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ PlayerView(it).apply { player = exo; useController = false; keepScreenOn = true } }, Modifier.fillMaxSize(),
            update = { it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT },
            onRelease = { it.player = null })
        // Gestures: tap, double tap (-10 / play / +10), swipe to seek, left = brightness, right = volume
        Box(Modifier.fillMaxSize().pointerInput(exo) {
            detectTapGestures(onTap = { controls = !controls }, onDoubleTap = { o ->
                if (locked) controls = true
                else if (o.x < size.width / 3) { seek(exo.currentPosition - 10000); flash("-10 s") }
                else if (o.x > size.width * 2 / 3) { seek(exo.currentPosition + 10000); flash("+10 s") }
                else { flash(if (exo.isPlaying) "Pause" else "Play"); toggle() }
            })
        }.pointerInput(exo) {
            var mode = 0; var dx = 0f; var dy = 0f; var left = true; var start = 0f; var target = 0L
            val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            detectDragGestures(
                onDragStart = { mode = 0; dx = 0f; dy = 0f; left = it.x < size.width / 2 },
                onDragEnd = { if (mode == 1) seek(target); if (mode != 0) hudTick++ },
                onDragCancel = { hud = null }
            ) { _, d ->
                if (locked) return@detectDragGestures
                dx += d.x; dy += d.y
                if (mode == 0) {
                    mode = if (abs(dx) > abs(dy)) 1 else if (left) 2 else 3
                    start = when (mode) {
                        1 -> exo.currentPosition.toFloat()
                        2 -> activity.window.attributes.screenBrightness.let { if (it < 0) 0.5f else it }
                        else -> audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                    }
                }
                if (mode == 1) {
                    target = (start + dx / density * 200).toLong().coerceIn(0L, maxOf(dur, 0L))
                    hud = fmtTime(target / 1000.0)
                } else {
                    val v = (start - dy / (280 * density)).coerceIn(0f, 1f)
                    if (mode == 2) activity.window.attributes = activity.window.attributes.apply { screenBrightness = v.coerceAtLeast(0.01f) }
                    else audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol).toInt(), 0)
                    hud = (if (mode == 2) "Brightness " else "Volume ") + "${(v * 100).toInt()}%"
                }
            }
        })
        hud?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = .65f)).padding(20.dp)) }
        error?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(32.dp)) }
        if (controls && locked) Btn(Icons.Default.Lock, "Unlock", Modifier.align(Alignment.CenterStart).padding(24.dp)) { locked = false }
        if (controls && !locked) {
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = .5f)).statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                Btn(Icons.Default.ArrowBack, "Back") { Nav.pop() }
                Text(name, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
                TrackMenu(exo, tracks, C.TRACK_TYPE_AUDIO, Icons.Default.Audiotrack)
                TrackMenu(exo, tracks, C.TRACK_TYPE_TEXT, Icons.Default.ClosedCaption)
                var menu by remember { mutableStateOf(false) }
                Box {
                    Btn(Icons.Default.Speed, "Speed") { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { r ->
                            DropdownMenuItem({ Text("${r}x") }, { exo.setPlaybackSpeed(r); menu = false; flash("${r}x") })
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Btn(Icons.Default.Replay10, "Back 10 seconds") { seek(pos - 10000) }
                Btn(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play or pause") { toggle() }
                Btn(Icons.Default.Forward10, "Forward 10 seconds") { seek(pos + 10000) }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .5f)).navigationBarsPadding().padding(horizontal = 16.dp)) {
                Slider(scrub ?: pos.toFloat(), { scrub = it }, valueRange = 0f..maxOf(dur, 1L).toFloat(),
                    onValueChangeFinished = { scrub?.let { seek(it.toLong()) }; scrub = null })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Btn(Icons.Default.LockOpen, "Lock") { locked = true }
                    Text("${fmtTime((scrub?.toLong() ?: pos) / 1000.0)} / ${fmtTime(dur / 1000.0)}", color = Color.White, modifier = Modifier.weight(1f))
                    Btn(Icons.Default.AspectRatio, "Fit or fill") { fill = !fill }
                    Btn(Icons.Default.ScreenRotation, "Rotate") {
                        val land = ctx.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        activity.requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                }
            }
        }
    }
}

@Composable
private fun Btn(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick, modifier) { Icon(icon, label, tint = Color.White) }
}

@Composable
private fun TrackMenu(exo: ExoPlayer, tracks: Tracks, type: Int, icon: ImageVector) {
    val groups = tracks.groups.filter { it.type == type && it.isSupported }
    val text = type == C.TRACK_TYPE_TEXT
    if (groups.isEmpty() || (!text && groups.size < 2)) return
    var open by remember { mutableStateOf(false) }
    fun choose(change: TrackSelectionParameters.Builder.() -> Unit) {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().apply(change).build(); open = false
    }
    Box {
        Btn(icon, if (text) "Subtitles" else "Audio track") { open = true }
        DropdownMenu(open, { open = false }) {
            if (text) DropdownMenuItem({ Text("Off") }, { choose { setTrackTypeDisabled(type, true) } })
            groups.forEachIndexed { i, g ->
                val f = g.getTrackFormat(0)
                val title = f.label ?: f.language ?: "Track ${i + 1}"
                DropdownMenuItem({ Text(if (g.isSelected) "✓ $title" else title) }, {
                    choose { setTrackTypeDisabled(type, false); setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)) }
                })
            }
        }
    }
}
