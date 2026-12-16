package com.auralis.app

import com.auralis.app.Http.awaitResponse
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Key-free search and browsing, ported from the iOS app (YouTube's unofficial web endpoints). */
object Tube {
    private suspend fun post(path: String, extra: JSONObject): JSONObject {
        val client = JSONObject().put("clientName", "WEB").put("clientVersion", "2.20250310.01.00").put("hl", "en").put("gl", Regions.current)
        val body = extra.put("context", JSONObject().put("client", client)).toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("https://www.youtube.com/youtubei/v1/$path?prettyPrint=false").post(body).build()
        return Http.client.newCall(req).awaitResponse().use { r ->
            if (!r.isSuccessful) throw IOException("YouTube request failed (HTTP ${r.code})")
            withContext(Dispatchers.IO) { JSONObject(r.body?.string() ?: "{}") }
        }
    }
    private fun find(node: Any?, key: String, out: MutableList<JSONObject> = mutableListOf()): List<JSONObject> {
        if (node is JSONObject) node.keys().forEach { k -> val v = node.opt(k); if (k == key && v is JSONObject) out.add(v) else find(v, key, out) }
        if (node is JSONArray) for (i in 0 until node.length()) find(node.opt(i), key, out)
        return out
    }
    private fun text(o: JSONObject?): String = o?.optString("simpleText")?.takeIf { it.isNotEmpty() }
        ?: o?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""
    private fun seconds(s: String) = s.split(":").fold(0) { a, p -> a * 60 + (p.trim().toIntOrNull() ?: 0) }.toDouble()
    private fun art(id: String) = "https://i.ytimg.com/vi/$id/mqdefault.jpg"

    private fun videos(j: JSONObject, key: String): List<Track> = find(j, key).mapNotNull { v ->
        val id = v.optString("videoId"); val title = text(v.optJSONObject("title"))
        val length = text(v.optJSONObject("lengthText"))
        if (id.isEmpty() || title.isEmpty() || length.isEmpty()) return@mapNotNull null
        val by = text(v.optJSONObject("ownerText") ?: v.optJSONObject("shortBylineText")).replace(" - Topic", "")
        Track.online(Hit(id, title, by, seconds(length), art(id)))
    }.distinctBy { it.id }

    private suspend fun query(q: String, params: String) = post("search", JSONObject().put("query", q).put("params", params))

    suspend fun search(q: String, params: String = "EgIQAQ=="): List<Track> =
        videos(query(q, params), "videoRenderer").filter { it.duration in 30.0..900.0 }

    private val noise = listOf("jukebox", "mashup", "nonstop", "non stop", "full album", "podcast", "interview", "reaction", "trailer", "teaser", "karaoke")
    private fun songs(list: List<Track>) = list.filter { t -> t.duration in 90.0..600.0 && noise.none { t.title.lowercased().contains(it) } }

    /** Most viewed this week, with a plain search as the fallback. */
    suspend fun trending(): List<Track> {
        val q = "${Regions.name(Regions.current)} songs"
        val week = songs(search(q, "CAMSBAgDEAE="))
        return if (week.size >= 6) week else search("trending $q")
    }
    /** Many searches, mixed round robin, like iOS. */
    suspend fun artistSongs(name: String): List<Track> = coroutineScope {
        val lists = listOf("songs", "new song", "official video", "hit songs", "latest song", "best songs", "old songs")
            .map { s -> async { try { search("$name $s") } catch (e: IOException) { emptyList() } } }.awaitAll()
        val mixed = (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
        songs(mixed.distinctBy { it.id }).filter { (it.title + " " + it.artist).contains(name, ignoreCase = true) }
    }
    suspend fun albums(q: String): List<Album> {
        val j = query(q, "EgIQAw==")
        val old = find(j, "playlistRenderer").mapNotNull { p ->
            val id = p.optString("playlistId"); if (id.isEmpty()) return@mapNotNull null
            val first = find(p, "navigationEndpoint").firstNotNullOfOrNull { it.optJSONObject("watchEndpoint")?.optString("videoId") }
            Album(id, text(p.optJSONObject("title")), text(p.optJSONObject("shortBylineText")), first?.let { art(it) })
        }
        val new = find(j, "lockupViewModel").mapNotNull { p ->
            val id = p.optString("contentId"); if (!p.optString("contentType").contains("PLAYLIST")) return@mapNotNull null
            val title = find(p, "lockupMetadataViewModel").firstOrNull()?.optJSONObject("title")?.optString("content") ?: return@mapNotNull null
            val image = find(p, "thumbnailViewModel").firstOrNull()?.optJSONObject("image")?.optJSONArray("sources")?.optJSONObject(0)?.optString("url")
            Album(id, title, "YouTube", image)
        }
        return (old + new).distinctBy { it.id }.take(12)
    }
    suspend fun playlistTracks(id: String): List<Track> = videos(post("browse", JSONObject().put("browseId", "VL$id")), "playlistVideoRenderer")
    suspend fun channelPhoto(name: String): String? {
        val c = find(query(name, "EgIQAg=="), "channelRenderer").firstOrNull() ?: return null
        val list = c.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return null
        val url = list.optJSONObject(list.length() - 1)?.optString("url") ?: return null
        return if (url.startsWith("//")) "https:$url" else url
    }
}
