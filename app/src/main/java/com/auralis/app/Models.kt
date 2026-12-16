package com.auralis.app

import android.net.Uri
import kotlinx.serialization.Serializable
import java.util.Locale

/** One playable item: a local file (uri), or an online song (yt = YouTube id, resolved lazily when played). */
@Serializable
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String = "Auralis",
    val duration: Double = 0.0,
    val uri: String? = null,
    val art: String? = null,
    val yt: String? = null,
) {
    /** Online tracks are re-resolved at play time, so no stale URLs are ever stored. */
    fun forSave(): Track = if (yt != null) copy(uri = null, art = null) else this
    fun withDefaults(): Track = if (yt != null) copy(art = ytThumb(yt)) else this
    val isOnline get() = yt != null

    companion object {
        fun ytThumb(id: String) = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
        fun online(h: Hit) = Track(fnv(h.id), h.title, h.artist, "Auralis", h.duration, null, ytThumb(h.id), h.id)
    }
}

data class Hit(val id: String, val title: String, val artist: String, val duration: Double)
data class Album(val id: String, val name: String, val artist: String, val art: String?)
data class VideoItem(val id: Long, val uri: Uri, val name: String, val duration: Long)
data class StreamInfo(
    val url: String,
    val headers: Map<String, String>,
    val bitrate: Int,
    val source: String,
    val mime: String = "",
    val muxed: Boolean = false,
)

class ResolveError(message: String) : Exception(message)

fun fnv(s: String): Long {
    var h = 14695981039346656037UL
    for (b in s.toByteArray()) h = (h xor b.toUByte().toULong()) * 1099511628211UL
    return h.toLong()
}

fun fmtTime(sec: Double): String {
    val s = if (sec.isFinite() && sec > 0) sec.toInt() else 0
    val h = s / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

object Regions {
    val defaultCode: String get() = Locale.getDefault().country.ifEmpty { "IN" }
    val current: String get() = Settings.region.ifEmpty { defaultCode }
    val all: List<Pair<String, String>> by lazy {
        Locale.getISOCountries().map { it to name(it) }.filter { it.second.isNotBlank() && it.second != it.first }.sortedBy { it.second }
    }
    fun name(c: String): String = Locale("", c).displayCountry
    fun flag(c: String): String = c.uppercase().map { String(Character.toChars(127397 + it.code)) }.joinToString("")
    fun trendingQuery(c: String) = if (c == "IN") "new hindi punjabi song official video" else "new song official video ${name(c)}"
    fun albumQuery(c: String) = "popular albums ${name(c)}"
}

object MediaFormats {
    val audio = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "mka", "amr", "mid", "midi", "weba", "3gp", "wma", "ape")
    val video = setOf("mp4", "m4v", "mov", "mkv", "webm", "avi", "wmv", "flv", "ts", "m2ts", "mpg", "mpeg", "3gp", "ogv")
}
