package com.fnaudio.client.tvapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.imageLoader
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
                    .size(400.dp)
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
                if (vm.playbackError.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    PlaybackErrorBanner(vm.playbackError, track.format)
                }
                Spacer(Modifier.height(24.dp))
                SeekRail(vm)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ActionButton("上一首", { vm.previous() })
                    ActionButton(if (vm.playing) "暂停" else "播放", { vm.toggle() }, primary = true)
                    ActionButton("下一首", { vm.next() })
                    ActionButton("歌词", onOpenLyrics)
                }
                Spacer(Modifier.weight(1f))
                BasicText("左右键快进/快退 10 秒 · 返回回到列表", style = FnType.badge)
            }
        }
    }
}

/**
 * 播放失败不再静默跳过：以前 ExoPlayer 报错就直接 `advance`，用户看到的只是
 * 「点了没反应」。这里给出可读原因，并顺着格式给一句能操作的提示。
 */
@Composable
private fun PlaybackErrorBanner(message: String, format: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x33FF5252))
            .border(1.dp, FnColors.danger, RoundedCornerShape(10.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        BasicText("这一首没能播放", style = FnType.row.copy(color = FnColors.danger))
        Spacer(Modifier.height(4.dp))
        BasicText(
            explain(message, format),
            style = FnType.rowSub,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun explain(message: String, format: String): String {
    val upper = message.uppercase()
    return when {
        upper.contains("UNSUPPORTED") || upper.contains("DECOD") ->
            "电视解不了这个格式（$format）。APE、WMA 这类需要服务端先转码；如果 NAS 上没有 ffmpeg 就会一直失败。"
        upper.contains("404") || upper.contains("NOT_FOUND") ->
            "服务器上找不到这个文件，可能已被移动或删除，重新扫描曲库后再试。"
        upper.contains("403") || upper.contains("401") || upper.contains("UNAUTHOR") ->
            "连接已失效，回到设置退出后重新登录。"
        upper.contains("TIMEOUT") || upper.contains("TIMED") ->
            "读取超时：NAS 或网络太慢，稍后再试。"
        else -> message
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

/**
 * 歌词页。
 *
 * LazyColumn 本身没有可聚焦的子项，遥控器上下键原本完全无效——「歌词不能滚动」
 * 就是这件事。现在整块列表是一个可聚焦区域：上下键按行滚动，左右键翻页；播放
 * 中仍会跟随当前行，但用户手动滚动后的几秒内不抢焦点。
 */
@Composable
fun LyricsScreen(vm: TvViewModel) {
    val track = vm.nowPlaying
    val listState = rememberLazyListState()
    val lines = vm.lyricsLines
    val timed = remember(lines) { lines.any { it.timeMs > 0 } }
    val activeIndex = if (timed && vm.positionMs > 0) {
        lines.indexOfLast { it.timeMs in 1..vm.positionMs }
    } else {
        -1
    }
    var cursor by remember(lines) { mutableIntStateOf(if (activeIndex > 0) activeIndex else 0) }
    var focused by remember { mutableStateOf(false) }

    // 自动跟随：只在「最近没有手动滚动」且确实有带时间戳的行时生效。
    LaunchedEffect(activeIndex) {
        val recentlyManual = System.currentTimeMillis() - vm.lyricsManualAt < 4000
        if (activeIndex >= 0 && !recentlyManual) cursor = activeIndex
    }
    LaunchedEffect(cursor, lines.size) {
        if (lines.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(cursor.coerceIn(0, lines.size - 1)) }
        }
    }

    FnScreen {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    "歌词 · ${track?.title ?: ""}",
                    style = FnType.section,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                BasicText(if (timed) "上下键滚动 · 自动跟随" else "上下键滚动", style = FnType.badge)
            }
            Spacer(Modifier.height(12.dp))
            when (vm.lyricsState) {
                TvViewModel.LyricState.LOADING -> FnEmpty("正在读取歌词…")
                TvViewModel.LyricState.PENDING -> FnEmpty("歌词还在匹配中", "稍后重新进入本页会再试一次")
                TvViewModel.LyricState.EMPTY -> FnEmpty("这首歌没有歌词")
                TvViewModel.LyricState.FAILED -> FnEmpty("读取歌词失败", "检查 NAS 是否在线")
                else -> if (lines.isEmpty()) FnEmpty("这首歌没有歌词") else Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            if (focused) 2.dp else 1.dp,
                            if (focused) FnColors.accent else Color.Transparent,
                            RoundedCornerShape(10.dp),
                        )
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val step = when (event.key) {
                                Key.DirectionUp -> -1
                                Key.DirectionDown -> 1
                                Key.DirectionLeft -> -6
                                Key.DirectionRight -> 6
                                else -> 0
                            }
                            if (step == 0) return@onPreviewKeyEvent false
                            cursor = (cursor + step).coerceIn(0, (lines.size - 1).coerceAtLeast(0))
                            vm.noteLyricsManualScroll()
                            true
                        },
                ) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 18.dp, horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val isActive = index == activeIndex
                            val isCursor = index == cursor && focused
                            BasicText(
                                line.text,
                                style = when {
                                    isActive -> FnType.lyricActive
                                    index == cursor -> FnType.lyricActive.copy(
                                        color = FnColors.text,
                                    )
                                    else -> FnType.lyric
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            isActive -> FnColors.accentSoft
                                            isCursor -> FnColors.surfaceHigh
                                            else -> Color.Transparent
                                        },
                                    )
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
