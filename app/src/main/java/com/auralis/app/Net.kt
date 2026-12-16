package com.auralis.app

import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// ───────────────────────── HTTP helpers ─────────────────────────
object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).followRedirects(true)
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES)).build()

    suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { c ->
        c.invokeOnCancellation { try { cancel() } catch (_: Exception) {} }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (c.isActive) c.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) { if (c.isActive) c.resume(response) else response.close() }
        })
    }

    private fun clientFor(ms: Long) = client.newBuilder().callTimeout(ms, TimeUnit.MILLISECONDS).build()

    suspend fun get(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Long = 8000): String {
        val b = Request.Builder().url(url); headers.forEach { (k, v) -> b.header(k, v) }
        return clientFor(timeoutMs).newCall(b.build()).awaitResponse().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            withContext(Dispatchers.IO) { r.body?.string() ?: "" }
        }
    }

}

// ───────────────────────── YouTube Data API v3 (official) ─────────────────────────
object YouTube {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, JSONArray>()

    private suspend fun items(path: String): List<JSONObject> {
        val key = Settings.apiKey.trim()
        if (key.isEmpty()) throw IOException("Add your YouTube API key in Settings > YouTube API key.")
        val arr = cache[path] ?: try {
            JSONObject(Http.get("https://www.googleapis.com/youtube/v3/$path&key=${enc(key)}", emptyMap(), 12000))
                .optJSONArray("items") ?: JSONArray()
        } catch (e: IOException) {
            throw IOException("YouTube request failed (${e.message}). Check your connection, API key and daily quota.")
        }.also { cache[path] = it }
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun thumb(sn: JSONObject?): String? =
        sn?.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url")
    private fun text(sn: JSONObject, k: String) =
        android.text.Html.fromHtml(sn.optString(k), android.text.Html.FROM_HTML_MODE_LEGACY).toString()

    private fun track(id: String, sn: JSONObject, seconds: Double = 0.0, channelKey: String = "channelTitle") =
        Track.online(Hit(id, text(sn, "title"), text(sn, channelKey).replace(" - Topic", ""), seconds, thumb(sn)))

    suspend fun search(q: String): List<Track> =
        items("search?part=snippet&type=video&videoEmbeddable=true&videoCategoryId=10&maxResults=25&q=${enc(q)}").mapNotNull {
            val id = it.optJSONObject("id")?.optString("videoId") ?: return@mapNotNull null
            track(id, it.optJSONObject("snippet") ?: return@mapNotNull null)
        }
    suspend fun trending(): List<Track> =
        items("videos?part=snippet,contentDetails&chart=mostPopular&videoCategoryId=10&maxResults=30&regionCode=${Regions.current}").mapNotNull {
            val d = try { java.time.Duration.parse(it.optJSONObject("contentDetails")?.optString("duration") ?: "").seconds.toDouble() } catch (e: Exception) { 0.0 }
            track(it.optString("id"), it.optJSONObject("snippet") ?: return@mapNotNull null, d)
        }
    suspend fun playlists(q: String): List<Album> =
        items("search?part=snippet&type=playlist&maxResults=12&q=${enc(q)}").mapNotNull {
            val id = it.optJSONObject("id")?.optString("playlistId") ?: return@mapNotNull null
            val sn = it.optJSONObject("snippet") ?: return@mapNotNull null
            Album(id, text(sn, "title"), text(sn, "channelTitle"), thumb(sn))
        }
    suspend fun playlistTracks(id: String): List<Track> =
        items("playlistItems?part=snippet&maxResults=50&playlistId=${enc(id)}").mapNotNull {
            val sn = it.optJSONObject("snippet") ?: return@mapNotNull null
            val v = sn.optJSONObject("resourceId")?.optString("videoId") ?: return@mapNotNull null
            if (!sn.has("videoOwnerChannelTitle")) null else track(v, sn, channelKey = "videoOwnerChannelTitle")
        }
    suspend fun artistPhoto(name: String): String? =
        if (Settings.apiKey.isBlank()) Tube.channelPhoto(name) else items("search?part=snippet&type=channel&maxResults=1&q=${enc(name)}").firstOrNull()?.let { thumb(it.optJSONObject("snippet")) }
}

object Resolver {
    val lastReport = ""
    fun reset() {}
    /** YouTube songs never go through the audio service; they open in YouTube's own player. */
    fun stream(id: String): StreamInfo = throw IOException("Open this song in the YouTube player ($id)")
}

object Catalog {
    private val free get() = Settings.apiKey.isBlank()   // no key: work like iOS
    suspend fun search(q: String) = if (free) Tube.search(q) else YouTube.search(q)
    suspend fun trending() = if (free) Tube.trending() else YouTube.trending()
    suspend fun artistSongs(name: String) = if (free) Tube.artistSongs(name) else YouTube.search("$name songs")
    suspend fun albums(q: String): List<Album> = try { if (free) Tube.albums("$q album") else YouTube.playlists("$q album") } catch (e: Exception) { emptyList() }
    suspend fun popularAlbums(): List<Album> = albums("top songs ${Regions.name(Regions.current)}")
    suspend fun albumTracks(id: String): List<Track> = try { if (free) Tube.playlistTracks(id) else YouTube.playlistTracks(id) } catch (e: Exception) { emptyList() }
}
