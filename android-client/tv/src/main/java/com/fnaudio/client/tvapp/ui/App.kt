package com.fnaudio.client.tvapp.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fnaudio.client.tvapp.TVAlbumRef
import com.fnaudio.client.tvapp.TVArtistRef
import com.fnaudio.client.tvapp.TvViewModel
import com.fnaudio.client.tvapp.ui.screens.AlbumDetailScreen
import com.fnaudio.client.tvapp.ui.screens.ArtistDetailScreen
import com.fnaudio.client.tvapp.ui.screens.BrowseScreen
import com.fnaudio.client.tvapp.ui.screens.CreatorDetailScreen
import com.fnaudio.client.tvapp.ui.screens.HomeScreen
import com.fnaudio.client.tvapp.ui.screens.LoginScreen
import com.fnaudio.client.tvapp.ui.screens.LyricsScreen
import com.fnaudio.client.tvapp.ui.screens.NowPlayingScreen
import com.fnaudio.client.tvapp.ui.screens.ReauthScreen
import com.fnaudio.client.tvapp.ui.screens.SearchScreen
import com.fnaudio.client.tvapp.ui.screens.SettingsScreen

/**
 * 左侧菜单与网页端一一对应，顺序也一致：
 *
 * ```
 * 音乐库   全部音乐 / DSD 音乐 / 文件夹 / 专辑 / 歌手 / 作曲者 / 类型 / 随机 100 首
 * 播放列表 最近添加 / 收藏歌曲 / 当前队列 / [自建播放列表…]
 * 设置
 * ```
 *
 * 这条结构不是审美选择：家里同时在用的两端必须说同一套名字、同一个顺序，否则
 * 「我在手机上看到的那个」在电视上要找半天。每一项都直接落到服务端的同一个 view。
 */
private data class DrawerEntry(val key: String, val label: String, val title: Boolean = false)

private val DRAWER: List<DrawerEntry> = listOf(
    DrawerEntry("t:music", "音乐库", true),
    DrawerEntry("all", "全部音乐"),
    DrawerEntry("dsd", "DSD 音乐"),
    DrawerEntry("folders", "文件夹"),
    DrawerEntry("albums", "专辑"),
    DrawerEntry("artists", "歌手"),
    DrawerEntry("composers", "作曲者"),
    DrawerEntry("genres", "类型"),
    DrawerEntry("random100", "随机 100 首"),
    DrawerEntry("t:playlists", "播放列表", true),
    DrawerEntry("recent", "最近添加"),
    DrawerEntry("favorites", "收藏歌曲"),
    DrawerEntry("queue", "当前队列"),
)

private const val ROUTE_HOME = "home"
private const val ROUTE_BROWSE = "browse"
private const val ROUTE_SEARCH = "search"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_PLAYER = "player"
private const val ROUTE_LYRICS = "lyrics"
private const val ROUTE_ALBUM = "album/{name}/{subtitle}"
private const val ROUTE_ARTIST = "artist/{name}/{subtitle}"
private const val ROUTE_CREATOR = "creator/{view}/{name}/{subtitle}"

fun albumRoute(name: String, subtitle: String): String =
    "album/${Uri.encode(name)}/${Uri.encode(subtitle)}"

fun artistRoute(name: String, subtitle: String): String =
    "artist/${Uri.encode(name)}/${Uri.encode(subtitle)}"

fun creatorRoute(view: String, name: String, subtitle: String): String =
    "creator/${Uri.encode(view)}/${Uri.encode(name)}/${Uri.encode(subtitle)}"

@Composable
fun FnTvApp(vm: TvViewModel) {
    if (!vm.hasProfile) {
        LoginScreen(vm)
        return
    }
    // 令牌过期但档案还在：要求补一次密码，而不是把人踢回空白登录页。
    if (vm.sessionExpired) {
        ReauthScreen(vm, onSwitchServer = { vm.logout() })
        return
    }
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: ROUTE_HOME
    val immersive = route == ROUTE_PLAYER || route == ROUTE_LYRICS

    Column(Modifier.fillMaxSize().background(FnColors.background)) {
        Row(Modifier.weight(1f)) {
            if (!immersive) {
                Drawer(vm, nav, route)
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AppNavHost(vm, nav)
            }
        }
        if (!immersive && vm.nowPlaying != null) {
            MiniBar(vm, onOpen = { nav.navigate(ROUTE_PLAYER) })
        }
    }
}

@Composable
private fun Drawer(vm: TvViewModel, nav: NavHostController, currentRoute: String) {
    val state = rememberLazyListState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    // 自建播放列表跟在「当前队列」后面，和网页端一样是菜单的一部分，不是弹层。
    val playlists = vm.userPlaylists()
    val rows = DRAWER + playlists.map { DrawerEntry("playlist:${it.id}", it.name) }

    Column(
        Modifier
            .width(240.dp)
            .fillMaxHeight()
            .background(FnColors.surface)
            .padding(horizontal = 10.dp, vertical = 16.dp),
    ) {
        BasicText(
            "fnAudio",
            style = FnType.section.copy(color = FnColors.accent),
            modifier = Modifier.padding(start = 16.dp, bottom = 2.dp),
        )
        BasicText(
            "客厅端 · TV",
            style = FnType.badge,
            modifier = Modifier.padding(start = 16.dp, bottom = 12.dp),
        )
        LazyColumn(state = state, modifier = Modifier.weight(1f)) {
            items(rows, key = { it.key }) { row ->
                if (row.title) {
                    BasicText(
                        row.label,
                        style = FnType.badge,
                        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
                    )
                } else {
                    val selected = currentRoute == ROUTE_BROWSE && vm.browseKey == row.key
                    DrawerItem(
                        label = row.label,
                        selected = selected,
                        modifier = if (row.key == "all") Modifier.focusRequester(first) else Modifier,
                        onClick = {
                            vm.openBrowse(row.key)
                            nav.navigate(ROUTE_BROWSE) {
                                popUpTo(ROUTE_HOME) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                    )
                    Spacer(Modifier.height(2.dp))
                }
            }
            item(key = "drawer-search") {
                Spacer(Modifier.height(10.dp))
                DrawerItem("搜索", currentRoute == ROUTE_SEARCH, onClick = {
                    nav.navigate(ROUTE_SEARCH) { launchSingleTop = true }
                })
                Spacer(Modifier.height(2.dp))
                DrawerItem("设置", currentRoute == ROUTE_SETTINGS, onClick = {
                    nav.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                })
            }
        }
    }
}

@Composable
private fun MiniBar(vm: TvViewModel, onOpen: () -> Unit) {
    val track = vm.nowPlaying ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(FnColors.surface)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            if (vm.playing) "❚❚" else "▶",
            style = FnType.body.copy(color = FnColors.accent),
            modifier = Modifier.width(40.dp),
        )
        Column(Modifier.weight(1f)) {
            BasicText(track.title, style = FnType.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                style = FnType.rowSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText("${clock(vm.positionMs)} / ${clock(vm.durationMs)}", style = FnType.rowSub)
        Spacer(Modifier.width(16.dp))
        ActionButton("打开播放", onOpen)
    }
}

@Composable
private fun AppNavHost(vm: TvViewModel, nav: NavHostController) {
    NavHost(navController = nav, startDestination = ROUTE_HOME, modifier = Modifier.fillMaxSize()) {
        composable(ROUTE_HOME) {
            HomeScreen(
                vm = vm,
                onOpenAlbum = { nav.navigate(albumRoute(it.name, it.subtitle)) },
                onOpenArtist = { nav.navigate(artistRoute(it.name, it.subtitle)) },
                onOpenPlayer = { nav.navigate(ROUTE_PLAYER) },
                onOpenAll = {
                    vm.openBrowse("all")
                    nav.navigate(ROUTE_BROWSE) { launchSingleTop = true }
                },
            )
        }
        composable(ROUTE_BROWSE) {
            BrowseScreen(
                vm = vm,
                onOpenAlbum = { nav.navigate(albumRoute(it.name, it.subtitle)) },
                onOpenArtist = { nav.navigate(artistRoute(it.name, it.subtitle)) },
                onOpenCreator = { view, name, subtitle ->
                    nav.navigate(creatorRoute(view, name, subtitle))
                },
                onOpenPlaylist = { id ->
                    vm.openBrowse("playlist:$id")
                },
                onOpenPlayer = { nav.navigate(ROUTE_PLAYER) },
            )
        }
        composable(ROUTE_SEARCH) {
            SearchScreen(vm, onOpenPlayer = { nav.navigate(ROUTE_PLAYER) })
        }
        composable(ROUTE_SETTINGS) {
            SettingsScreen(vm, onLoggedOut = { nav.popBackStack(ROUTE_HOME, false) })
        }
        composable(ROUTE_ALBUM) { backStackEntry ->
            val name = Uri.decode(backStackEntry.arguments?.getString("name").orEmpty())
            val subtitle = Uri.decode(backStackEntry.arguments?.getString("subtitle").orEmpty())
            LaunchedEffect(name) { vm.openAlbum(TVAlbumRef(name, subtitle)) }
            AlbumDetailScreen(vm, onPlay = { index -> vm.play(vm.detailTracks, index) })
        }
        composable(ROUTE_ARTIST) { backStackEntry ->
            val name = Uri.decode(backStackEntry.arguments?.getString("name").orEmpty())
            val subtitle = Uri.decode(backStackEntry.arguments?.getString("subtitle").orEmpty())
            LaunchedEffect(name) { vm.openArtist(TVArtistRef(name, subtitle)) }
            ArtistDetailScreen(vm, onPlay = { index -> vm.play(vm.detailTracks, index) })
        }
        composable(ROUTE_CREATOR) { backStackEntry ->
            val view = Uri.decode(backStackEntry.arguments?.getString("view").orEmpty())
            val name = Uri.decode(backStackEntry.arguments?.getString("name").orEmpty())
            val subtitle = Uri.decode(backStackEntry.arguments?.getString("subtitle").orEmpty())
            LaunchedEffect(view, name) { vm.openCreator(view, name, subtitle) }
            CreatorDetailScreen(vm, onPlay = { index -> vm.play(vm.detailTracks, index) })
        }
        composable(ROUTE_PLAYER) {
            NowPlayingScreen(vm, onOpenLyrics = { nav.navigate(ROUTE_LYRICS) })
        }
        composable(ROUTE_LYRICS) {
            LyricsScreen(vm)
        }
    }
}

/** 进页抢首焦点：电视上遥控器一进来就必须有东西可动。 */
@Composable
fun RequestInitialFocus(requester: FocusRequester) {
    LaunchedEffect(Unit) {
        runCatching { requester.requestFocus() }
    }
}

/** 统一的方向键处理：左右调进度，上下交给 Compose 自己找下一个焦点。 */
fun Modifier.seekKeys(onSeek: (Long) -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when (event.key) {
        Key.DirectionLeft -> {
            onSeek(-10_000); true
        }
        Key.DirectionRight -> {
            onSeek(10_000); true
        }
        else -> false
    }
}

fun clock(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}
