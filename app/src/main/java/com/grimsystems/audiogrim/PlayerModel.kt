package com.grimsystems.audiogrim

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private var controller: MediaController? = null
    private val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()

    var deviceTracks by mutableStateOf(listOf<Track>()); private set
    var imported by mutableStateOf(listOf<Track>()); private set
    val tracks by derivedStateOf { (imported + deviceTracks).distinctBy { it.uri } }

    var current by mutableStateOf<Track?>(null); private set
    var playing by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set
    var queue by mutableStateOf(listOf<Track>()); private set

    var liked by mutableStateOf(store.list("liked")); private set
    var recent by mutableStateOf(store.list("recent")); private set
    var playlists by mutableStateOf(store.playlists()); private set
    var submissions by mutableStateOf(store.submissions()); private set
    var name by mutableStateOf(store.string("name", "Listener")); private set
    var photo by mutableStateOf(store.string("photo")); private set
    var sleepMinutes by mutableIntStateOf(0); private set
    private var sleepJob: Job? = null

    init {
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync()
            })
            sync()
        }, ContextCompat.getMainExecutor(app))
        viewModelScope.launch {
            while (true) {
                controller?.let { position = it.currentPosition; duration = it.duration.coerceAtLeast(0) }
                delay(500)
            }
        }
        viewModelScope.launch {
            imported = withContext(Dispatchers.IO) { store.list("imported").mapNotNull { Library.read(app, Uri.parse(it)) } }
        }
    }

    private fun sync() {
        val c = controller ?: return
        playing = c.isPlaying
        shuffle = c.shuffleModeEnabled
        repeat = c.repeatMode
        queue = List(c.mediaItemCount) { c.getMediaItemAt(it).track() }
        val now = c.currentMediaItem?.track()
        if (now != null && now.uri != current?.uri) {
            recent = (listOf(now.uri) + recent.filter { it != now.uri }).take(20)
            store.putList("recent", recent)
        }
        current = now
    }

    private fun MediaItem.track() = Track(
        mediaId, mediaMetadata.title?.toString() ?: "Unknown title", mediaMetadata.artist?.toString() ?: "",
        mediaMetadata.albumTitle?.toString() ?: "", 0,
    )

    private fun Track.item() = MediaItem.Builder().setMediaId(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(uri)).build())
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build())
        .build()

    fun scan() {
        viewModelScope.launch {
            deviceTracks = withContext(Dispatchers.IO) { runCatching { Library.scan(getApplication()) }.getOrDefault(emptyList()) }
        }
    }

    private fun keepAccess(uri: Uri) = runCatching {
        getApplication<Application>().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun import(uris: List<Uri>) {
        uris.forEach(::keepAccess)
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) { uris.mapNotNull { Library.read(getApplication(), it) } }
            imported = (added + imported).distinctBy { it.uri }
            store.putList("imported", imported.map { it.uri })
        }
    }

    fun play(list: List<Track>, index: Int) {
        val c = controller ?: return
        c.setMediaItems(list.map { it.item() }, index, 0)
        c.prepare()
        c.play()
    }

    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else { it.prepare(); it.play() } } }
    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seek(ms: Long) { controller?.seekTo(ms); position = ms }
    fun jump(index: Int) { controller?.let { it.seekTo(index, 0); it.play() } }
    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun sleep(minutes: Int) {
        sleepJob?.cancel()
        sleepMinutes = minutes
        if (minutes > 0) sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            sleepMinutes = 0
        }
    }

    fun like(uri: String) {
        liked = if (uri in liked) liked - uri else listOf(uri) + liked
        store.putList("liked", liked)
    }

    fun createPlaylist(title: String) {
        val t = title.trim()
        if (t.isEmpty() || t in playlists) return
        playlists = playlists + (t to emptyList())
        store.putPlaylists(playlists)
    }
    fun addTo(title: String, uri: String) {
        playlists = playlists + (title to (playlists[title].orEmpty() - uri + uri))
        store.putPlaylists(playlists)
    }
    fun deletePlaylist(title: String) {
        playlists = playlists - title
        store.putPlaylists(playlists)
    }

    fun submit(s: Submission) {
        keepAccess(Uri.parse(s.audioUri))
        submissions = listOf(s) + submissions
        store.putSubmissions(submissions)
    }
    fun removeSubmission(s: Submission) {
        submissions = submissions - s
        store.putSubmissions(submissions)
    }

    fun rename(v: String) { name = v; store.putString("name", v) }
    fun setPhoto(uri: Uri) { keepAccess(uri); photo = uri.toString(); store.putString("photo", photo) }

    override fun onCleared() = MediaController.releaseFuture(future)
}
