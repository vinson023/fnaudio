package com.fnaudio.client.tvapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.fnaudio.client.tv.TvApi
import com.fnaudio.client.tvapp.TvViewModel
import com.fnaudio.client.tvapp.ui.ActionButton
import com.fnaudio.client.tvapp.ui.FnColors
import com.fnaudio.client.tvapp.ui.FnEmpty
import com.fnaudio.client.tvapp.ui.FnScreen
import com.fnaudio.client.tvapp.ui.FnType
import com.fnaudio.client.tvapp.ui.TrackLine
import com.fnaudio.client.tvapp.ui.clock

@Composable
fun SearchScreen(vm: TvViewModel, onOpenPlayer: () -> Unit) {
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            BasicText("搜索", style = FnType.section)
            Spacer(Modifier.height(12.dp))
            SearchField(
                value = vm.searchQuery,
                onValueChange = vm::search,
                modifier = Modifier.fillMaxWidth().focusRequester(field),
            )
            Spacer(Modifier.height(20.dp))
            when {
                vm.searchQuery.trim().length < 2 -> FnEmpty("输入两个字符以上开始搜索", "遥控器按确认键调出键盘")
                vm.searchRunning -> FnEmpty("正在搜索…")
                vm.searchResults.isEmpty() -> FnEmpty("没有找到结果")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(vm.searchResults, key = { it.id }) { track ->
                        TrackLine(
                            index = vm.searchResults.indexOf(track),
                            title = track.title,
                            subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                            trailing = clock(track.durationMs),
                            playing = vm.nowPlaying?.id == track.id,
                            onClick = {
                                vm.playOne(track, vm.searchResults)
                                onOpenPlayer()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(FnColors.surface)
            .border(2.dp, if (focused) FnColors.accent else FnColors.border, RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        if (value.isEmpty()) {
            BasicText("搜索曲目、专辑、艺术家", style = FnType.muted)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = FnType.body,
            cursorBrush = SolidColor(FnColors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun LoginScreen(vm: TvViewModel) {
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("5666") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    FnScreen {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            BasicText("fnAudio TV", style = FnType.hero.copy(color = FnColors.accent))
            BasicText("连接你的飞牛 NAS", style = FnType.muted)
            Spacer(Modifier.height(28.dp))
            FormField("服务器地址", host, { host = it }, Modifier.focusRequester(first))
            Spacer(Modifier.height(12.dp))
            FormField("端口", port, { port = it }, keyboardType = KeyboardType.Number)
            Spacer(Modifier.height(12.dp))
            FormField("用户名", user, { user = it })
            Spacer(Modifier.height(12.dp))
            FormField("密码", password, { password = it }, password = true)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActionButton(
                    if (vm.busy) "连接中…" else "连接",
                    { vm.login(host, port, user, password) },
                    primary = true,
                )
            }
            if (vm.status.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                BasicText(vm.status, style = FnType.muted.copy(color = FnColors.danger))
            }
        }
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.width(520.dp)) {
        BasicText(label, style = FnType.badge)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(FnColors.surface)
                .border(2.dp, if (focused) FnColors.accent else FnColors.border, RoundedCornerShape(10.dp))
                .onFocusChanged { focused = it.isFocused }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = FnType.body,
                cursorBrush = SolidColor(FnColors.accent),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun SettingsScreen(vm: TvViewModel, onLoggedOut: () -> Unit) {
    FnScreen {
        Column(Modifier.fillMaxSize()) {
            BasicText("设置", style = FnType.section)
            Spacer(Modifier.height(20.dp))
            InfoRow("服务器", vm.profile?.host ?: "-")
            InfoRow("端口", vm.profile?.port?.toString() ?: "-")
            InfoRow("用户", vm.profile?.username ?: "-")
            InfoRow("曲目", "${vm.allTracks.size} 首")
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActionButton("刷新曲库", { })
                ActionButton("退出登录", {
                    vm.logout()
                    onLoggedOut()
                })
            }
            Spacer(Modifier.height(16.dp))
            BasicText(
                "TV 端只读取收藏与播放列表，写入请用手机端；两侧共用同一份账号状态。",
                style = FnType.muted,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = FnType.muted, modifier = Modifier.width(140.dp))
        BasicText(value, style = FnType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
