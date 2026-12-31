package com.grimsystems.audiogrim

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import org.json.JSONArray
import org.json.JSONObject

data class Track(val uri: String, val title: String, val artist: String, val album: String, val durationMs: Long)

/** A song an artist has prepared for release. It stays on the phone until a server is connected. */
data class Submission(val title: String, val artist: String, val genre: String, val audioUri: String)

object Logic {
    fun time(ms: Long): String {
        val s = (ms.coerceAtLeast(0) / 1000)
        return "%d:%02d".format(s / 60, s % 60)
    }

    fun search(tracks: List<Track>, query: String): List<Track> {
        val q = query.trim()
        if (q.isEmpty()) return tracks
        return tracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }
    }
}

object Library {
    fun scan(c: Context): List<Track> {
        val out = mutableListOf<Track>()
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
        )
        c.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use {
            while (it.moveToNext()) {
                out += Track(
                    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it.getLong(0)).toString(),
                    it.getString(1) ?: "Unknown title",
                    it.getString(2)?.takeIf { a -> a != "<unknown>" } ?: "Unknown artist",
                    it.getString(3) ?: "Unknown album", it.getLong(4),
                )
            }
        }
        return out
    }

    fun read(c: Context, uri: Uri): Track? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(c, uri)
            fun m(k: Int) = r.extractMetadata(k)
            val name = c.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
            Track(
                uri.toString(),
                m(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: name?.substringBeforeLast('.') ?: "Unknown title",
                m(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "Unknown artist",
                m(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "Unknown album",
                m(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
            )
        } finally {
            r.release()
        }
    }.getOrNull()

    private val art = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val missing = mutableSetOf<String>()

    /** Cover art embedded in the file, or null. Call off the main thread. */
    fun artwork(c: Context, uri: String): Bitmap? {
        art.get(uri)?.let { return it }
        synchronized(missing) { if (uri in missing) return null }
        val bmp = runCatching { c.contentResolver.loadThumbnail(Uri.parse(uri), Size(600, 600), null) }.getOrNull()
            ?: runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(c, Uri.parse(uri))
                    r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                } finally { r.release() }
            }.getOrNull()
        if (bmp != null) art.put(uri, bmp) else synchronized(missing) { missing.add(uri) }
        return bmp
    }
}

class Store(c: Context) {
    private val p = c.getSharedPreferences("audiogrim", Context.MODE_PRIVATE)

    fun list(key: String): List<String> {
        val a = JSONArray(p.getString(key, "[]"))
        return List(a.length()) { a.getString(it) }
    }
    fun putList(key: String, v: List<String>) = p.edit().putString(key, JSONArray(v).toString()).apply()

    fun string(key: String, fallback: String = "") = p.getString(key, fallback) ?: fallback
    fun putString(key: String, v: String) = p.edit().putString(key, v).apply()

    fun playlists(): Map<String, List<String>> {
        val o = JSONObject(string("playlists", "{}"))
        return o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) } } }
    }
    fun putPlaylists(v: Map<String, List<String>>) =
        putString("playlists", JSONObject().apply { v.forEach { (k, l) -> put(k, JSONArray(l)) } }.toString())

    fun submissions(): List<Submission> = JSONArray(string("submissions", "[]")).let { a ->
        List(a.length()) { a.getJSONObject(it).run { Submission(getString("t"), getString("a"), getString("g"), getString("u")) } }
    }
    fun putSubmissions(v: List<Submission>) = putString(
        "submissions",
        JSONArray(v.map { JSONObject().put("t", it.title).put("a", it.artist).put("g", it.genre).put("u", it.audioUri) }).toString(),
    )
}
