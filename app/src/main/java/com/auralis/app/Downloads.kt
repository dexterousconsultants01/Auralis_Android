package com.auralis.app

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import android.content.Context
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File
import java.io.IOException

@Serializable
data class DownloadedItem(val yt: String, val title: String, val artist: String, val duration: Double, val file: String, val art: String? = null)

/** Highest-bitrate audio available, saved in the app's Music folder. Plays offline and instantly. */
object Downloads {
    private lateinit var dir: File
    private val index get() = File(dir, "index.json")
    var items by mutableStateOf<List<DownloadedItem>>(emptyList()); private set
    val progress = mutableStateMapOf<String, Float>()
    var lastError by mutableStateOf<String?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)   // at most two at once: more made YouTube refuse some of them
    private const val CHUNK = 9_437_184L

    fun init(ctx: Context) {
        if (::dir.isInitialized) return
        dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: ctx.filesDir, "Auralis Downloads").also { it.mkdirs() }
        items = try { AppJson.decodeFromString<List<DownloadedItem>>(index.readText()).filter { File(dir, it.file).exists() } } catch (e: Exception) { emptyList() }
    }
    private fun save() { try { index.writeText(AppJson.encodeToString(items)) } catch (_: Exception) {} }
    fun isDownloaded(yt: String) = items.any { it.yt == yt }
    fun localUri(yt: String): String? = items.firstOrNull { it.yt == yt }?.let { File(dir, it.file) }?.takeIf { it.exists() }?.let { android.net.Uri.fromFile(it).toString() }
    fun track(i: DownloadedItem) = Track(fnv(i.yt), i.title, i.artist, "Downloads", i.duration, android.net.Uri.fromFile(File(dir, i.file)).toString(),
        i.art?.let { android.net.Uri.fromFile(File(dir, it)).toString() } ?: Track.ytThumb(i.yt), i.yt)
    val tracks get() = items.map { track(it) }
    fun sizeBytes() = dir.listFiles()?.sumOf { it.length() } ?: 0L

    fun download(t: Track) {
        val yt = t.yt ?: return
        if (progress.containsKey(yt) || isDownloaded(yt)) return
        progress[yt] = 0f
        scope.launch { gate.withPermit { doDownload(t, yt) } }
    }
    fun downloadAll(list: List<Track>) { scope.launch { for (t in list) { if (t.yt != null && !isDownloaded(t.yt)) { withContext(Dispatchers.Main) { download(t) }; delay(300) } } } }

    private suspend fun doDownload(t: Track, yt: String) {
        var reason = ""
        try {
            for (attempt in 0 until 4) {
                try {
                    val s = Resolver.stream(yt, fresh = attempt > 0)
                    val ext = when { s.muxed -> "mp4"; s.mime.contains("webm") -> "webm"; else -> "m4a" }
                    val name = "$yt.$ext"; val tmp = File(dir, "$name.part"); val dest = File(dir, name)
                    fetch(s, tmp) { p -> if (p - (progress[yt] ?: 0f) >= 0.02f) progress[yt] = p }
                    dest.delete(); if (!tmp.renameTo(dest)) throw IOException("could not save file")
                    var art: String? = null
                    try { File(dir, "$yt.jpg").writeBytes(Http.client.newCall(Request.Builder().url(Track.ytThumb(yt)).build()).execute().use { it.body!!.bytes() }); art = "$yt.jpg" } catch (_: Exception) {}
                    withContext(Dispatchers.Main) {
                        items = listOf(DownloadedItem(yt, t.title, t.artist, t.duration, name, art)) + items.filterNot { it.yt == yt }
                        save()
                    }
                    return
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { reason = e.message ?: e.javaClass.simpleName; delay(900L * (attempt + 1)) }
            }
            lastError = "Download failed for “${t.title}” (${reason.take(100)})"
        } finally { progress.remove(yt) }
    }

    /** Downloads in 9 MB ranged chunks (the way YouTube apps do), which avoids throttling of long single requests. */
    private suspend fun fetch(s: StreamInfo, out: File, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        out.delete()
        var offset = 0L; var total = -1L
        out.outputStream().buffered().use { os ->
            while (total < 0 || offset < total) {
                ensureActive()
                val b = Request.Builder().url(s.url).header("Range", "bytes=$offset-${offset + CHUNK - 1}")
                s.headers.forEach { (k, v) -> b.header(k, v) }
                Http.client.newCall(b.build()).execute().use { r ->
                    if (r.code != 206 && r.code != 200) throw IOException("HTTP ${r.code}")
                    if (r.code == 200) total = r.body!!.contentLength().let { if (it > 0) it else -2 } else total = r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: -2
                    val src = r.body!!.byteStream(); val buf = ByteArray(64 * 1024); var n = 0
                    while (src.read(buf).also { n = it } > 0) { ensureActive(); os.write(buf, 0, n); offset += n; if (total > 0) onProgress(offset.toFloat() / total) }
                    if (r.code == 200) total = offset   // server ignored ranges and sent everything
                }
                if (total == -2L) total = offset
            }
        }
        if (out.length() < 20_000) { out.delete(); throw IOException("file too small") }
    }

    fun delete(i: DownloadedItem) {
        File(dir, i.file).delete(); i.art?.let { File(dir, it).delete() }
        items = items.filterNot { it.yt == i.yt }; save()
    }
}
