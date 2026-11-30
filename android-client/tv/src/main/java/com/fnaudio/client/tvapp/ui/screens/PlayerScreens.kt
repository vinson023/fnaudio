package com.fnaudio.client.tvapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import coil.imageLoader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fnaudio.client.tvapp.TvViewModel
import com.fnaudio.client.tvapp.ui.ActionButton
import com.fnaudio.client.tvapp.ui.FnColors
import com.fnaudio.client.tvapp.ui.FnEmpty
import com.fnaudio.client.tvapp.ui.FnScreen
import com.fnaudio.client.tvapp.ui.FnType
import com.fnaudio.client.tvapp.ui.clock
import com.fnaudio.client.tvapp.ui.seekKeys

@Composable
fun NowPlayingScreen(vm: TvViewModel, onOpenLyrics: () -> Unit) {
    val track = vm.nowPlaying
    FnScreen {
        if (track == null) {
            FnEmpty("还没有播放中的曲目", "从首页或曲目列表按确认键开始")
            return@FnScreen
        }
        Row(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .size(420.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(FnColors.surface),
            ) {
                val cover = vm.coverUrl(track)
                if (cover.isNotEmpty()) {
                    coil.compose.AsyncImage(
                        model = cover,
                        imageLoader = vm.imageLoader ?: androidx.compose.ui.platform.LocalContext.current.imageLoader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(40.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                BasicText("正在播放", style = FnType.badge)
                Spacer(Modifier.height(8.dp))
                BasicText(track.title, style = FnType.hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
                BasicText(
                    listOf(track.artist, track.album, track.format)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = FnType.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(28.dp))
                SeekRail(vm)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ActionButton("上一首", { vm.previous() })
                    ActionButton(if (vm.playing) "暂停" else "播放", { vm.toggle() }, primary = true)
                    ActionButton("下一首", { vm.next() })
                    ActionButton("歌词", onOpenLyrics)
                }
                Spacer(Modifier.weight(1f))
                BasicText(
                    "左右键快进/快退 10 秒 · 返回回到列表",
                    style = FnType.badge,
                )
            }
        }
    }
}

/**
 * 进度条：焦点在轨道上时左右键直接 seek，屏幕上同时给出当前位置与总时长。
 * 电视上拖拽不可用，键盘步进是唯一正确的交互。
 */
@Composable
private fun SeekRail(vm: TvViewModel) {
    var focused by remember { mutableStateOf(false) }
    val progress = if (vm.durationMs > 0) (vm.positionMs.toFloat() / vm.durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (focused) FnColors.surfaceHigh else Color.Transparent)
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .seekKeys { delta -> vm.seekTo((vm.positionMs + delta).coerceAtLeast(0)) }
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(FnColors.border),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(FnColors.accent),
                )
            }
            Spacer(Modifier.width(16.dp))
            BasicText("${clock(vm.positionMs)} / ${clock(vm.durationMs)}", style = FnType.rowSub)
        }
    }
}

@Composable
fun LyricsScreen(vm: TvViewModel) {
    val track = vm.nowPlaying
    val listState = rememberLazyListState()
    val lines = vm.lyricsLines
    val activeIndex = if (lines.isNotEmpty() && vm.positionMs > 0) {
        lines.indexOfLast { it.timeMs in 1..vm.positionMs }.coerceAtLeast(0)
    } else {
        -1
    }
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            runCatching { listState.animateScrollToItem(activeIndex) }
        }
    }
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            BasicText("歌词 · ${track?.title ?: ""}", style = FnType.section, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            when (vm.lyricsState) {
                TvViewModel.LyricState.LOADING -> FnEmpty("正在读取歌词…")
                TvViewModel.LyricState.PENDING -> FnEmpty("歌词还在匹配中", "稍后重新进入本页会再试一次")
                TvViewModel.LyricState.EMPTY -> FnEmpty("这首歌没有歌词")
                TvViewModel.LyricState.FAILED -> FnEmpty("读取歌词失败", "检查 NAS 是否在线")
                else -> if (lines.isEmpty()) FnEmpty("这首歌没有歌词") else LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(lines) { index, line ->
                        BasicText(
                            line.text,
                            style = if (index == activeIndex) FnType.lyricActive else FnType.lyric,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
