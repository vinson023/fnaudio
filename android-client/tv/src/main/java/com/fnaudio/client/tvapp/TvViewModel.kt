package com.fnaudio.client.tvapp

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import coil.imageLoader
import com.fnaudio.client.data.ConnectionProfile
import com.fnaudio.client.data.SecureProfileStore
import com.fnaudio.client.network.FnOsAuthClient
import com.fnaudio.client.network.HttpClientFactory
import com.fnaudio.client.tv.TvApi
import com.fnaudio.client.tv.TvPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * TV 端唯一的状态持有者。
 *
 * 页面只读它、只调用它暴露的动作；网络与播放器都活在 IO 线程，回到主线程后才写
 * Compose 状态，避免后台线程改 Snapshot 状态。
 */
class TvViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SecureProfileStore(app)

    var profile by mutableStateOf<ConnectionProfile?>(null); private set
    var imageLoader by mutableStateOf<ImageLoader?>(null); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf(""); private set

    var albums by mutableStateOf<List<TvApi.Group>>(emptyList()); private set
    var artists by mutableStateOf<List<TvApi.Group>>(emptyList()); private set
    var recent by mutableStateOf<List<TvApi.Track>>(emptyList()); private set
    var allTracks by mutableStateOf<List<TvApi.Track>>(emptyList()); private set

    var detailTitle by mutableStateOf(""); private set
    var detailSubtitle by mutableStateOf(""); private set
    var detailTracks by mutableStateOf<List<TvApi.Track>>(emptyList()); private set
    var detailLoading by mutableStateOf(false); private set

    var searchQuery by mutableStateOf(""); private set
    var searchResults by mutableStateOf<List<TvApi.Track>>(emptyList()); private set
    var searchRunning by mutableStateOf(false); private set

    var nowPlaying by mutableStateOf<TvApi.Track?>(null); private set
    var queue by mutableStateOf<List<TvApi.Track>>(emptyList()); private set
    var playing by mutableStateOf(false); private set
    var positionMs by mutableStateOf(0L); private set
    var durationMs by mutableStateOf(0L); private set

    var lyricsText by mutableStateOf(""); private set
    var lyricsLines by mutableStateOf<List<LyricLine>>(emptyList()); private set
    var lyricsState by mutableStateOf(LyricState.IDLE); private set

    private var api: TvApi? = null
    private var player: TvPlayer? = null
    private var lyricsTrackId: String? = null

    enum class LyricState { IDLE, LOADING, READY, PENDING, EMPTY, FAILED }

    data class LyricLine(val timeMs: Long, val text: String)

    val hasProfile: Boolean get() = profile != null
    val lyricsAvailable: Boolean get() = lyricsLines.isNotEmpty()

    init {
        val active = store.active()
        if (active != null) {
            adopt(active)
            viewModelScope.launch { refreshLibrary() }
        }
    }

    private fun adopt(profile: ConnectionProfile) {
        this.profile = profile
        val context = getApplication<Application>()
        api = TvApi(context, profile).also { api ->
            player = TvPlayer(context, api).also { it.setListener(listener) }
        }
        imageLoader = ImageLoader.Builder(context)
            .okHttpClient { HttpClientFactory.createMediaClient(context, profile) }
            .build()
    }

    private val listener = object : TvPlayer.Listener {
        override fun onTrackChanged(track: TvApi.Track?, index: Int) {
            nowPlaying = track
            queue = player?.queue() ?: emptyList()
            positionMs = 0
            durationMs = track?.durationMs ?: 0
            track?.let { loadLyrics(it) }
        }

        override fun onPlayingChanged(isPlaying: Boolean) {
            playing = isPlaying
        }

        override fun onProgress(position: Long, duration: Long) {
            positionMs = position
            if (duration > 0) durationMs = duration
        }

        override fun onQueueChanged() {
            queue = player?.queue() ?: emptyList()
        }
    }

    // ------------------------------------------------------------------ auth

    fun login(host: String, portText: String, user: String, password: String) {
        val cleanHost = host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val port = portText.trim().toIntOrNull() ?: 5666
        if (cleanHost.isEmpty()) {
            status = "请填写服务器地址"
            return
        }
        if (user.trim().isEmpty()) {
            status = "请填写用户名"
            return
        }
        busy = true
        status = "正在连接 $cleanHost…"
        val https = port == 5667
        val candidate = ConnectionProfile.create(
            "tv:$cleanHost:$port:${user.trim()}".lowercase(Locale.ROOT),
            cleanHost,
            cleanHost,
            port,
            https,
            https,
            user.trim(),
            password,
        )
        FnOsAuthClient().authenticate(
            getApplication(),
            candidate,
            password,
            object : FnOsAuthClient.Callback {
                override fun onSuccess(authenticated: ConnectionProfile) {
                    store.upsert(authenticated, true)
                    adopt(authenticated)
                    busy = false
                    status = ""
                    viewModelScope.launch { refreshLibrary() }
                }

                override fun onError(message: String?) {
                    busy = false
                    status = message ?: "连接失败"
                }
            },
        )
    }

    fun coverUrl(group: TvApi.Group): String =
        api?.coverUrl(group.coverKey, 512).orEmpty()

    fun coverUrl(track: TvApi.Track): String =
        api?.coverUrl(track.coverKey, 512).orEmpty()

    /** MediaSession 要在 Activity 里拿到同一个 player 实例。 */
    fun playerOrNull(): androidx.media3.common.Player? = player?.exoPlayer()

    fun logout() {
        player?.release()
        player = null
        api = null
        store.active()?.let { store.remove(it.id) }
        profile = null
        albums = emptyList()
        artists = emptyList()
        recent = emptyList()
        allTracks = emptyList()
        nowPlaying = null
        queue = emptyList()
        lyricsLines = emptyList()
    }

    // --------------------------------------------------------------- library

    suspend fun refreshLibrary() {
        val api = api ?: return
        busy = true
        status = ""
        try {
            val loaded = withContext(Dispatchers.IO) {
                Library(
                    albums = api.albums(300),
                    artists = api.artists(300),
                    recent = api.recentTracks(60),
                    tracks = api.allTracks(500),
                )
            }
            albums = loaded.albums
            artists = loaded.artists
            recent = loaded.recent
            allTracks = loaded.tracks
        } catch (error: Exception) {
            status = error.message ?: "读取曲库失败"
        } finally {
            busy = false
        }
    }

    private data class Library(
        val albums: List<TvApi.Group>,
        val artists: List<TvApi.Group>,
        val recent: List<TvApi.Track>,
        val tracks: List<TvApi.Track>,
    )

    fun openAlbum(album: TVAlbumRef) {
        val api = api ?: return
        detailTitle = album.name
        detailSubtitle = album.subtitle
        detailTracks = emptyList()
        detailLoading = true
        viewModelScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) { api.albumTracks(album.name, 500) }
                detailTracks = rows
            } catch (error: Exception) {
                status = error.message ?: "读取专辑失败"
            } finally {
                detailLoading = false
            }
        }
    }

    fun openArtist(artist: TVArtistRef) {
        val api = api ?: return
        detailTitle = artist.name
        detailSubtitle = artist.subtitle
        detailTracks = emptyList()
        detailLoading = true
        viewModelScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) { api.artistTracks(artist.name, 500) }
                detailTracks = rows
            } catch (error: Exception) {
                status = error.message ?: "读取艺术家失败"
            } finally {
                detailLoading = false
            }
        }
    }

    fun search(query: String) {
        searchQuery = query
        val api = api ?: return
        if (query.trim().length < 2) {
            searchResults = emptyList()
            searchRunning = false
            return
        }
        searchRunning = true
        viewModelScope.launch {
            try {
                val rows = withContext(Dispatchers.IO) { api.searchTracks(query.trim(), 200) }
                if (searchQuery == query) searchResults = rows
            } catch (error: Exception) {
                status = error.message ?: "搜索失败"
            } finally {
                if (searchQuery == query) searchRunning = false
            }
        }
    }

    // -------------------------------------------------------------- playback

    fun play(tracks: List<TvApi.Track>, index: Int) {
        player?.play(tracks, index)
    }

    fun playOne(track: TvApi.Track, context: List<TvApi.Track>? = null) {
        val rows = context?.takeIf { it.isNotEmpty() } ?: listOf(track)
        val index = rows.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        player?.play(rows, index)
    }

    fun enqueue(track: TvApi.Track) {
        player?.enqueue(track)
    }

    fun toggle() {
        player?.toggle()
    }

    fun next() {
        player?.next()
    }

    fun previous() {
        player?.previous()
    }

    fun seekTo(ms: Long) {
        player?.seekTo(ms)
    }

    // ---------------------------------------------------------------- lyrics

    fun loadLyrics(track: TvApi.Track) {
        val api = api ?: return
        if (lyricsTrackId == track.id && lyricsState == LyricState.READY) return
        lyricsTrackId = track.id
        lyricsState = LyricState.LOADING
        lyricsText = ""
        lyricsLines = emptyList()
        viewModelScope.launch {
            try {
                val lyrics = withContext(Dispatchers.IO) { api.lyrics(track.id) }
                if (lyricsTrackId != track.id) return@launch
                lyricsText = lyrics.text
                lyricsLines = parseLyrics(lyrics.text)
                lyricsState = when {
                    lyricsLines.isNotEmpty() -> LyricState.READY
                    lyrics.pending -> LyricState.PENDING
                    lyrics.status.equals("no_match", true) || lyrics.status.equals("failed", true) -> LyricState.EMPTY
                    else -> LyricState.EMPTY
                }
            } catch (error: Exception) {
                if (lyricsTrackId == track.id) lyricsState = LyricState.FAILED
            }
        }
    }

    /** LRC 行解析：没有时间戳的纯文本也保留，只是不做逐行高亮。 */
    private fun parseLyrics(text: String): List<LyricLine> {
        if (text.isBlank()) return emptyList()
        val clock = Regex("^\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
        val rows = mutableListOf<LyricLine>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val match = clock.find(line)
            if (match == null) {
                rows.add(LyricLine(-1, line))
                continue
            }
            val minutes = match.groupValues[1].toLongOrNull() ?: 0
            val seconds = match.groupValues[2].toLongOrNull() ?: 0
            val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0
            val body = line.substring(match.range.last + 1).trim()
            if (body.isNotEmpty()) {
                rows.add(LyricLine(minutes * 60_000 + seconds * 1_000 + fraction, body))
            }
        }
        return rows
    }

    override fun onCleared() {
        player?.release()
        player = null
        super.onCleared()
    }
}

/** 详情页的参数：只带名字，曲目列表由 ViewModel 二次拉取。 */
data class TVAlbumRef(val name: String, val subtitle: String)
data class TVArtistRef(val name: String, val subtitle: String)
