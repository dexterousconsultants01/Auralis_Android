package com.auralis.app

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.runBlocking
import java.io.IOException

/** Turns auralis://yt/<id> into a real, verified stream URL at the moment ExoPlayer opens it (on its loader thread). */
private class YtResolver : ResolvingDataSource.Resolver {
    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != "auralis") return dataSpec
        val id = uri.lastPathSegment ?: throw IOException("bad id")
        val s = try { runBlocking { com.auralis.app.Resolver.stream(id) } } catch (e: Exception) { throw IOException(e.message ?: "could not resolve", e) }
        return dataSpec.buildUpon().setUri(Uri.parse(s.url)).setHttpRequestHeaders(s.headers).build()
    }
}

fun Track.toMediaItem(): MediaItem {
    val local = yt?.let { Downloads.localUri(it) }
    val src = local ?: uri ?: "auralis://yt/$yt"
    val extras = Bundle().apply { putString("yt", yt); putLong("tid", id); putDouble("dur", duration) }
    val md = MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
        .setArtworkUri(art?.let { Uri.parse(it) }).setExtras(extras).build()
    return MediaItem.Builder().setMediaId(id.toString()).setUri(src).setMediaMetadata(md).build()
}

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var exo: ExoPlayer
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "hpPause") exo.setHandleAudioBecomingNoisy(Settings.hpPause)
    }
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            val headset = added.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            if (headset && Settings.hpPlay && exo.currentMediaItem != null && !exo.isPlaying) exo.play()
        }
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.init(applicationContext)
        Downloads.init(applicationContext)
        val http = OkHttpDataSource.Factory(Http.client)
        val resolving = ResolvingDataSource.Factory(http, YtResolver())
        val dataSource = DefaultDataSource.Factory(this, resolving)   // content://, file:// handled natively; auralis:// and https go through the resolver
        val sources = DefaultMediaSourceFactory(dataSource).setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(1))
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 90_000, 1_500, 3_000)   // quick start, generous buffer for smooth playback on weak networks
            .build()
        exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sources)
            .setLoadControl(load)
            .setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(C.USAGE_MEDIA).build(), true)
            .setHandleAudioBecomingNoisy(Settings.hpPause)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exo.setPlaybackSpeed(Settings.speed)
        session = MediaSession.Builder(this, exo).setCallback(object : MediaSession.Callback {
            override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                Futures.immediateFuture(mediaItems)
        }).build()
        Prefs.sp.registerOnSharedPreferenceChangeListener(prefsListener)
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager).registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        if (!exo.playWhenReady || exo.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        Prefs.sp.unregisterOnSharedPreferenceChangeListener(prefsListener)
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(deviceCallback)
        session?.release(); session = null
        exo.release()
        super.onDestroy()
    }
}
