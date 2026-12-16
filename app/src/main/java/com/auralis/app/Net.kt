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

// ───────────────────────── Audius (open music service with a public API) ─────────────────────────
object Audius {
    private const val BASE = "https://api.audius.co/v1"
    private const val APP = "app_name=Auralis"

    fun streamUrl(id: String) = "$BASE/tracks/$id/stream?$APP"
    fun downloadUrl(id: String) = "$BASE/tracks/$id/download?$APP"
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun list(path: String, query: String = ""): List<JSONObject> {
        val text = Http.get("$BASE$path?$APP$query", emptyMap(), 12000)
        val data = JSONObject(text).optJSONArray("data") ?: JSONArray()
        return (0 until data.length()).mapNotNull { data.optJSONObject(it) }
    }
    private fun image(o: JSONObject, key: String): String? =
        o.optJSONObject(key)?.optString("480x480")?.takeIf { it.isNotEmpty() }

    private fun track(o: JSONObject): Track? {
        val id = o.optString("id")
        if (id.isEmpty() || o.optBoolean("is_stream_gated", false)) return null
        return Track.online(Hit(id, o.optString("title", "Unknown"), o.optJSONObject("user")?.optString("name") ?: "Unknown",
            o.optDouble("duration", 0.0), image(o, "artwork"),
            o.optBoolean("is_downloadable", false) && !o.optBoolean("is_download_gated", false)))
    }
    private fun album(o: JSONObject): Album? {
        val id = o.optString("id")
        if (id.isEmpty()) return null
        return Album(id, o.optString("playlist_name", "Album"), o.optJSONObject("user")?.optString("name") ?: "", image(o, "artwork"))
    }

    suspend fun search(q: String) = list("/tracks/search", "&query=${enc(q)}").mapNotNull { track(it) }
    suspend fun trending() = list("/tracks/trending", "&time=week").mapNotNull { track(it) }
    suspend fun searchAlbums(q: String) = list("/playlists/search", "&query=${enc(q)}").mapNotNull { album(it) }
    suspend fun trendingAlbums() = list("/playlists/trending").mapNotNull { album(it) }
    suspend fun playlistTracks(id: String) = list("/playlists/$id/tracks").mapNotNull { track(it) }
    suspend fun artist(name: String): JSONObject? {
        val users = list("/users/search", "&query=${enc(name)}")
        return users.firstOrNull { it.optString("name").equals(name, true) }
    }
    suspend fun artistPhoto(name: String): String? = artist(name)?.let { image(it, "profile_picture") }
    suspend fun artistTracks(name: String): List<Track> {
        val id = artist(name)?.optString("id") ?: return emptyList()
        return list("/users/$id/tracks", "&limit=100").mapNotNull { track(it) }
    }
}

// ───────────────────────── Stream address ─────────────────────────
object Resolver {
    val lastReport = ""
    fun stream(id: String) = StreamInfo(Audius.streamUrl(id), emptyMap(), 0, "audius")
    fun reset() {}
}

// ───────────────────────── Catalog used by the screens ─────────────────────────
object Catalog {
    suspend fun search(q: String): List<Track> = Audius.search(q)
    suspend fun trending(): List<Track> = Audius.trending()
    suspend fun artistSongs(name: String): List<Track> = Audius.artistTracks(name)
    suspend fun albums(q: String): List<Album> = try { Audius.searchAlbums(q) } catch (e: Exception) { emptyList() }
    suspend fun popularAlbums(): List<Album> = try { Audius.trendingAlbums() } catch (e: Exception) { emptyList() }
    suspend fun albumTracks(id: String): List<Track> = try { Audius.playlistTracks(id) } catch (e: Exception) { emptyList() }
}
