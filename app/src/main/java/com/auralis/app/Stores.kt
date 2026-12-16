package com.auralis.app

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

private inline fun <reified T> load(key: String, def: T): T =
    try { Prefs.sp.getString(key, null)?.let { AppJson.decodeFromString<T>(it) } ?: def } catch (e: Exception) { def }

private inline fun <reified T> save(key: String, v: T) {
    try { Prefs.sp.edit().putString(key, AppJson.encodeToString(v)).apply() } catch (_: Exception) {}
}

object Favorites {
    var items by mutableStateOf<List<Track>>(emptyList()); private set
    fun init() { items = load<List<Track>>("auralis.favs", emptyList()).map { it.withDefaults() } }
    fun contains(t: Track) = items.any { it.id == t.id }
    fun toggle(t: Track) {
        items = if (contains(t)) items.filterNot { it.id == t.id } else listOf(t) + items
        save("auralis.favs", items.map { it.forSave() })
    }
    fun merge(ts: List<Track>) {
        items = items + ts.filter { n -> items.none { it.id == n.id } }.map { it.withDefaults() }
        save("auralis.favs", items.map { it.forSave() })
    }
}

@Serializable
data class Playlist(val id: String = UUID.randomUUID().toString(), val name: String, val tracks: List<Track> = emptyList())

object Playlists {
    var lists by mutableStateOf<List<Playlist>>(emptyList()); private set
    fun init() { lists = load("auralis.playlists", emptyList()) }
    private fun persist() = save("auralis.playlists", lists.map { p -> p.copy(tracks = p.tracks.map { it.forSave() }) })
    fun create(name: String): String {
        val p = Playlist(name = name.trim().ifEmpty { "Playlist ${lists.size + 1}" })
        lists = lists + p; persist(); return p.id
    }
    fun delete(id: String) { lists = lists.filterNot { it.id == id }; persist() }
    fun rename(id: String, name: String) {
        if (name.isBlank()) return
        lists = lists.map { if (it.id == id) it.copy(name = name.trim()) else it }; persist()
    }
    fun add(t: Track, id: String) {
        lists = lists.map { if (it.id == id && it.tracks.none { x -> x.id == t.id }) it.copy(tracks = it.tracks + t) else it }; persist()
    }
    fun removeAt(id: String, index: Int) {
        lists = lists.map { if (it.id == id) it.copy(tracks = it.tracks.filterIndexed { i, _ -> i != index }) else it }; persist()
    }
    fun get(id: String) = lists.firstOrNull { it.id == id }
    fun tracks(id: String) = get(id)?.tracks?.map { it.withDefaults() } ?: emptyList()
    fun contains(t: Track, id: String) = get(id)?.tracks?.any { it.id == t.id } == true
    fun merge(incoming: List<Playlist>) {
        var cur = lists
        for (p in incoming) {
            val i = cur.indexOfFirst { it.id == p.id }
            cur = if (i < 0) cur + p else cur.mapIndexed { k, e ->
                if (k == i) e.copy(tracks = e.tracks + p.tracks.filter { n -> e.tracks.none { it.id == n.id } }) else e
            }
        }
        lists = cur; persist()
    }
}

object Recents {
    var items by mutableStateOf<List<Track>>(emptyList()); private set
    fun init() { items = load<List<Track>>("auralis.recents", emptyList()).map { it.withDefaults() } }
    fun add(t: Track) {
        if (t.yt == null) return
        items = (listOf(t) + items.filterNot { it.id == t.id }).take(20)
        save("auralis.recents", items.map { it.forSave() })
    }
}

@Serializable
data class ArtistPick(val name: String) { val key get() = name.lowercase() }

object Artists {
    var picks by mutableStateOf<List<ArtistPick>>(emptyList()); private set
    fun init() { picks = load("auralis.artists", emptyList()) }
    fun contains(n: String) = picks.any { it.key == n.lowercase() }
    fun toggle(n: String) {
        picks = if (contains(n)) picks.filterNot { it.key == n.lowercase() } else picks + ArtistPick(n)
        save("auralis.artists", picks)
    }
    val india = listOf("Arijit Singh", "Shreya Ghoshal", "Sonu Nigam", "Neha Kakkar", "Badshah", "Yo Yo Honey Singh", "Diljit Dosanjh", "Karan Aujla",
        "AP Dhillon", "Sidhu Moose Wala", "Guru Randhawa", "Jubin Nautiyal", "Atif Aslam", "Darshan Raval", "B Praak", "Armaan Malik",
        "Sunidhi Chauhan", "Kishore Kumar", "Lata Mangeshkar", "Mohammed Rafi", "A. R. Rahman", "Anuv Jain", "King", "Divine",
        "Raftaar", "Ranjit Bawa", "Satinder Sartaj", "Amrinder Gill", "Gurdas Maan", "Jasmine Sandlas", "Shubh", "Prabh Gill",
        "Vishal Mishra", "Pritam", "Mika Singh", "Tulsi Kumar")
    val world = listOf("Taylor Swift", "The Weeknd", "Drake", "Ed Sheeran", "Billie Eilish", "Ariana Grande", "Justin Bieber", "Dua Lipa",
        "Bruno Mars", "Eminem", "Post Malone", "Coldplay", "Imagine Dragons", "Adele", "Rihanna", "Kendrick Lamar", "Travis Scott",
        "BTS", "BLACKPINK", "Shakira", "Bad Bunny", "Harry Styles", "Olivia Rodrigo", "Sia", "Maroon 5", "Linkin Park",
        "Selena Gomez", "Charlie Puth", "Doja Cat", "SZA", "Lady Gaga", "Katy Perry", "Michael Jackson", "Queen", "Metallica", "David Guetta")
}

@Serializable
data class BackupFile(
    val version: Int = 1,
    val created: Long = System.currentTimeMillis(),
    val favourites: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val artists: List<ArtistPick> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
)

object Backup {
    fun create(): String {
        val s = mutableMapOf(
            "theme" to Settings.theme.toString(), "accent" to Settings.accent, "region" to Settings.region,
            "username" to Settings.username, "playSpeed" to Settings.speed.toString(), "resumeLast" to Settings.resumeLast.toString(),
            "hpPause" to Settings.hpPause.toString(), "hpPlay" to Settings.hpPlay.toString(),
        )
        val f = BackupFile(favourites = Favorites.items.map { it.forSave() }, playlists = Playlists.lists, artists = Artists.picks, settings = s)
        Settings.lastBackup = System.currentTimeMillis()
        return Json { prettyPrint = true; encodeDefaults = true }.encodeToString(BackupFile.serializer(), f)
    }
    /** Adds what is missing, never removes anything. Returns a message for the UI. */
    fun restore(text: String): String {
        val f = try { AppJson.decodeFromString(BackupFile.serializer(), text) } catch (e: Exception) { return "That is not an Auralis backup file." }
        Favorites.merge(f.favourites); Playlists.merge(f.playlists)
        f.artists.filterNot { Artists.contains(it.name) }.forEach { Artists.toggle(it.name) }
        for ((k, v) in f.settings) when (k) {
            "theme" -> v.toIntOrNull()?.let { Settings.theme = it }
            "accent" -> Settings.accent = v
            "region" -> Settings.region = v
            "username" -> Settings.username = v
            "playSpeed" -> v.toFloatOrNull()?.let { Settings.speed = it }
            "resumeLast" -> Settings.resumeLast = v == "true"
            "hpPause" -> Settings.hpPause = v == "true"
            "hpPlay" -> Settings.hpPlay = v == "true"
        }
        return "Restored ${f.favourites.size} favourites and ${f.playlists.size} playlists."
    }
}
