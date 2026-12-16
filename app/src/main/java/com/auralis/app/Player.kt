package com.auralis.app

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as M3
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.*

/**
 * UI-side player. All real work happens in PlaybackService (ExoPlayer + MediaSession), so playback survives the app
 * leaving the screen, and the notification / lock screen / Bluetooth buttons work with no extra code.
 */
object Player {
    private var controller: MediaController? = null
    private val queued = ArrayList<(MediaController) -> Unit>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var queue: List<Track> = emptyList()
    private var retries = 0
    private var audiusTried = false
    private var pendingRestore: Track? = null
    private var sleepJob: Job? = null
    private var ticker: Job? = null

    var current by mutableStateOf<Track?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var isLoading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var shuffle by mutableStateOf(false); private set
    var repeatMode by mutableIntStateOf(M3.REPEAT_MODE_OFF); private set
    var sleepEnd by mutableStateOf<Long?>(null); private set
    var speed by mutableStateOf(Settings.speed); private set
    /** Position and duration live in their own states so the 2x/second ticks only redraw the progress bars. */
    var position by mutableDoubleStateOf(0.0); private set
    var duration by mutableDoubleStateOf(0.0); private set

    val upNext: List<Track> get() = queue

    fun connect(ctx: Context) {
        if (controller != null) return
        val app = ctx.applicationContext
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        future.addListener({
            val c = try { future.get() } catch (e: Exception) { return@addListener }
            controller = c
            c.addListener(listener)
            c.setPlaybackSpeed(Settings.speed)
            queued.forEach { it(c) }; queued.clear()
            startTicker()
        }, MoreExecutors.directExecutor())
        restoreLast()
    }

    private fun withController(block: (MediaController) -> Unit) { val c = controller; if (c != null) block(c) else queued.add(block) }

    private val listener = object : M3.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val c = controller ?: return
            retries = 0; audiusTried = false; error = null
            val i = c.currentMediaItemIndex
            current = queue.getOrNull(i)
            duration = current?.duration ?: 0.0; position = 0.0
            current?.let { saveLast(it); Recents.add(it) }
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) { Player.isPlaying = isPlaying; if (isPlaying) error = null }
        override fun onPlaybackStateChanged(state: Int) {
            isLoading = state == M3.STATE_BUFFERING
            val c = controller ?: return
            if (state == M3.STATE_READY && c.duration > 0) duration = c.duration / 1000.0
        }
        override fun onShuffleModeEnabledChanged(enabled: Boolean) { shuffle = enabled }
        override fun onRepeatModeChanged(mode: Int) { repeatMode = mode }
        override fun onPlayerError(e: PlaybackException) { handleError(e) }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            var n = 0
            while (isActive) {
                val c = controller
                if (c != null && c.currentMediaItem != null) {
                    val p = c.currentPosition / 1000.0
                    if (kotlin.math.abs(p - position) > 0.2) position = p
                    val d = c.duration
                    if (d > 0 && kotlin.math.abs(d / 1000.0 - duration) > 0.5) duration = d / 1000.0
                    if (++n % 20 == 0) Prefs.sp.edit().putFloat("auralis.lastPos", p.toFloat()).apply()
                }
                delay(if (isPlaying) 500 else 1000)
            }
        }
    }

    private fun handleError(e: PlaybackException) {
        val t = current ?: return
        val c = controller ?: return
        val yt = t.yt
        if (yt != null && retries < 3) {   // stream refused or expired: forget that source and try another one
            retries++; Resolver.failed(yt); c.prepare(); c.play(); return
        }
        if (yt != null && !audiusTried) {
            audiusTried = true; isLoading = true
            scope.launch {
                val u = Catalog.audiusFor(t.title, t.artist)
                isLoading = false
                if (u != null && current?.id == t.id) {
                    val idx = c.currentMediaItemIndex
                    c.replaceMediaItem(idx, t.toMediaItem().buildUpon().setUri(u).build())
                    c.prepare(); c.play(); error = "Playing from Audius"
                } else error = failure(e)
            }
            return
        }
        error = failure(e)
    }
    private fun failure(e: PlaybackException): String {
        val why = Resolver.lastReport.ifEmpty { e.errorCodeName }
        return "Couldn't load this track. Tap play to retry.\n" + why.take(180)
    }

    // ── queue ──
    fun start(tracks: List<Track>, index: Int) {
        if (index !in tracks.indices) return
        // Huge libraries: queue a window around the tapped song so starting stays instant.
        val from = if (tracks.size > 400) (index - 100).coerceAtLeast(0) else 0
        val list = if (tracks.size > 400) tracks.subList(from, (from + 400).coerceAtMost(tracks.size)) else tracks
        val idx = index - from
        queue = list; current = list[idx]; pendingRestore = null; error = null
        duration = list[idx].duration; position = 0.0
        withController { c ->
            c.setMediaItems(list.map { it.toMediaItem() }, idx, 0)
            c.prepare(); c.play()
        }
    }
    fun playOne(t: Track) = start(listOf(t), 0)

    /** Appends to the queue (or starts it when nothing is playing). */
    fun enqueue(t: Track) {
        if (queue.isEmpty()) { playOne(t); return }
        queue = queue + t
        withController { it.addMediaItem(t.toMediaItem()) }
    }
    fun playNext(t: Track) {
        if (queue.isEmpty()) { playOne(t); return }
        withController { c ->
            val at = c.currentMediaItemIndex + 1
            queue = queue.toMutableList().also { it.add(at.coerceAtMost(it.size), t) }
            c.addMediaItem(at, t.toMediaItem())
        }
    }

    fun stop() {
        sleepJob?.cancel(); sleepEnd = null
        withController { it.stop(); it.clearMediaItems() }
        queue = emptyList(); current = null; isPlaying = false; isLoading = false; error = null; position = 0.0; duration = 0.0; pendingRestore = null
    }

    // ── transport ──
    fun play() {
        pendingRestore?.let { t ->   // first play after launch: load the restored song and jump to where it stopped
            pendingRestore = null
            val pos = Prefs.sp.getFloat("auralis.lastPos", 0f).toDouble()
            queue = listOf(t)
            withController { c -> c.setMediaItems(listOf(t.toMediaItem()), 0, (pos * 1000).toLong()); c.prepare(); c.play() }
            return
        }
        withController { c ->
            if (error != null || c.playbackState == M3.STATE_IDLE) { error = null; retries = 0; audiusTried = false; current?.yt?.let { Resolver.invalidate(it) }; c.prepare() }
            c.play()
        }
    }
    fun pause() = withController { it.pause() }
    fun toggle() { if (isPlaying) pause() else play() }
    fun seek(sec: Double) {
        val target = sec.coerceIn(0.0, if (duration > 0) duration else sec)
        position = target
        withController { it.seekTo((target * 1000).toLong()) }
    }
    fun next() = withController { if (it.hasNextMediaItem()) it.seekToNextMediaItem() else if (repeatMode == M3.REPEAT_MODE_ALL) it.seekTo(0, 0) else it.pause() }
    fun previous() = withController { if (it.currentPosition > 3000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() }
    fun skipTo(i: Int) = withController { it.seekTo(i, 0); it.play() }
    fun toggleShuffleOn() = withController { it.shuffleModeEnabled = true }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) { M3.REPEAT_MODE_OFF -> M3.REPEAT_MODE_ALL; M3.REPEAT_MODE_ALL -> M3.REPEAT_MODE_ONE; else -> M3.REPEAT_MODE_OFF }
    }
    @JvmName("changeSpeed")   // avoids a JVM name clash with the private setter of `speed`
    fun setSpeed(s: Float) { Settings.speed = s; speed = s; withController { it.setPlaybackSpeed(s) } }

    // ── sleep timer ──
    fun startSleep(minutes: Int) {
        sleepJob?.cancel(); sleepEnd = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch { delay(minutes * 60_000L); pause(); sleepEnd = null }
    }
    fun cancelSleep() { sleepJob?.cancel(); sleepEnd = null }

    // ── resume last song ──
    private fun saveLast(t: Track) { try { Prefs.sp.edit().putString("auralis.last", AppJson.encodeToString(t.forSave())).apply() } catch (_: Exception) {} }
    private fun restoreLast() {
        if (!Settings.resumeLast || current != null) return
        val t = try { Prefs.sp.getString("auralis.last", null)?.let { AppJson.decodeFromString<Track>(it) } } catch (e: Exception) { null } ?: return
        val full = t.withDefaults()
        current = full; queue = listOf(full); duration = full.duration
        position = Prefs.sp.getFloat("auralis.lastPos", 0f).toDouble()
        pendingRestore = full
    }
}
