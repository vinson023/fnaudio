package com.fnaudio.client.tvapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fnaudio.client.tvapp.TvViewModel
import com.fnaudio.client.tvapp.ui.ActionButton
import com.fnaudio.client.tvapp.ui.DrawerItem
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
                    itemsIndexed(vm.searchResults, key = { index, track -> "$index:${track.id}" }) { _, track ->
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
            BasicText("搜索曲目、专辑、歌手", style = FnType.muted)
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
    // 地址与账号来自明文提示（见 TvViewModel.hintHost），密码永远不预填。
    var host by remember { mutableStateOf(vm.hintHost) }
    var port by remember { mutableStateOf(vm.hintPort.ifBlank { "5666" }) }
    var user by remember { mutableStateOf(vm.hintUser) }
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
            if (vm.storeError.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                BasicText(vm.storeError, style = FnType.badge.copy(color = FnColors.danger))
            }
            // 正常情况下恢复成功时根本走不到这一页；只有存档读不出来时才会
            // 落到这里，此时把已保存的服务器列出来，至少不用重新记地址。
            if (vm.savedProfiles.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                BasicText("已保存的服务器", style = FnType.badge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    vm.savedProfiles.take(3).forEach { saved ->
                        ActionButton(
                            "${saved.name.ifBlank { saved.host }} · ${saved.host}:${saved.port}",
                            onClick = { vm.reconnect(saved) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 令牌过期时的重登页。
 *
 * 档案还在（地址、账号、密码都在加密存储里），只是 token 失效；把整张登录表
 * 单再摆一遍会让人以为"又没记住我"，所以这里只要求一次密码，并提供"换一个
 * 服务器"这条明确的退路。
 */
@Composable
fun ReauthScreen(vm: TvViewModel, onSwitchServer: () -> Unit) {
    var password by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
    FnScreen {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            BasicText("登录已过期", style = FnType.hero)
            BasicText(
                "服务器与账号都还记着，输入一次密码就能继续。",
                style = FnType.muted,
            )
            Spacer(Modifier.height(24.dp))
            InfoLine("服务器", "${vm.profile?.host ?: "-"}:${vm.profile?.port ?: "-"}")
            InfoLine("账号", vm.profile?.username ?: "-")
            Spacer(Modifier.height(20.dp))
            FormField(
                "密码",
                password,
                { password = it },
                Modifier.focusRequester(field),
                password = true,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActionButton(
                    if (vm.busy) "连接中…" else "重新登录",
                    { vm.reauthenticate(password) },
                    primary = true,
                )
                ActionButton("换一个服务器", onSwitchServer)
            }
            if (vm.status.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                BasicText(vm.status, style = FnType.muted.copy(color = FnColors.danger))
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, style = FnType.muted, modifier = Modifier.width(120.dp))
        BasicText(value, style = FnType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

// ---------------------------------------------------------------------- settings

/**
 * 设置：左侧分组名与网页端**同序同名**，右侧是该组的当前值。
 *
 * 电视上没有键盘也没有指针，改 NAS 侧配置（目录、数据源、Tag 写回…）在这里只会
 * 变成一个难用的表单，所以这些分组只如实展示「现在是什么」，并写明去手机/网页端
 * 修改；真正属于电视的（本机解码、遥控器音量、十英尺主题）才在这里解释清楚。
 */
private data class SettingsGroup(
    val id: String,
    val title: String,
    val rows: List<Pair<String, String>> = emptyList(),
    val note: String = "",
)

@Composable
fun SettingsScreen(vm: TvViewModel, onLoggedOut: () -> Unit) {
    LaunchedEffect(Unit) { vm.loadDiagnostics() }
    val status = vm.libraryStatus
    val runtime = vm.runtime
    val groups = listOf(
        SettingsGroup(
            "library",
            "音乐目录",
            listOf(
                "曲库曲目" to "${status?.trackCount ?: vm.allTracks.size} 首",
                "音乐目录" to "${status?.rootCount ?: 0} 个",
            ),
            "添加或移除目录请在手机或网页端的设置里操作。",
        ),
        SettingsGroup(
            "library-health",
            "目录健康",
            listOf(
                "扫描状态" to when {
                    status == null -> "未读取"
                    status.scanning -> "正在扫描"
                    else -> "空闲"
                },
                "最近错误" to (status?.lastError?.takeIf { it.isNotBlank() } ?: "无"),
            ),
            "扫描由服务端执行，这里只显示结果；需要重扫用下方「重新扫描」。",
        ),
        SettingsGroup(
            "playback-output",
            "播放输出",
            listOf("当前输出" to "电视本机解码（ExoPlayer）"),
            "电视端固定本机解码：声音从电视的 HDMI / 光纤输出，不经过 NAS 的 DAC。",
        ),
        SettingsGroup(
            "playback-volume",
            "输出音量",
            listOf("音量控制" to "电视遥控器 / 系统音量"),
            "电视端不接管 NAS 的音量策略，调的是电视自己的输出电平。",
        ),
        SettingsGroup(
            "playback-sleep",
            "睡眠定时",
            listOf("定时关闭" to "未设置"),
            "睡眠定时在手机或网页端设置。",
        ),
        SettingsGroup(
            "playback-identity",
            "设备身份",
            listOf("渲染器名称" to (runtime?.rendererName?.takeIf { it.isNotBlank() } ?: "-")),
            "DLNA 渲染器的名字在网页端「设备身份」里改。",
        ),
        SettingsGroup(
            "metadata-basics",
            "基础与安全",
            note = "元数据的语言、封面策略等属于服务端配置，请在手机或网页端修改。",
        ),
        SettingsGroup(
            "metadata-providers",
            "数据源",
            note = "数据源与密钥属于服务端配置，请在手机或网页端修改。",
        ),
        SettingsGroup(
            "metadata-tasks",
            "补全任务",
            note = "补全队列与失败重试在网页端的「补全任务」里查看。",
        ),
        SettingsGroup(
            "metadata-tags",
            "Tag 写回",
            note = "会修改音乐文件的写回操作只在网页端提供，电视端不给入口。",
        ),
        SettingsGroup(
            "network-dlna",
            "DLNA 设备",
            listOf("DLNA 渲染器" to if (runtime?.dlnaRenderer == true) "已开启" else "已关闭"),
            "开关在网页端「DLNA 设备」里。",
        ),
        SettingsGroup(
            "network-port",
            "运行端口",
            listOf("当前连接" to "${vm.profile?.host ?: "-"}:${vm.profile?.port ?: "-"}"),
        ),
        SettingsGroup(
            "network-pool",
            "曲库连接池",
            listOf("连接池" to if (runtime?.connectionPool == true) "启用" else "关闭"),
            "连接池选项在网页端配置。",
        ),
        SettingsGroup(
            "appearance-theme",
            "主题",
            listOf("主题" to "深色（十英尺）"),
            "电视端固定深色主题：客厅距离下浅色背景会明显刺眼。",
        ),
        SettingsGroup(
            "advanced-paging",
            "列表分页",
            listOf("每页曲目" to "500 首"),
            "电视端按屏取用，滚到底再取下一页；分页大小在网页端可调。",
        ),
        SettingsGroup(
            "advanced-cache",
            "歌词缓存",
            listOf("缓存上限" to lyricsCacheLabel(runtime?.lyricsCacheBytes ?: 0)),
        ),
        SettingsGroup(
            "advanced-maintenance",
            "数据维护",
            note = "重建索引、清理缓存等不可撤销操作只在网页端提供。",
        ),
        SettingsGroup(
            "about",
            "关于",
            listOf(
                "服务端版本" to (vm.serverVersion.takeIf { it.isNotBlank() } ?: "读取中…"),
                "客户端版本" to vm.clientVersion,
                "服务器" to (vm.profile?.host ?: "-"),
                "自动登录" to if (vm.profilePersisted) "已保存" else "未保存（仅本次有效）",
            ),
            (
                vm.storeError.ifEmpty {
                    "两端共用同一份账号状态；收藏与播放列表在这里只读。"
                }
                ),
        ),
    )

    var selectedId by remember { mutableStateOf("library") }
    val selected = groups.firstOrNull { it.id == selectedId } ?: groups.first()
    val listState = rememberLazyListState()
    val firstItem = remember { FocusRequester() }
    // 导航进来不会自动给焦点：电视上焦点落在哪儿必须由页面自己说清楚。
    LaunchedEffect(Unit) { runCatching { firstItem.requestFocus() } }

    FnScreen {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(240.dp).fillMaxSize().padding(end = 20.dp)) {
                BasicText("设置", style = FnType.section)
                Spacer(Modifier.height(12.dp))
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(groups, key = { _, group -> group.id }) { index, group ->
                        DrawerItem(
                            label = group.title,
                            selected = group.id == selectedId,
                            modifier = if (index == 0) Modifier.focusRequester(firstItem) else Modifier,
                            onClick = { selectedId = group.id },
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxSize()) {
                BasicText(selected.title, style = FnType.section)
                Spacer(Modifier.height(16.dp))
                selected.rows.forEach { (label, value) ->
                    InfoRow(label, value)
                }
                if (selected.note.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    BasicText(selected.note, style = FnType.muted)
                }
                Spacer(Modifier.height(24.dp))
                when (selected.id) {
                    "library", "library-health" -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ActionButton(
                            if (vm.diagnosticsLoading) "扫描中…" else "重新扫描",
                            { vm.rescanLibrary() },
                            primary = true,
                        )
                    }
                    "about" -> Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            ActionButton("重新扫描曲库", { vm.rescanLibrary() }, primary = true)
                            ActionButton("刷新曲库", {
                                vm.loadDiagnostics()
                            })
                        }
                        Spacer(Modifier.height(16.dp))
                        ActionButton("退出登录", {
                            vm.logout()
                            onLoggedOut()
                        })
                    }
                }
                if (vm.status.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    BasicText(vm.status, style = FnType.muted.copy(color = FnColors.danger))
                }
            }
        }
    }
}

private fun lyricsCacheLabel(bytes: Long): String {
    if (bytes <= 0) return "未设置"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1) "%.0f MB".format(mb) else "${bytes / 1024} KB"
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = FnType.muted, modifier = Modifier.width(160.dp))
        BasicText(value, style = FnType.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
