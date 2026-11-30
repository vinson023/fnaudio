package com.fnaudio.client.tvapp

import android.app.Application
import android.util.Log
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
 *
 * 浏览侧只有一份状态（`browse*`）：左侧抽屉的每一项都是「把一个 view 拉进这份状态」，
 * 所以新增入口只需要在 [openBrowse] 里加一个分支，不必每加一项就多一个页面。
 */
class TvViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SecureProfileStore(app)
    /**
     * 明文的「上次连过谁」——只存主机、端口、用户名。
     *
     * 不是密码、不是令牌，作用是当加密档案本身读不出来（密钥库被重置、写在半路
     * 被打断）时，登录表单仍然是填好的，用户只要补一次密码，而不是面对三个空栏
     * 位去回忆 NAS 地址。真正的凭据永远只在 [SecureProfileStore] 里。
     */
    private val hintPrefs = app.getSharedPreferences("fnaudio.tv.hint", android.content.Context.MODE_PRIVATE)

    var profile by mutableStateOf<ConnectionProfile?>(null); private set
    var imageLoader by mutableStateOf<ImageLoader?>(null); private set
    var busy by mutableStateOf(false); private set
    var status by mutableStateOf(""); private set

    // 首页三段：最近、专辑、歌手。
    var albums by mutableStateOf<List<TvApi.Group>>(emptyList()); private set
    var artists by mutableStateOf<List<TvApi.Group>>(emptyList()); private set
    var recent by mutableStateOf<List<TvApi.Track>>(emptyList()); private set
    var allTracks by mutableStateOf<List<TvApi.Track>>(emptyList()); private set

    // 浏览页：同一时刻只有一种内容非空，由 drawer 的 key 决定拉了哪一种。
    var browseKey by mutableStateOf("all"); private set
    var browseTitle by mutableStateOf("全部音乐"); private set
    var browseSubtitle by mutableStateOf(""); private set
    var browseTracks by mutableStateOf<List<TvApi.Track>>(emptyList()); private set
    var browseGroups by mutableStateOf<List<TvApi.Group>>(emptyList()); private set
    var browseFolders by mutableStateOf<List<TvApi.Folder>>(emptyList()); private set
    var browsePlaylists by mutableStateOf<List<TvApi.Playlist>>(emptyList()); private set
    var browseLoading by mutableStateOf(false); private set
    var browseError by mutableStateOf(""); private set
    var folderRoot by mutableStateOf(""); private set
    var folderPath by mutableStateOf(""); private set

    // 详情页（专辑 / 歌手 / 作曲者 / 类型 / 播放列表）。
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

    /** 播放失败的一句话说明；成功起播或用户切歌后清空。 */
    var playbackError by mutableStateOf(""); private set

    var lyricsText by mutableStateOf(""); private set
    var lyricsLines by mutableStateOf<List<LyricLine>>(emptyList()); private set
    var lyricsState by mutableStateOf(LyricState.IDLE); private set
    /** 用户最后一次手动滚动的时刻：之后一段时间不再自动跟随，避免抢遥控器。 */
    var lyricsManualAt by mutableStateOf(0L); private set

    // 设置页读到的服务端事实。
    var libraryStatus by mutableStateOf<TvApi.LibraryStatus?>(null); private set
    var runtime by mutableStateOf<TvApi.Runtime?>(null); private set
    var serverVersion by mutableStateOf(""); private set
    var diagnosticsLoading by mutableStateOf(false); private set

    private var api: TvApi? = null
    private var player: TvPlayer? = null
    private var lyricsTrackId: String? = null
    /** 令牌被拒后用存档密码自动重登，只试一次，避免密码旧了时来回打。 */
    private var autoReauthTried = false
    // 这两个必须是 Compose 状态：左侧抽屉直接渲染播放列表，用普通字段时数据到了
    // 也不会重组，菜单上就永远看不到自建列表。
    private var favorites by mutableStateOf<List<String>>(emptyList())
    private var playlists by mutableStateOf<List<TvApi.Playlist>>(emptyList())

    enum class LyricState { IDLE, LOADING, READY, PENDING, EMPTY, FAILED }

    private companion object {
        /** adb logcat -s fnAudioTv 就能看到恢复/保存的每一次决策。 */
        const val TAG = "fnAudioTv"
    }

    data class LyricLine(val timeMs: Long, val text: String)

    val hasProfile: Boolean get() = profile != null
    val clientVersion: String get() = BuildConfig.VERSION_NAME

    /** 已保存的服务器，登录页把它们列出来，不必每次重新输地址。 */
    var savedProfiles by mutableStateOf<List<ConnectionProfile>>(emptyList()); private set
    /** 系统密钥库写失败时的一句话（有些电视盒子没有可用的 AndroidKeyStore）。 */
    var storeError by mutableStateOf(""); private set
    /** 令牌失效：档案还在，但需要重新输一次密码。 */
    var sessionExpired by mutableStateOf(false); private set
    var hintHost by mutableStateOf(hintPrefs.getString("host", "").orEmpty()); private set
    var hintPort by mutableStateOf(hintPrefs.getString("port", "").orEmpty()); private set
    var hintUser by mutableStateOf(hintPrefs.getString("user", "").orEmpty()); private set

    /** 设置页用来判断「下次能不能自动登录」。 */
    val profilePersisted: Boolean
        get() = profile?.let { saved -> savedProfiles.any { it.id == saved.id } } == true

    init {
        restore()
    }

    /**
     * 启动时恢复上次的连接。
     *
     * 这里不只看 `active()`：`activeId` 与档案写在同一个加密记录里，任何一次
     * 不完整的写入都可能出现「档案还在、activeId 空了」的组合，而界面上的表现
     * 就是「没记住登录」。档案存在时取最近更新的一条并重新标记为当前，比让用户
     * 重新输一遍地址与密码更接近他期望的行为；真正决定还能不能用的是随后那次
     * 曲库请求（401 会走 [sessionExpired]）。
     */
    private fun restore() {
        savedProfiles = runCatching { store.list() }.getOrElse {
            storeError = "读取已保存的连接失败：${it.message ?: "未知原因"}"
            emptyList()
        }
        val active = runCatching { store.active() }.getOrNull()
        val restored = active ?: savedProfiles.firstOrNull()?.also { candidate ->
            runCatching { store.setActive(candidate.id) }
            Log.i(TAG, "activeId was missing; re-activated ${candidate.id}")
        }
        if (restored == null) {
            Log.i(TAG, "no saved profile; showing login")
            return
        }
        Log.i(TAG, "restored profile ${restored.id} (active=${active != null})")
        rememberHint(restored)
        val adopted = runCatching { adopt(restored) }
        if (adopted.isFailure) {
            // 存档里的字段可能来自更早的版本（例如端口为 0、主机为空）。这种档案
            // 在构造网络层时就会抛异常，而构造函数里崩溃等于每次启动都闪退；退回
            // 登录页并说清原因，比让人以为"应用坏了"好。
            Log.w(TAG, "saved profile is unusable", adopted.exceptionOrNull())
            profile = null
            api = null
            player?.release()
            player = null
            storeError = "保存的连接已损坏，请重新登录一次。"
            return
        }
        viewModelScope.launch { refreshLibrary() }
    }

    /** 写入档案；失败也要让本次会话继续，并且把原因说清楚。 */
    private fun persist(connection: ConnectionProfile) {
        try {
            store.upsert(connection, true)
            storeError = ""
            Log.i(TAG, "profile saved ${connection.id}")
        } catch (error: Exception) {
            // 少数电视盒子的 AndroidKeyStore 不可用。此时不能把密码明文落盘，
            // 只能放弃「下次自动登录」，但本次必须可用，且用户要知道为什么。
            storeError = "这台电视无法安全保存登录信息，下次需要重新登录。"
            Log.w(TAG, "profile store write failed", error)
        }
        savedProfiles = runCatching { store.list() }.getOrDefault(savedProfiles)
        rememberHint(connection)
    }

    private fun rememberHint(connection: ConnectionProfile) {
        hintHost = connection.host
        hintPort = connection.port.toString()
        hintUser = connection.username
        hintPrefs.edit()
            .putString("host", connection.host)
            .putString("port", connection.port.toString())
            .putString("user", connection.username)
            .apply()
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
            playbackError = ""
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

        override fun onPlaybackError(track: TvApi.Track?, message: String) {
            // 空串是播放器在说「这一首起来了」，不是错误。
            playbackError = message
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
                    persist(authenticated)
                    adopt(authenticated)
                    sessionExpired = false
                    autoReauthTried = false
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

    /** 用已保存的档案直接重连（密码也在档案里），登录页的"服务器"列表用它。 */
    fun reconnect(saved: ConnectionProfile) {
        if (saved.password.isEmpty()) {
            status = "这条记录没有保存密码，请重新输入"
            return
        }
        login(saved.host, saved.port.toString(), saved.username, saved.password)
    }

    /** 令牌过期的重登：主机/账号沿用当前档案，只需要一次密码。 */
    fun reauthenticate(password: String) {
        val current = profile ?: return
        login(current.host, current.port.toString(), current.username, password)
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
        browseTracks = emptyList()
        browseGroups = emptyList()
        browseFolders = emptyList()
        browsePlaylists = emptyList()
        nowPlaying = null
        queue = emptyList()
        lyricsLines = emptyList()
        favorites = emptyList()
        playlists = emptyList()
        savedProfiles = runCatching { store.list() }.getOrDefault(emptyList())
        sessionExpired = false
        libraryStatus = null
        runtime = null
        serverVersion = ""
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
            loadUserState()
        } catch (error: Exception) {
            if (error is TvApi.TvAuthException) {
                // fnOS 的令牌会过期，而档案里存着密码。能自己续上就不要让用户
                // 看到「登录已过期」——那正是他说的「记不住登录」。只试一次：
                // 密码本身被改过时，第二次仍然失败就该让人来输。
                val saved = profile
                if (!autoReauthTried && saved != null && saved.password.isNotEmpty()) {
                    autoReauthTried = true
                    Log.i(TAG, "token rejected; retrying with the stored password")
                    login(saved.host, saved.port.toString(), saved.username, saved.password)
                    return
                }
                sessionExpired = true
                status = "登录已过期，请重新输入密码"
                Log.i(TAG, "session expired on refresh")
            } else {
                status = error.message ?: "读取曲库失败"
            }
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

    private suspend fun loadUserState() {
        val api = api ?: return
        runCatching {
            val state = withContext(Dispatchers.IO) { api.userState() }
            favorites = state.favoriteIds
            playlists = state.playlists
        }
    }

    /** 抽屉里「播放列表」段的自建列表，供 UI 直接渲染。 */
    fun userPlaylists(): List<TvApi.Playlist> = playlists

    /**
     * 把一个左侧入口拉进浏览状态。
     *
     * 这些 key 与页面侧边栏一一对应：全部音乐、DSD 音乐、文件夹、专辑、歌手、
     * 作曲者、类型、随机 100 首、最近添加、收藏歌曲、当前队列、以及每个自建
     * 播放列表（`playlist:<id>`）。判据都来自服务端，客户端不自己筛。
     */
    fun openBrowse(key: String) {
        val api = api ?: return
        browseKey = key
        browseError = ""
        browseTracks = emptyList()
        browseGroups = emptyList()
        browseFolders = emptyList()
        browsePlaylists = emptyList()
        folderRoot = ""
        folderPath = ""
        browseLoading = true
        when {
            key == "queue" -> {
                browseTitle = "当前队列"
                browseSubtitle = "${queue.size} 首"
                browseTracks = queue
                browseLoading = false
            }
            key == "playlists" -> {
                browseTitle = "播放列表"
                browseSubtitle = "${playlists.size} 个"
                browsePlaylists = playlists
                browseLoading = false
            }
            key.startsWith("playlist:") -> {
                val id = key.removePrefix("playlist:")
                val playlist = playlists.firstOrNull { it.id == id }
                browseTitle = playlist?.name ?: "播放列表"
                browseLoading = false
                if (playlist == null) {
                    browseError = "这个播放列表已不在账号里"
                    return
                }
                viewModelScope.launch {
                    try {
                        val rows = withContext(Dispatchers.IO) { api.tracksByIds(playlist.trackIds) }
                        browseTracks = rows
                        browseSubtitle = "${rows.size} 首"
                    } catch (error: Exception) {
                        browseError = error.message ?: "读取播放列表失败"
                    } finally {
                        browseLoading = false
                    }
                }
            }
            key == "favorites" -> {
                browseTitle = "收藏歌曲"
                loadFavorites(api)
            }
            key == "folders" -> {
                browseTitle = "文件夹"
                loadRoots(api)
            }
            key == "albums" || key == "artists" || key == "composers" || key == "genres" -> {
                browseTitle = when (key) {
                    "albums" -> "专辑"
                    "artists" -> "歌手"
                    "composers" -> "作曲者"
                    else -> "类型"
                }
                viewModelScope.launch {
                    try {
                        val groups = withContext(Dispatchers.IO) {
                            when (key) {
                                "albums" -> api.albums(500)
                                "artists" -> api.artists(500)
                                "composers" -> api.groupsByView("composers", 500)
                                else -> api.groupsByView("genres", 500)
                            }
                        }
                        browseGroups = groups
                        browseSubtitle = "${groups.size} 个"
                    } catch (error: Exception) {
                        browseError = error.message ?: "读取失败"
                    } finally {
                        browseLoading = false
                    }
                }
            }
            else -> {
                browseTitle = when (key) {
                    "all" -> "全部音乐"
                    "dsd" -> "DSD 音乐"
                    "recent" -> "最近添加"
                    "random100" -> "随机 100 首"
                    else -> key
                }
                viewModelScope.launch {
                    try {
                        val rows = withContext(Dispatchers.IO) {
                            when (key) {
                                "all" -> api.allTracks(500)
                                "dsd" -> api.tracksByView("dsd", 500)
                                "recent" -> api.recentTracks(200)
                                "random100" -> api.tracksByView("random100", 100)
                                else -> api.allTracks(500)
                            }
                        }
                        browseTracks = rows
                        browseSubtitle = "${rows.size} 首"
                    } catch (error: Exception) {
                        browseError = error.message ?: "读取失败"
                    } finally {
                        browseLoading = false
                    }
                }
            }
        }
    }

    private fun loadFavorites(api: TvApi) {
        viewModelScope.launch {
            try {
                if (favorites.isEmpty()) loadUserState()
                val rows = withContext(Dispatchers.IO) { api.tracksByIds(favorites) }
                browseTracks = rows
                browseSubtitle = "${rows.size} 首"
            } catch (error: Exception) {
                browseError = error.message ?: "读取收藏失败"
            } finally {
                browseLoading = false
            }
        }
    }

    private fun loadRoots(api: TvApi) {
        viewModelScope.launch {
            try {
                val roots = withContext(Dispatchers.IO) { api.folderRoots() }
                browseFolders = roots
                browseSubtitle = "${roots.size} 个音乐目录"
            } catch (error: Exception) {
                browseError = error.message ?: "读取目录失败"
            } finally {
                browseLoading = false
            }
        }
    }

    /** 进入某个目录：同时列出它的子目录与本级曲目。 */
    fun openFolder(root: String, parent: String) {
        val api = api ?: return
        folderRoot = root
        folderPath = parent
        browseKey = "folders"
        browseTitle = parent.substringAfterLast('/').ifEmpty {
            parent.substringAfterLast('\\').ifEmpty { "文件夹" }
        }
        browseSubtitle = parent.ifEmpty { root }
        browseTracks = emptyList()
        browseFolders = emptyList()
        browseError = ""
        browseLoading = true
        viewModelScope.launch {
            try {
                val pair = withContext(Dispatchers.IO) {
                    api.folders(root, parent, 300) to api.folderTracks(root, parent, 500)
                }
                browseFolders = pair.first
                browseTracks = pair.second
                browseSubtitle = "${pair.first.size} 个目录 · ${pair.second.size} 首"
            } catch (error: Exception) {
                browseError = error.message ?: "读取目录失败"
            } finally {
                browseLoading = false
            }
        }
    }

    /** 上级目录；已在顶层时返回 false，由调用方决定是否退出页面。 */
    fun goUpFolder(): Boolean {
        if (browseKey != "folders" || folderPath.isEmpty()) return false
        val parent = folderPath.substringBeforeLast('/', "").let {
            if (it == folderPath) "" else it
        }
        val root = folderRoot
        if (parent.isEmpty() && root.isNotEmpty() && folderPath == root) {
            // 回到根列表
            openBrowse("folders")
            return true
        }
        openFolder(root, parent)
        return true
    }

    /** 专辑 / 歌手 / 作曲者 / 类型 的二级列表。 */
    fun openAlbum(album: TVAlbumRef) {
        loadDetail(album.name, album.subtitle) { api ->
            api.albumTracks(album.name, 500)
        }
    }

    fun openArtist(artist: TVArtistRef) {
        loadDetail(artist.name, artist.subtitle) { api ->
            api.artistTracks(artist.name, 500)
        }
    }

    fun openCreator(view: String, name: String, subtitle: String) {
        loadDetail(name, subtitle) { api ->
            api.creatorTracks(view, name, 500)
        }
    }

    private fun loadDetail(title: String, subtitle: String, fetch: (TvApi) -> List<TvApi.Track>) {
        val api = api ?: return
        detailTitle = title
        detailSubtitle = subtitle
        detailTracks = emptyList()
        detailLoading = true
        viewModelScope.launch {
            try {
                detailTracks = withContext(Dispatchers.IO) { fetch(api) }
            } catch (error: Exception) {
                status = error.message ?: "读取失败"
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

    // --------------------------------------------------------------- settings

    fun loadDiagnostics() {
        val api = api ?: return
        if (diagnosticsLoading) return
        diagnosticsLoading = true
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    Diagnostics(
                        status = runCatching { api.libraryStatus(false) }.getOrNull(),
                        runtime = runCatching { api.runtime() }.getOrNull(),
                        version = runCatching { api.serverVersion() }.getOrDefault(""),
                    )
                }
                libraryStatus = loaded.status
                runtime = loaded.runtime
                serverVersion = loaded.version
            } finally {
                diagnosticsLoading = false
            }
        }
    }

    private data class Diagnostics(
        val status: TvApi.LibraryStatus?,
        val runtime: TvApi.Runtime?,
        val version: String,
    )

    /** 重新扫描：先让服务端跑一轮，再把首页与浏览页的数据重新拉一遍。 */
    fun rescanLibrary() {
        val api = api ?: return
        if (diagnosticsLoading) return
        diagnosticsLoading = true
        viewModelScope.launch {
            try {
                libraryStatus = withContext(Dispatchers.IO) { api.libraryStatus(true) }
                runtime = withContext(Dispatchers.IO) { runCatching { api.runtime() }.getOrNull() }
                serverVersion = withContext(Dispatchers.IO) { runCatching { api.serverVersion() }.getOrDefault("") }
                busy = true
                refreshLibrary()
            } catch (error: Exception) {
                status = error.message ?: "扫描失败"
            } finally {
                busy = false
                diagnosticsLoading = false
            }
        }
    }

    // -------------------------------------------------------------- playback

    fun play(tracks: List<TvApi.Track>, index: Int) {
        playbackError = ""
        player?.play(tracks, index)
    }

    fun playOne(track: TvApi.Track, context: List<TvApi.Track>? = null) {
        playbackError = ""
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
        playbackError = ""
        player?.next()
    }

    fun previous() {
        playbackError = ""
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
        lyricsManualAt = 0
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

    /** 遥控器手动滚动：接下来几秒内不再自动跟随当前行。 */
    fun noteLyricsManualScroll() {
        lyricsManualAt = System.currentTimeMillis()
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
