package com.auralis.app

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*

/** Music and videos come straight from Android's MediaStore, which already indexes ALL storage (internal + SD card). */
object Library {
    var songs by mutableStateOf<List<Track>>(emptyList()); private set
    var videos by mutableStateOf<List<VideoItem>>(emptyList()); private set
    var scanning by mutableStateOf(false); private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing = false
    private var job: Job? = null

    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        job?.cancel()
        job = scope.launch {
            scanning = true
            val (a, v) = withContext(Dispatchers.IO) { (queryAudio(app) to queryVideo(app)) }
            songs = a; videos = v; scanning = false
        }
        if (!observing) {
            observing = true
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { refresh(app) }
            }
            app.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, obs)
            app.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, obs)
        }
    }

    private fun queryAudio(ctx: Context): List<Track> = try {
        val out = ArrayList<Track>()
        val proj = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID)
        val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 10000"
        ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID); val iT = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iA = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST); val iAl = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iD = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION); val iAi = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val albumArt = Uri.parse("content://media/external/audio/albumart")
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val artist = c.getString(iA)?.takeIf { it != "<unknown>" } ?: "Unknown Artist"
                out += Track(id, c.getString(iT) ?: "Unknown", artist, c.getString(iAl) ?: "Unknown Album", c.getLong(iD) / 1000.0,
                    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString(),
                    ContentUris.withAppendedId(albumArt, c.getLong(iAi)).toString())
            }
        }
        out
    } catch (e: Exception) { emptyList() }

    private fun queryVideo(ctx: Context): List<VideoItem> = try {
        val out = ArrayList<VideoItem>()
        val proj = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        ctx.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID); val iN = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val iD = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iF = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                out += VideoItem(id, ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id), c.getString(iN) ?: "Video", c.getLong(iD), c.getString(iF) ?: "Internal storage")
            }
        }
        out
    } catch (e: Exception) { emptyList() }
}
