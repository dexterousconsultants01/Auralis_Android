package com.auralis.app

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import android.content.Context
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class DownloadedItem(val yt: String, val title: String, val artist: String, val duration: Double, val file: String, val art: String? = null)

/** Highest-bitrate audio available, saved in the app's Music folder. Plays offline and instantly. */
object Downloads {
    private lateinit var dir: File
    private val index get() = File(dir, "index.json")
    var items by mutableStateOf<List<DownloadedItem>>(emptyList()); private set
    val progress = mutableStateMapOf<String, Float>()
    var lastError by mutableStateOf<String?>(null)

    fun init(ctx: Context) {
        if (::dir.isInitialized) return
        dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: ctx.filesDir, "Auralis Downloads").also { it.mkdirs() }
        items = try { AppJson.decodeFromString<List<DownloadedItem>>(index.readText()).filter { File(dir, it.file).exists() } } catch (e: Exception) { emptyList() }
    }
    private fun save() { try { index.writeText(AppJson.encodeToString(items)) } catch (_: Exception) {} }
    fun isDownloaded(yt: String) = items.any { it.yt == yt }
    fun localUri(yt: String): String? = items.firstOrNull { it.yt == yt }?.let { File(dir, it.file) }?.takeIf { it.exists() }?.let { android.net.Uri.fromFile(it).toString() }
    fun track(i: DownloadedItem) = Track(fnv(i.yt), i.title, i.artist, "Downloads", i.duration, android.net.Uri.fromFile(File(dir, i.file)).toString(),
        i.art?.let { android.net.Uri.fromFile(File(dir, it)).toString() }, i.yt)
    val tracks get() = items.map { track(it) }
    fun sizeBytes() = dir.listFiles()?.sumOf { it.length() } ?: 0L

    fun delete(i: DownloadedItem) {
        File(dir, i.file).delete(); i.art?.let { File(dir, it).delete() }
        items = items.filterNot { it.yt == i.yt }; save()
    }
}
