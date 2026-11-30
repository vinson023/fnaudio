package com.fnaudio.client.tvapp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.imageLoader
import com.fnaudio.client.tv.TvApi
import com.fnaudio.client.tvapp.TVAlbumRef
import com.fnaudio.client.tvapp.TVArtistRef
import com.fnaudio.client.tvapp.TvViewModel
import com.fnaudio.client.tvapp.ui.ActionButton
import com.fnaudio.client.tvapp.ui.FnColors
import com.fnaudio.client.tvapp.ui.FnEmpty
import com.fnaudio.client.tvapp.ui.FnScreen
import com.fnaudio.client.tvapp.ui.FnSectionTitle
import com.fnaudio.client.tvapp.ui.FnType
import com.fnaudio.client.tvapp.ui.PosterCard
import com.fnaudio.client.tvapp.ui.SectionRow
import com.fnaudio.client.tvapp.ui.TrackLine
import com.fnaudio.client.tvapp.ui.clock

@Composable
fun HomeScreen(
    vm: TvViewModel,
    onOpenAlbum: (TVAlbumRef) -> Unit,
    onOpenArtist: (TVArtistRef) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenAll: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FnScreen {
        if (vm.busy && vm.recent.isEmpty() && vm.albums.isEmpty()) {
            FnEmpty("正在读取曲库…", "首次进入需要索引 NAS 上的音乐")
            return@FnScreen
        }
        if (vm.status.isNotEmpty() && vm.recent.isEmpty() && vm.albums.isEmpty()) {
            FnEmpty("读取曲库失败", vm.status)
            return@FnScreen
        }
        if (vm.recent.isEmpty() && vm.albums.isEmpty()) {
            FnEmpty("曲库还是空的", "在手机或网页端添加音乐目录后，这里会自动出现")
            return@FnScreen
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "hero") {
                val hero = vm.nowPlaying ?: vm.recent.firstOrNull()
                Hero(
                    title = hero?.title ?: "fnAudio",
                    subtitle = listOfNotNull(hero?.artist, hero?.album).filter { it.isNotBlank() }
                        .joinToString(" · "),
                    imageUrl = hero?.let { vm.coverUrl(it) } ?: "",
                    imageLoader = vm.imageLoader,
                    actionLabel = if (vm.nowPlaying != null) "回到正在播放" else "从最近添加开始",
                    onAction = {
                        if (vm.nowPlaying != null) {
                            onOpenPlayer()
                        } else {
                            vm.recent.firstOrNull()?.let { vm.playOne(it, vm.recent) }
                        }
                    },
                    modifier = Modifier.focusRequester(focus),
                )
            }
            item(key = "recent") {
                SectionRow("最近添加", action = { ActionButton("全部音乐", onOpenAll) }) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        itemsIndexed(vm.recent, key = { index, track -> "$index:${track.id}" }) { _, track ->
                            PosterCard(
                                title = track.title,
                                subtitle = track.artist,
                                imageUrl = vm.coverUrl(track),
                                imageLoader = vm.imageLoader,
                                width = 190,
                                height = 190,
                                onClick = { vm.playOne(track, vm.recent) },
                            )
                        }
                    }
                }
            }
            item(key = "albums") {
                SectionRow("专辑") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        // 专辑名会重名（「精选」「Greatest Hits」），用下标做 key，
                        // 否则 LazyRow/Grid 会直接抛 duplicate key 崩掉。
                        itemsIndexed(vm.albums.take(40), key = { index, album -> "$index:${album.name}" }) { _, album ->
                            PosterCard(
                                title = album.name,
                                subtitle = album.subtitle,
                                imageUrl = vm.coverUrl(album),
                                imageLoader = vm.imageLoader,
                                onClick = { onOpenAlbum(TVAlbumRef(album.name, album.subtitle)) },
                            )
                        }
                    }
                }
            }
            item(key = "artists") {
                SectionRow("歌手") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        itemsIndexed(vm.artists.take(40), key = { index, artist -> "$index:${artist.name}" }) { _, artist ->
                            PosterCard(
                                title = artist.name,
                                subtitle = "${artist.trackCount} 首",
                                imageUrl = vm.coverUrl(artist),
                                imageLoader = vm.imageLoader,
                                width = 170,
                                height = 170,
                                onClick = { onOpenArtist(TVArtistRef(artist.name, artist.subtitle)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero(
    title: String,
    subtitle: String,
    imageUrl: String,
    imageLoader: coil.ImageLoader?,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(300.dp)
            .background(FnColors.surface),
    ) {
        if (imageUrl.isNotEmpty()) {
            coil.compose.AsyncImage(
                model = imageUrl,
                imageLoader = imageLoader ?: androidx.compose.ui.platform.LocalContext.current.imageLoader,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color(0xF00B0D10),
                            0.55f to Color(0x990B0D10),
                            1f to Color(0x330B0D10),
                        ),
                    ),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(32.dp)
                .width(620.dp),
        ) {
            BasicText("继续收听", style = FnType.badge)
            BasicText(title, style = FnType.hero, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                BasicText(subtitle, style = FnType.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(16.dp))
            ActionButton(actionLabel, onAction, primary = true)
        }
    }
}

/**
 * 一个浏览页服务左侧所有入口：曲目、分组（专辑/歌手/作曲者/类型）、文件夹、
 * 播放列表都走这里，所以「加一个入口」不需要再加一个页面。
 */
@Composable
fun BrowseScreen(
    vm: TvViewModel,
    onOpenAlbum: (TVAlbumRef) -> Unit,
    onOpenArtist: (TVArtistRef) -> Unit,
    onOpenCreator: (String, String, String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(vm.browseKey, vm.folderPath) { runCatching { focus.requestFocus() } }
    // 文件夹内部按返回先回上级目录，而不是直接退出到首页。
    BackHandler(enabled = vm.browseKey == "folders" && vm.folderPath.isNotEmpty()) {
        vm.goUpFolder()
    }
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(vm.browseTitle, style = FnType.section, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (vm.browseSubtitle.isNotEmpty()) {
                        BasicText(vm.browseSubtitle, style = FnType.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (vm.browseTracks.isNotEmpty()) {
                    ActionButton("播放全部", { vm.play(vm.browseTracks, 0); onOpenPlayer() }, primary = true)
                }
            }
            Spacer(Modifier.height(14.dp))
            when {
                vm.browseLoading -> FnEmpty("正在读取…")
                vm.browseError.isNotEmpty() -> FnEmpty("读取失败", vm.browseError)
                vm.browseFolders.isNotEmpty() || vm.browseKey == "folders" -> FolderList(vm, focus)
                vm.browsePlaylists.isNotEmpty() || vm.browseKey == "playlists" -> PlaylistList(vm, onOpenPlaylist)
                vm.browseGroups.isNotEmpty() -> GroupGrid(vm, focus, onOpenAlbum, onOpenArtist, onOpenCreator)
                vm.browseTracks.isNotEmpty() -> TrackList(vm, focus, onOpenPlayer)
                else -> FnEmpty("这里还没有内容")
            }
        }
    }
}

@Composable
private fun FolderList(vm: TvViewModel, focus: FocusRequester) {
    val rootsShown = vm.folderPath.isEmpty()
    if (vm.browseFolders.isEmpty() && vm.browseTracks.isEmpty()) {
        FnEmpty("这个目录里没有内容")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(vm.browseFolders, key = { index, folder -> "$index:${folder.root}:${folder.path}" }) { index, folder ->
            NavLine(
                icon = "📁",
                title = folder.name,
                subtitle = if (folder.trackCount > 0) "${folder.trackCount} 首" else "目录",
                modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
                onClick = {
                    if (rootsShown) vm.openFolder(folder.path, "") else vm.openFolder(vm.folderRoot, folder.path)
                },
            )
        }
        if (vm.browseTracks.isNotEmpty()) {
            item(key = "folder-tracks-title") {
                BasicText(
                    "本目录曲目 · ${vm.browseTracks.size}",
                    style = FnType.badge,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp, start = 8.dp),
                )
            }
            itemsIndexed(vm.browseTracks, key = { index, track -> "t$index:${track.id}" }) { index, track ->
                TrackLine(
                    index = index,
                    title = track.title,
                    subtitle = listOf(track.artist, track.format).filter { it.isNotBlank() }.joinToString(" · "),
                    trailing = clock(track.durationMs),
                    playing = vm.nowPlaying?.id == track.id,
                    onClick = { vm.play(vm.browseTracks, index) },
                )
            }
        }
    }
}

@Composable
private fun PlaylistList(vm: TvViewModel, onOpenPlaylist: (String) -> Unit) {
    if (vm.browsePlaylists.isEmpty()) {
        FnEmpty("还没有自建播放列表", "在手机或网页端新建后会出现在这里")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(vm.browsePlaylists, key = { index, list -> "$index:${list.id}" }) { _, list ->
            NavLine(
                icon = "♪",
                title = list.name,
                subtitle = "${list.trackIds.size} 首",
                onClick = { onOpenPlaylist(list.id) },
            )
        }
    }
}

@Composable
private fun GroupGrid(
    vm: TvViewModel,
    focus: FocusRequester,
    onOpenAlbum: (TVAlbumRef) -> Unit,
    onOpenArtist: (TVArtistRef) -> Unit,
    onOpenCreator: (String, String, String) -> Unit,
) {
    val size = if (vm.browseKey == "artists") 170 else 190
    LazyVerticalGrid(
        columns = GridCells.Adaptive(size.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(
            vm.browseGroups,
            key = { index, group -> "$index:${group.name}" },
        ) { index, group ->
            PosterCard(
                title = group.name,
                subtitle = if (group.subtitle.isNotEmpty()) group.subtitle else "${group.trackCount} 首",
                imageUrl = vm.coverUrl(group),
                imageLoader = vm.imageLoader,
                width = size,
                height = size,
                modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
                onClick = {
                    when (vm.browseKey) {
                        "albums" -> onOpenAlbum(TVAlbumRef(group.name, group.subtitle))
                        "artists" -> onOpenArtist(TVArtistRef(group.name, group.subtitle))
                        else -> onOpenCreator(vm.browseKey, group.name, group.subtitle)
                    }
                },
            )
        }
    }
}

@Composable
private fun TrackList(vm: TvViewModel, focus: FocusRequester, onOpenPlayer: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(vm.browseTracks, key = { index, track -> "$index:${track.id}" }) { index, track ->
            TrackLine(
                index = index,
                title = track.title,
                subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                trailing = clock(track.durationMs),
                playing = vm.nowPlaying?.id == track.id,
                modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
                onClick = {
                    vm.play(vm.browseTracks, index)
                    onOpenPlayer()
                },
            )
        }
    }
}

/** 目录 / 播放列表这类「进去看看」的行：没有序号，只有标题与计数。 */
@Composable
private fun NavLine(
    icon: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val background by animateColorAsState(
        if (focused) FnColors.surfaceHigh else Color.Transparent,
        tween(100),
        label = "nav-line",
    )
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(icon, style = FnType.rowSub, modifier = Modifier.width(44.dp))
        Column(Modifier.weight(1f)) {
            BasicText(title, style = FnType.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                BasicText(subtitle, style = FnType.rowSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        BasicText("›", style = FnType.rowSub)
    }
}

@Composable
private fun DetailScreen(
    vm: TvViewModel,
    title: String,
    subtitle: String,
    tracks: List<TvApi.Track>,
    loading: Boolean,
    onPlay: (Int) -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(tracks) { runCatching { focus.requestFocus() } }
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            BasicText(title, style = FnType.section, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                if (subtitle.isBlank()) "${tracks.size} 首" else "$subtitle · ${tracks.size} 首",
                style = FnType.muted,
            )
            Spacer(Modifier.height(16.dp))
            if (loading && tracks.isEmpty()) {
                FnEmpty("正在读取…")
                return@Column
            }
            if (tracks.isEmpty()) {
                FnEmpty("这里还没有曲目")
                return@Column
            }
            ActionButton("播放全部", { onPlay(0) }, primary = true)
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(tracks, key = { index, track -> "$index:${track.id}" }) { index, track ->
                    TrackLine(
                        index = index,
                        title = track.title,
                        subtitle = listOf(track.artist, track.format).filter { it.isNotBlank() }.joinToString(" · "),
                        trailing = clock(track.durationMs),
                        playing = vm.nowPlaying?.id == track.id,
                        onClick = { onPlay(index) },
                        modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
fun AlbumDetailScreen(vm: TvViewModel, onPlay: (Int) -> Unit) {
    DetailScreen(vm, vm.detailTitle, vm.detailSubtitle, vm.detailTracks, vm.detailLoading, onPlay)
}

@Composable
fun ArtistDetailScreen(vm: TvViewModel, onPlay: (Int) -> Unit) {
    DetailScreen(vm, vm.detailTitle, vm.detailSubtitle, vm.detailTracks, vm.detailLoading, onPlay)
}

@Composable
fun CreatorDetailScreen(vm: TvViewModel, onPlay: (Int) -> Unit) {
    DetailScreen(vm, vm.detailTitle, vm.detailSubtitle, vm.detailTracks, vm.detailLoading, onPlay)
}
