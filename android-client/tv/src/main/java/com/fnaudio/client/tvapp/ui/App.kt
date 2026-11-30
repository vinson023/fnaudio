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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.fnaudio.client.tvapp.ui.screens.AlbumsScreen
import com.fnaudio.client.tvapp.ui.screens.ArtistDetailScreen
import com.fnaudio.client.tvapp.ui.screens.ArtistsScreen
import com.fnaudio.client.tvapp.ui.screens.HomeScreen
import com.fnaudio.client.tvapp.ui.screens.LoginScreen
import com.fnaudio.client.tvapp.ui.screens.LyricsScreen
import com.fnaudio.client.tvapp.ui.screens.NowPlayingScreen
import com.fnaudio.client.tvapp.ui.screens.QueueScreen
import com.fnaudio.client.tvapp.ui.screens.SearchScreen
import com.fnaudio.client.tvapp.ui.screens.SettingsScreen
import com.fnaudio.client.tvapp.ui.screens.TracksScreen

private data class Destination(val route: String, val label: String)

private val DESTINATIONS = listOf(
    Destination("home", "首页"),
    Destination("albums", "专辑"),
    Destination("artists", "艺术家"),
    Destination("tracks", "曲目"),
    Destination("search", "搜索"),
    Destination("queue", "队列"),
    Destination("settings", "设置"),
)

private const val ROUTE_PLAYER = "player"
private const val ROUTE_LYRICS = "lyrics"
private const val ROUTE_ALBUM = "album/{name}/{subtitle}"
private const val ROUTE_ARTIST = "artist/{name}/{subtitle}"

fun albumRoute(name: String, subtitle: String): String =
    "album/${Uri.encode(name)}/${Uri.encode(subtitle)}"

fun artistRoute(name: String, subtitle: String): String =
    "artist/${Uri.encode(name)}/${Uri.encode(subtitle)}"

@Composable
fun FnTvApp(vm: TvViewModel) {
    if (!vm.hasProfile) {
        LoginScreen(vm)
        return
    }
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "home"
    val immersive = route == ROUTE_PLAYER || route == ROUTE_LYRICS

    Column(Modifier.fillMaxSize().background(FnColors.background)) {
        Row(Modifier.weight(1f)) {
            if (!immersive) {
                Drawer(nav, route)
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
private fun Drawer(nav: NavHostController, currentRoute: String) {
    Column(
        Modifier
            .width(232.dp)
            .fillMaxHeight()
            .background(FnColors.surface)
            .padding(horizontal = 12.dp, vertical = 24.dp),
    ) {
        BasicText(
            "fnAudio",
            style = FnType.section.copy(color = FnColors.accent),
            modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
        )
        BasicText(
            "客厅端 · TV",
            style = FnType.badge,
            modifier = Modifier.padding(start = 16.dp, bottom = 20.dp),
        )
        // 详情页属于它所在的段：专辑详情高亮「专辑」，而不是落回「首页」。
        val section = when {
            currentRoute.startsWith("album") -> "albums"
            currentRoute.startsWith("artist") -> "artists"
            else -> currentRoute
        }
        val first = DESTINATIONS.firstOrNull { section.startsWith(it.route) } ?: DESTINATIONS.first()
        DESTINATIONS.forEach { destination ->
            DrawerItem(
                label = destination.label,
                selected = destination.route == first.route,
                onClick = {
                    nav.navigate(destination.route) {
                        popUpTo("home") { inclusive = destination.route == "home" }
                        launchSingleTop = true
                    }
                },
            )
            Spacer(Modifier.height(4.dp))
        }
        Spacer(Modifier.weight(1f))
        BasicText(
            "搜索、歌词与队列都在左侧；\\n播放中按返回回到列表。",
            style = FnType.badge,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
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
    NavHost(navController = nav, startDestination = "home", modifier = Modifier.fillMaxSize()) {
        composable("home") {
            HomeScreen(
                vm = vm,
                onOpenAlbum = { nav.navigate(albumRoute(it.name, it.subtitle)) },
                onOpenArtist = { nav.navigate(artistRoute(it.name, it.subtitle)) },
                onOpenPlayer = { nav.navigate(ROUTE_PLAYER) },
                onOpenAlbums = { nav.navigate("albums") },
            )
        }
        composable("albums") {
            AlbumsScreen(vm, onOpen = { nav.navigate(albumRoute(it.name, it.subtitle)) })
        }
        composable("artists") {
            ArtistsScreen(vm, onOpen = { nav.navigate(artistRoute(it.name, it.subtitle)) })
        }
        composable("tracks") {
            TracksScreen(vm, onOpenPlayer = { nav.navigate(ROUTE_PLAYER) })
        }
        composable("search") {
            SearchScreen(vm, onOpenPlayer = { nav.navigate(ROUTE_PLAYER) })
        }
        composable("queue") {
            QueueScreen(vm, onOpenPlayer = { nav.navigate(ROUTE_PLAYER) })
        }
        composable("settings") {
            SettingsScreen(vm, onLoggedOut = { nav.popBackStack("home", false) })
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
