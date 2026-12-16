package com.auralis.app

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLDecoder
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

    suspend fun post(url: String, body: JSONObject, headers: Map<String, String> = emptyMap(), timeoutMs: Long = 8000): JSONObject {
        val b = Request.Builder().url(url).post(body.toString().toRequestBody("application/json".toMediaType()))
        headers.forEach { (k, v) -> b.header(k, v) }
        return clientFor(timeoutMs).newCall(b.build()).awaitResponse().use { r ->
            val text = withContext(Dispatchers.IO) { r.body?.string() ?: "" }
            withContext(Dispatchers.Default) { try { JSONObject(text) } catch (e: Exception) { throw IOException("bad response (${r.code})") } }
        }
    }

    /** Ranged GET: true when the server answers 200/206. */
    suspend fun ranged(url: String, headers: Map<String, String>, range: String, timeoutMs: Long = 8000): Response? = try {
        val b = Request.Builder().url(url).header("Range", range); headers.forEach { (k, v) -> b.header(k, v) }
        clientFor(timeoutMs).newCall(b.build()).awaitResponse()
    } catch (e: Exception) { null }
}

// ───────────────────────── JSON helpers ─────────────────────────
fun Any?.dig(vararg path: Any): Any? {
    var c: Any? = this
    for (k in path) {
        c = when {
            k is String && c is JSONObject -> c.opt(k)
            k is Int && c is JSONArray -> if (k in 0 until c.length()) c.opt(k) else null
            else -> null
        }
        if (c == null || c === JSONObject.NULL) return null
    }
    return c
}

fun collect(j: Any?, key: String, out: MutableList<JSONObject>) {
    when (j) {
        is JSONObject -> {
            val ks = j.keys()
            while (ks.hasNext()) {
                val k = ks.next(); val v = j.opt(k)
                if (k == key && v is JSONObject) out.add(v) else collect(v, key, out)
            }
        }
        is JSONArray -> for (i in 0 until j.length()) collect(j.opt(i), key, out)
    }
}

fun parseDuration(s: String): Double = s.split(":").mapNotNull { it.toDoubleOrNull() }.fold(0.0) { a, b -> a * 60 + b }

/** Runs all jobs in parallel and returns the first one that succeeds (the others are cancelled). */
suspend fun <T : Any> race(jobs: List<suspend () -> T>): T = coroutineScope {
    val ch = Channel<T?>(jobs.size)
    val running = jobs.map { j ->
        launch { ch.send(try { j() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }) }
    }
    var result: T? = null
    repeat(jobs.size) { if (result == null) result = ch.receive() }
    running.forEach { it.cancel() }
    result ?: throw IOException("all sources failed")
}

// ───────────────────────── Visitor identity ─────────────────────────
object Visitor {
    private var value: String? = null
    private val lock = Mutex()
    suspend fun get(): String? = lock.withLock { value ?: fetch().also { value = it } }
    private suspend fun fetch(): String? = try {
        val html = Http.get("https://www.youtube.com/", mapOf("User-Agent" to ANDROID_BROWSER_UA), 6000)
        Regex("\"visitorData\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") }
    } catch (e: Exception) { null }
}
const val ANDROID_BROWSER_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"

// ───────────────────────── YouTube InnerTube ─────────────────────────
object IT {
    class Client(val name: String, val version: String, val ua: String, val source: String, val id: Int,
                 val extra: Map<String, Any> = emptyMap(), val thirdParty: Boolean = false)

    val androidVR = Client("ANDROID_VR", "1.65.10",
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip", "android_vr", 28,
        mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "osName" to "Android", "osVersion" to "12L", "androidSdkVersion" to 32))
    val androidVROld = Client("ANDROID_VR", "1.60.19",
        "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip", "android_vr_old", 28,
        mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "osName" to "Android", "osVersion" to "12L", "androidSdkVersion" to 32))
    val ios = Client("IOS", "20.10.4", "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)", "ios", 5,
        mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iPhone", "osVersion" to "18.3.2.22D82"))
    val tvEmbed = Client("TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", ANDROID_BROWSER_UA, "tv_embed", 85, emptyMap(), true)

    private fun webContext(name: String = "WEB", version: String = "2.20250310.01.00") =
        JSONObject().put("client", JSONObject().put("clientName", name).put("clientVersion", version).put("hl", "en").put("gl", Regions.current))

    /** Cheap check that a stream URL really answers (YouTube often hands out URLs that later return 403). */
    suspend fun probe(s: StreamInfo, timeoutMs: Long = 8000): Boolean {
        val r1 = Http.ranged(s.url, s.headers, "bytes=0-1", timeoutMs) ?: return false
        val code = r1.code
        val total = r1.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
        r1.close()
        if (code != 200 && code != 206) return false
        if (code != 206 || total == null || total <= 4096) return true
        // YouTube sometimes allows the first bytes and then refuses the rest: also ask for the LAST bytes.
        val r2 = Http.ranged(s.url, s.headers, "bytes=${total - 2}-${total - 1}", timeoutMs) ?: return false
        val ok = r2.code == 206; r2.close(); return ok
    }

    suspend fun player(id: String, c: Client): StreamInfo {
        val client = JSONObject().put("clientName", c.name).put("clientVersion", c.version).put("hl", "en").put("gl", Regions.current)
        c.extra.forEach { (k, v) -> client.put(k, v) }
        val vd = Visitor.get()
        if (vd != null) client.put("visitorData", vd)
        val ctx = JSONObject().put("client", client)
        if (c.thirdParty) ctx.put("thirdParty", JSONObject().put("embedUrl", "https://www.youtube.com/"))
        val body = JSONObject().put("context", ctx).put("videoId", id).put("contentCheckOk", true).put("racyCheckOk", true)
        val headers = mutableMapOf("User-Agent" to c.ua, "X-YouTube-Client-Name" to c.id.toString(), "X-YouTube-Client-Version" to c.version)
        if (vd != null) headers["X-Goog-Visitor-Id"] = vd
        val j = Http.post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", body, headers)
        val sd = j.optJSONObject("streamingData") ?: run {
            val st = j.dig("playabilityStatus", "status") as? String ?: "NO_DATA"
            val bot = (j.dig("playabilityStatus", "reason") as? String ?: "").lowercase().contains("not a bot")
            throw ResolveError("${c.source}: $st ${if (bot) "bot-check" else ""}".trim())
        }
        fun urlOf(f: JSONObject) = f.optString("url").takeIf { it.isNotEmpty() }   // ciphered formats have no "url": skipped
        val cands = mutableListOf<StreamInfo>()
        // 1) audio-only, best bitrate first (ExoPlayer plays both AAC/mp4 and Opus/webm)
        val adaptive = sd.optJSONArray("adaptiveFormats") ?: JSONArray()
        val audio = (0 until adaptive.length()).mapNotNull { adaptive.optJSONObject(it) }
            .filter { it.optString("mimeType").startsWith("audio/") && urlOf(it) != null }
            .sortedByDescending { it.optInt("bitrate") }
        for (f in audio) cands += StreamInfo(urlOf(f)!!, mapOf("User-Agent" to c.ua), f.optInt("bitrate"), c.source, f.optString("mimeType"))
        // 2) muxed mp4 (itag 18: 360p + AAC), which YouTube still serves without a PO token
        val muxedArr = sd.optJSONArray("formats") ?: JSONArray()
        val muxed = (0 until muxedArr.length()).mapNotNull { muxedArr.optJSONObject(it) }
            .filter { val m = it.optString("mimeType"); m.startsWith("video/mp4") && m.contains("mp4a") && urlOf(it) != null }
            .sortedBy { it.optInt("bitrate") }
        for (f in muxed) cands += StreamInfo(urlOf(f)!!, mapOf("User-Agent" to c.ua), f.optInt("bitrate"), c.source, f.optString("mimeType"), muxed = true)
        if (cands.isEmpty()) throw ResolveError("${c.source}: no direct audio url")
        for (cand in cands.take(3)) if (probe(cand)) return cand
        throw ResolveError("${c.source}: links rejected (403)")
    }

    /** Tracks of an album / playlist straight from YouTube. */
    suspend fun playlist(id: String): List<Hit> {
        val body = JSONObject().put("context", webContext()).put("browseId", "VL$id")
        val j = Http.post("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false", body)
        val items = mutableListOf<JSONObject>(); collect(j, "playlistVideoRenderer", items)
        val out = items.mapNotNull { it0 ->
            val vid = it0.optString("videoId").ifEmpty { return@mapNotNull null }
            val title = it0.dig("title", "runs", 0, "text") as? String ?: return@mapNotNull null
            val secs = it0.optString("lengthSeconds").toDoubleOrNull() ?: 0.0
            val artist = (it0.dig("shortBylineText", "runs", 0, "text") as? String ?: "").replace(" - Topic", "")
            Hit(vid, title, artist, secs)
        }
        if (out.isEmpty()) throw IOException("empty playlist")
        return out
    }

    /** Album / playlist search straight from YouTube. */
    suspend fun albums(q: String): List<Album> {
        val body = JSONObject().put("context", webContext()).put("query", q).put("params", "EgIQAw==")
        val j = Http.post("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", body, emptyMap(), 6000)
        val rows = mutableListOf<JSONObject>(); collect(j, "playlistRenderer", rows)
        val out = rows.mapNotNull { r ->
            val id = r.optString("playlistId").ifEmpty { return@mapNotNull null }
            val name = r.dig("title", "simpleText") as? String ?: return@mapNotNull null
            val artist = (r.dig("shortBylineText", "runs", 0, "text") as? String ?: "").replace(" - Topic", "")
            var art = r.dig("thumbnails", 0, "thumbnails", 0, "url") as? String
            if (art != null && art.startsWith("//")) art = "https:$art"
            Album(id, name, artist, art)
        }
        if (out.isEmpty()) throw IOException("no albums")
        return out
    }

    /** YouTube Music charts for the user's region. */
    suspend fun charts(): List<Hit> {
        val ctx = JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20250310.01.00").put("hl", "en").put("gl", Regions.current))
        val body = JSONObject().put("context", ctx).put("browseId", "FEmusic_charts")
        val j = Http.post("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", body, mapOf("Origin" to "https://music.youtube.com"))
        val out = mutableListOf<Hit>(); val seen = HashSet<String>()
        fun add(id: String?, title: String?, artist: String?) {
            if (id == null || title.isNullOrEmpty() || !seen.add(id)) return
            out += Hit(id, title, (artist ?: "").replace(" - Topic", ""), 0.0)
        }
        val rows = mutableListOf<JSONObject>(); collect(j, "musicResponsiveListItemRenderer", rows)
        for (r in rows) add(r.dig("playlistItemData", "videoId") as? String,
            r.dig("flexColumns", 0, "musicResponsiveListItemFlexColumnRenderer", "text", "runs", 0, "text") as? String,
            r.dig("flexColumns", 1, "musicResponsiveListItemFlexColumnRenderer", "text", "runs", 0, "text") as? String)
        val tiles = mutableListOf<JSONObject>(); collect(j, "musicTwoRowItemRenderer", tiles)
        for (r in tiles) {
            val runs = r.dig("subtitle", "runs") as? JSONArray
            val artist = (if ((runs?.length() ?: 0) > 2) runs?.optJSONObject(2) else runs?.optJSONObject(0))?.optString("text")
            add(r.dig("navigationEndpoint", "watchEndpoint", "videoId") as? String, r.dig("title", "runs", 0, "text") as? String, artist)
        }
        if (out.size < 5) throw IOException("charts unavailable")
        return out.take(50)
    }

    class Channel(val name: String, val thumb: String?, val subs: Long, val verified: Boolean)
    fun normalize(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun parseSubs(text: String): Long {
        val l = text.lowercase().replace(",", "")
        val m = Regex("([\\d.]+)\\s*([kmb]?)\\s*subscribers").find(l) ?: return 0
        val n = m.groupValues[1].toDoubleOrNull() ?: return 0
        val mult = when (m.groupValues[2]) { "k" -> 1e3; "m" -> 1e6; "b" -> 1e9; else -> 1.0 }
        return (n * mult).toLong()
    }
    fun cleanArtistName(n: String): String {
        var s = n.replace(" - Topic", "")
        for (w in listOf(" Official", " VEVO", " Vevo", " Music", " Channel")) if (s.endsWith(w) && s.length > w.length + 2) s = s.dropLast(w.length)
        return s.trim()
    }
    /** ONE channel per search: the verified / biggest channel whose name really matches. */
    suspend fun bestChannel(q: String): Channel {
        val all = channels(q); val key = normalize(q)
        val noise = listOf("topic", "nation", "fans", "fan club", "lyrics", "lyrical", "status", "edits", "zone", "hub", "worldwide", "songs")
        val good = all.filter { c -> val n = c.name.lowercase(); noise.none { n.contains(it) } && normalize(c.name).contains(key) }
        fun score(c: Channel) = (if (normalize(cleanArtistName(c.name)) == key) 4e12 else 0.0) + (if (c.verified) 2e12 else 0.0) + c.subs
        return (good.ifEmpty { all }).maxByOrNull { score(it) } ?: throw IOException("no channel")
    }
    suspend fun channels(q: String): List<Channel> {
        val body = JSONObject().put("context", webContext()).put("query", q).put("params", "EgIQAg==")
        val j = Http.post("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", body, emptyMap(), 6000)
        val rows = mutableListOf<JSONObject>(); collect(j, "channelRenderer", rows)
        val out = rows.mapNotNull { r ->
            val name = r.dig("title", "simpleText") as? String ?: return@mapNotNull null
            val thumbs = r.dig("thumbnail", "thumbnails") as? JSONArray
            var s = thumbs?.let { a -> a.optJSONObject(maxOf(a.length() - 1, 0)) }?.optString("url")?.ifEmpty { null }
            if (s != null && s.startsWith("//")) s = "https:$s"
            val subsText = listOf(r.dig("subscriberCountText", "simpleText"), r.dig("videoCountText", "simpleText")).filterIsInstance<String>().joinToString(" ")
            val badges = r.opt("ownerBadges")?.toString() ?: ""
            Channel(name, s, parseSubs(subsText), badges.contains("VERIFIED") || badges.contains("OFFICIAL_ARTIST"))
        }
        if (out.isEmpty()) throw IOException("no channels")
        return out
    }

    suspend fun search(q: String, params: String = "EgIQAQ=="): List<Hit> {
        val body = JSONObject().put("context", webContext()).put("query", q).put("params", params)
        val j = Http.post("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", body, emptyMap(), 6000)
        val sections = j.dig("contents", "twoColumnSearchResultsRenderer", "primaryContents", "sectionListRenderer", "contents") as? JSONArray
        val out = mutableListOf<Hit>()
        for (i in 0 until (sections?.length() ?: 0)) {
            val items = sections!!.opt(i).dig("itemSectionRenderer", "contents") as? JSONArray ?: continue
            for (k in 0 until items.length()) {
                val v = items.opt(k)
                val id = v.dig("videoRenderer", "videoId") as? String ?: continue
                val title = v.dig("videoRenderer", "title", "runs", 0, "text") as? String ?: continue
                val len = v.dig("videoRenderer", "lengthText", "simpleText") as? String ?: continue
                val artist = (v.dig("videoRenderer", "ownerText", "runs", 0, "text") as? String ?: "Unknown").replace(" - Topic", "")
                out += Hit(id, title, artist, parseDuration(len))
            }
        }
        if (out.isEmpty()) throw IOException("no results")
        return out
    }
}

// ───────────────────────── Piped (public API instances, raced in parallel) ─────────────────────────
object Piped {
    private var instances = mutableListOf("https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://api.piped.private.coffee",
        "https://pipedapi.leptons.xyz", "https://pipedapi.nosebs.ru", "https://pipedapi.reallyaweso.me")
    private var discovered = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun list(): List<String> {
        if (!discovered) { discovered = true; scope.launch { discover() } }   // never blocks the first request
        return instances.toList()
    }
    private suspend fun discover() {
        try {
            val arr = JSONArray(Http.get("https://piped-instances.kavin.rocks/"))
            val top = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .sortedByDescending { it.optDouble("uptime_24h", 0.0) }.take(6).map { it.optString("api_url") }.filter { it.startsWith("http") }
            instances = (top + instances).distinct().toMutableList()
        } catch (_: Exception) {}
    }
    private fun promote(base: String) { if (instances.remove(base)) instances.add(0, base) }

    private suspend fun get(path: String, query: String = ""): JSONObject {
        val all = list(); var last: Exception = IOException("no piped instance")
        for (chunk in all.chunked(3)) {   // 3 instances at a time, first answer wins
            try {
                val (base, json) = race(chunk.map { b -> suspend { b to JSONObject(Http.get("$b$path$query", emptyMap(), 6000)) } })
                promote(base); return json
            } catch (e: Exception) { last = e }
        }
        throw last
    }
    private fun vid(url: String?) = url?.substringAfter("v=", "")?.substringBefore('&')?.ifEmpty { null }

    suspend fun search(q: String): List<Hit> {
        val r = get("/search", "?q=${java.net.URLEncoder.encode(q, "UTF-8")}&filter=music_songs")
        val items = r.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }.filter { it.optString("type") == "stream" }.mapNotNull { i ->
            val id = vid(i.optString("url")) ?: return@mapNotNull null
            val d = i.optDouble("duration", 0.0); if (d <= 0) return@mapNotNull null
            Hit(id, i.optString("title", "Unknown"), i.optString("uploaderName", "Unknown").replace(" - Topic", ""), d)
        }
    }
    suspend fun albums(q: String): List<Album> {
        val r = get("/search", "?q=${java.net.URLEncoder.encode(q, "UTF-8")}&filter=music_albums")
        val items = r.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }.mapNotNull { i ->
            val id = i.optString("url").substringAfter("list=", "").substringBefore('&').ifEmpty { return@mapNotNull null }
            Album(id, i.optString("name").ifEmpty { i.optString("title", "Album") }, i.optString("uploaderName").replace(" - Topic", ""), i.optString("thumbnail").ifEmpty { null })
        }
    }
    suspend fun albumTracks(id: String): List<Hit> {
        val r = get("/playlists/$id"); val items = r.optJSONArray("relatedStreams") ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }.mapNotNull { i ->
            val v = vid(i.optString("url")) ?: return@mapNotNull null
            val d = i.optDouble("duration", 0.0); if (d <= 0) return@mapNotNull null
            Hit(v, i.optString("title", "Unknown"), i.optString("uploaderName").replace(" - Topic", ""), d)
        }
    }
    suspend fun stream(id: String): StreamInfo {
        val r = get("/streams/$id"); val a = r.optJSONArray("audioStreams") ?: throw IOException("no streams")
        val best = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.maxByOrNull { it.optInt("bitrate") } ?: throw IOException("no audio")
        return StreamInfo(best.optString("url"), emptyMap(), best.optInt("bitrate"), "piped", best.optString("mimeType"))
    }
}

// ───────────────────────── Optional own server (yt-dlp on a PC) ─────────────────────────
object ServerConfig {
    val base: String? get() = Settings.serverURL.trim().trimEnd('/').ifEmpty { null }
    fun audioURL(id: String): String? = base?.let { "$it/audio?id=$id" }
}

// ───────────────────────── Stream resolver ─────────────────────────
class ResolveJob(val name: String, val run: suspend () -> StreamInfo)

/** First verified stream wins. A global deadline stops dead sources from delaying the fallback. */
suspend fun firstWorking(jobs: List<ResolveJob>, timeoutMs: Long): Pair<StreamInfo?, List<String>> = coroutineScope {
    val ch = Channel<Pair<StreamInfo?, String?>>(jobs.size)
    val running = jobs.map { j ->
        launch {
            try { ch.send(j.run() to null) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { ch.send(null to (e.message ?: j.name)) }
        }
    }
    val notes = mutableListOf<String>()
    var found: StreamInfo? = null
    withTimeoutOrNull(timeoutMs) {
        repeat(jobs.size) {
            if (found == null) {
                val (s, n) = ch.receive()
                if (s != null) found = s else if (n != null) notes += n
            }
        }
    }
    running.forEach { it.cancel() }
    found to notes
}

object Resolver {
    private val cache = HashMap<String, Pair<StreamInfo, Long>>()
    private val bad = HashMap<String, MutableSet<String>>()
    @Volatile var lastReport = ""; private set

    suspend fun stream(id: String, fresh: Boolean = false): StreamInfo {
        if (!fresh) synchronized(cache) { cache[id] }?.let { if (System.currentTimeMillis() - it.second < 3 * 3600_000L) return it.first }
        val skip = synchronized(bad) { bad[id]?.toSet() ?: emptySet() }
        val notes = mutableListOf<String>()
        for (round in 0 until 2) {   // round 2 ignores the "bad" list so a temporary failure never blocks a source forever
            val useSkip = if (round == 0) skip else emptySet()
            val jobs = mutableListOf<ResolveJob>()
            fun add(name: String, run: suspend () -> StreamInfo) { if (name !in useSkip) jobs += ResolveJob(name, run) }
            ServerConfig.audioURL(id)?.let { u ->
                add("server") {
                    val s = StreamInfo(u, emptyMap(), 0, "server")
                    if (!IT.probe(s, 25000)) throw ResolveError("server: unreachable or YouTube refused it (check the PC)")
                    s
                }
            }
            add("android_vr") { IT.player(id, IT.androidVR) }
            add("android_vr_old") { IT.player(id, IT.androidVROld) }
            add("ios") { IT.player(id, IT.ios) }
            add("tv_embed") { IT.player(id, IT.tvEmbed) }
            add("piped") {
                val s = Piped.stream(id)
                if (!IT.probe(s)) throw ResolveError("piped: links rejected")
                s
            }
            if (jobs.isEmpty()) continue
            val (s, n) = firstWorking(jobs, if (ServerConfig.base == null) 12000 else 30000)
            notes += n
            if (s != null) { synchronized(cache) { cache[id] = s to System.currentTimeMillis() }; lastReport = ""; return s }
            if (useSkip.isEmpty()) break   // nothing was skipped: a second round would repeat the same requests
        }
        synchronized(bad) { bad.remove(id) }
        lastReport = notes.distinct().joinToString(" | ")
        throw ResolveError(lastReport.ifEmpty { "no source answered" })
    }
    fun reset() { synchronized(cache) { cache.clear() }; synchronized(bad) { bad.clear() } }
    fun markBad(id: String, source: String) { synchronized(bad) { bad.getOrPut(id) { mutableSetOf() }.add(source) }; synchronized(cache) { cache.remove(id) } }
    /** The cached stream for this song just failed during playback: remember which source it came from and forget it. */
    fun failed(id: String) {
        val src = synchronized(cache) { cache[id]?.first?.source }
        if (src != null) markBad(id, src) else invalidate(id)
    }
    fun invalidate(id: String) { synchronized(cache) { cache.remove(id) } }
    suspend fun prefetch(id: String) { try { stream(id) } catch (_: Exception) {} }
}

// ───────────────────────── Catalog: search / albums with cache + fallbacks ─────────────────────────
object Catalog {
    private val cache = HashMap<String, Pair<Long, List<Track>>>()
    private fun cached(key: String, ttlMs: Long) = synchronized(cache) { cache[key] }?.takeIf { System.currentTimeMillis() - it.first < ttlMs }?.second
    private fun put(key: String, v: List<Track>) { synchronized(cache) { cache[key] = System.currentTimeMillis() to v } }
    private val noiseWords = listOf("jukebox", "mashup", "nonstop", "non stop", "full album", "playlist", "podcast", "interview", "reaction", "trailer", "teaser", "live stream", "karaoke", "status")

    suspend fun search(q: String): List<Track> {
        val key = q + "|" + Regions.current
        cached(key, 600_000)?.let { return it }
        var hits = try { race(listOf<suspend () -> List<Hit>>({ IT.search(q) }, { Piped.search(q).also { if (it.isEmpty()) throw IOException() } })) } catch (e: Exception) { emptyList() }
        hits = hits.filter { it.duration in 30.0..900.0 }.distinctBy { it.id }
        if (hits.isEmpty()) throw IOException("no results")
        return hits.map { Track.online(it) }.also { put(key, it) }
    }

    private fun mentions(h: Hit, name: String): Boolean {
        val key = IT.normalize(name); val text = IT.normalize(h.title + " " + h.artist)
        if (key.length <= 6) return (h.title + " " + h.artist).lowercase().split(Regex("[^\\p{L}\\p{N}]+")).contains(key)   // short names: whole word only
        return text.contains(key)
    }

    /** ALL the artist's songs YouTube knows (many searches), mixed new / popular / old. */
    suspend fun artistSongs(name: String): List<Track> {
        val key = "artistpool|" + name.lowercase()
        cached(key, 3_600_000)?.let { return it }
        val qs = listOf("$name songs", "$name new song", "$name official video", "$name hit songs", "$name audio",
            "$name latest song", "$name all songs", "$name best songs", "$name old songs", "$name jukebox songs")
        val results = coroutineScope { qs.map { q -> async { try { IT.search(q) } catch (e: Exception) { emptyList() } } }.map { it.await() } }
        val merged = mutableListOf<Hit>(); var idx = 0
        while (true) {   // round robin: first screen mixes new, popular and old songs
            var any = false
            for (r in results) if (idx < r.size) { merged += r[idx]; any = true }
            if (!any) break; idx++
        }
        val noise = listOf("jukebox", "mashup", "nonstop", "non stop", "full album", "podcast", "interview", "reaction", "trailer", "teaser", "karaoke", "status")
        val t = merged.distinctBy { it.id }.filter { h -> h.duration in 90.0..600.0 && mentions(h, name) && noise.none { h.title.lowercase().contains(it) } }.map { Track.online(it) }
        if (t.isEmpty()) throw IOException("no songs")
        put(key, t); return t
    }

    /** What is trending now: most watched songs uploaded THIS WEEK; charts / plain search only as fallbacks. */
    suspend fun trending(query: String): List<Track> {
        val key = "trend|" + Regions.current
        cached(key, 1_800_000)?.let { return it }
        try {
            val hits = IT.search(query, "CAMSBAgDEAE=")   // sorted by views, uploaded this week, videos only
            val good = hits.distinctBy { it.id }.filter { h -> h.duration in 90.0..600.0 && noiseWords.none { h.title.lowercase().contains(it) } }
            if (good.size >= 6) return good.map { Track.online(it) }.also { put(key, it) }
        } catch (_: Exception) {}
        try { return IT.charts().map { Track.online(it) }.also { put(key, it) } } catch (_: Exception) {}
        return search(query)
    }

    suspend fun albums(q: String): List<Album> =
        try { race(listOf<suspend () -> List<Album>>({ IT.albums(q) }, { Piped.albums(q).also { if (it.isEmpty()) throw IOException() } })) } catch (e: Exception) { emptyList() }

    suspend fun albumTracks(id: String): List<Track> {
        try { return IT.playlist(id).map { Track.online(it) } } catch (_: Exception) {}
        return try { Piped.albumTracks(id).map { Track.online(it) } } catch (e: Exception) { emptyList() }
    }

    /** Last-resort FULL-LENGTH source (Audius) when YouTube sources are unreachable. */
    suspend fun audius(q: String): List<Track> = try {
        val u = "https://api.audius.co/v1/tracks/search?app_name=Auralis&query=${java.net.URLEncoder.encode(q, "UTF-8")}"
        val data = JSONObject(Http.get(u)).optJSONArray("data") ?: JSONArray()
        (0 until data.length()).mapNotNull { data.optJSONObject(it) }.map { t ->
            Track(fnv(t.optString("id")), t.optString("title"), t.optJSONObject("user")?.optString("name") ?: "Unknown", "Auralis", t.optDouble("duration", 0.0),
                "https://api.audius.co/v1/tracks/${t.optString("id")}/stream?app_name=Auralis", t.optJSONObject("artwork")?.optString("480x480")?.ifEmpty { null })
        }
    } catch (e: Exception) { emptyList() }

    suspend fun audiusFor(title: String, artist: String): String? {
        val clean = title.replace(Regex("\\(.*?\\)|\\[.*?\\]"), "").trim()
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim()
        val found = audius("$clean $artist").firstOrNull { norm(it.title).let { x -> val y = norm(clean); x.length >= 3 && y.length >= 3 && (x.contains(y) || y.contains(x)) } }
        return found?.uri
    }
}
