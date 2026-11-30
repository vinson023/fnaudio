package com.fnaudio.client.tvapp.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import coil.imageLoader
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    onOpenAlbums: () -> Unit,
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
            item {
                val hero = vm.nowPlaying ?: vm.recent.firstOrNull()
                Hero(
                    title = hero?.title ?: "fnAudio",
                    subtitle = listOfNotNull(hero?.artist, hero?.album).filter { it.isNotBlank() }
                        .joinToString(" · "),
                    imageUrl = hero?.let { vm.coverUrl(it) } ?: "",
                    imageLoader = vm.imageLoader,
                    actionLabel = if (vm.nowPlaying != null) "回到正在播放" else "从最近播放开始",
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
            item {
                SectionRow("最近播放") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        items(vm.recent, key = { it.id }) { track ->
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
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FnSectionTitle("专辑", Modifier.weight(1f))
                    ActionButton("全部专辑", onOpenAlbums)
                }
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                ) {
                    items(vm.albums.take(40)) { album ->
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
            item {
                SectionRow("艺术家") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        items(vm.artists.take(40)) { artist ->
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

@Composable
fun AlbumsScreen(vm: TvViewModel, onOpen: (TVAlbumRef) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            FnSectionTitle("专辑 · ${vm.albums.size}")
            if (vm.albums.isEmpty()) {
                FnEmpty(if (vm.busy) "正在读取…" else "没有专辑")
                return@Column
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(190.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(vm.albums, key = { it.name }) { album ->
                    PosterCard(
                        title = album.name,
                        subtitle = album.subtitle,
                        imageUrl = vm.coverUrl(album),
                        imageLoader = vm.imageLoader,
                        modifier = if (album === vm.albums.first()) Modifier.focusRequester(focus) else Modifier,
                        onClick = { onOpen(TVAlbumRef(album.name, album.subtitle)) },
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistsScreen(vm: TvViewModel, onOpen: (TVArtistRef) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            FnSectionTitle("艺术家 · ${vm.artists.size}")
            if (vm.artists.isEmpty()) {
                FnEmpty(if (vm.busy) "正在读取…" else "没有艺术家")
                return@Column
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(170.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(vm.artists, key = { it.name }) { artist ->
                    PosterCard(
                        title = artist.name,
                        subtitle = "${artist.trackCount} 首",
                        imageUrl = vm.coverUrl(artist),
                        imageLoader = vm.imageLoader,
                        width = 170,
                        height = 170,
                        modifier = if (artist === vm.artists.first()) Modifier.focusRequester(focus) else Modifier,
                        onClick = { onOpen(TVArtistRef(artist.name, artist.subtitle)) },
                    )
                }
            }
        }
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
                FnEmpty("这张专辑还没有曲目")
                return@Column
            }
            ActionButton("播放全部", { onPlay(0) }, primary = true)
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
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
fun TracksScreen(vm: TvViewModel, onOpenPlayer: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            FnSectionTitle("曲目 · ${vm.allTracks.size}")
            if (vm.allTracks.isEmpty()) {
                FnEmpty(if (vm.busy) "正在读取…" else "曲库为空")
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(vm.allTracks, key = { _, track -> track.id }) { index, track ->
                    TrackLine(
                        index = index,
                        title = track.title,
                        subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                        trailing = clock(track.durationMs),
                        playing = vm.nowPlaying?.id == track.id,
                        onClick = {
                            vm.play(vm.allTracks, index)
                            onOpenPlayer()
                        },
                        modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
fun QueueScreen(vm: TvViewModel, onOpenPlayer: () -> Unit) {
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            FnSectionTitle("播放队列 · ${vm.queue.size}")
            if (vm.queue.isEmpty()) {
                FnEmpty("队列是空的", "在曲目或专辑里按确认键开始播放")
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(vm.queue, key = { _, track -> track.id }) { index, track ->
                    TrackLine(
                        index = index,
                        title = track.title,
                        subtitle = track.artist,
                        trailing = clock(track.durationMs),
                        playing = vm.nowPlaying?.id == track.id,
                        onClick = {
                            vm.play(vm.queue, index)
                            onOpenPlayer()
                        },
                    )
                }
            }
        }
    }
}
