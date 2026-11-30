package com.fnaudio.client.tvapp.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.ImageLoader
import coil.compose.AsyncImage

/** 焦点态的统一实现：1.06 倍缩放 + 2dp 描边 + 表面提亮，三件事同时出现。 */
@Composable
private fun focusVisual(focused: Boolean): Pair<Float, Color> {
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(120), label = "scale")
    val border by animateColorAsState(if (focused) FnColors.accent else Color.Transparent, tween(120), label = "border")
    return scale to border
}

@Composable
fun PosterCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    imageLoader: ImageLoader?,
    modifier: Modifier = Modifier,
    width: Int = 200,
    height: Int = 260,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val (scale, border) = focusVisual(focused)
    val loader = imageLoader ?: LocalContext.current.imageLoader
    Column(
        modifier
            .width(width.dp)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(height.dp)
                .clip(FnCardShape())
                .background(FnColors.surface)
                .border(2.dp, border, FnCardShape()),
        ) {
            if (!imageUrl.isNullOrEmpty()) {
                AsyncImage(
                    model = imageUrl,
                    imageLoader = loader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(FnCardShape())
                        .then(if (scale != 1f) Modifier else Modifier),
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Color(0xCC000000),
                        ),
                    ),
            )
        }
        BasicText(
            title,
            style = FnType.card,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (subtitle.isNotEmpty()) {
            BasicText(
                subtitle,
                style = FnType.cardSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 一行「标题 + 横向列表」，首页与详情页共用。
 *
 * [action] 是可选的右对齐入口（例如「全部音乐」）：放在标题行里而不是列表末尾，
 * 遥控器上下移动时焦点顺序才和视觉顺序一致。
 */
@Composable
fun SectionRow(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(bottom = 28.dp)) {
        if (action == null) {
            FnSectionTitle(title)
        } else {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FnSectionTitle(title, Modifier.weight(1f))
                action()
            }
        }
        content()
    }
}

@Composable
fun TrackLine(
    index: Int,
    title: String,
    subtitle: String,
    trailing: String,
    playing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val background by animateColorAsState(
        when {
            focused -> FnColors.surfaceHigh
            playing -> FnColors.surface
            else -> Color.Transparent
        },
        tween(100),
        label = "track-bg",
    )
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            if (playing) "▶" else "%02d".format(index + 1),
            style = if (playing) FnType.rowSub.copy(color = FnColors.playing) else FnType.rowSub,
            modifier = Modifier.width(44.dp),
        )
        Column(Modifier.weight(1f)) {
            BasicText(
                title,
                style = if (playing) FnType.row.copy(color = FnColors.playing) else FnType.row,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                BasicText(subtitle, style = FnType.rowSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        BasicText(trailing, style = FnType.rowSub, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
fun ActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(
        if (focused) FnColors.accent else FnColors.border,
        tween(120),
        label = "button-border",
    )
    val fill by animateColorAsState(
        when {
            focused && primary -> FnColors.accent
            focused -> FnColors.surfaceHigh
            primary -> FnColors.accentSoft
            else -> FnColors.surface
        },
        tween(120),
        label = "button-fill",
    )
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(fill)
            .border(2.dp, border, RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
    ) {
        BasicText(label, style = if (primary) FnType.body else FnType.body)
    }
}

/** 左侧常驻抽屉的一项。焦点与选中是两种不同的状态，颜色也要分开。 */
@Composable
fun DrawerItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val background by animateColorAsState(
        when {
            focused -> FnColors.accentSoft
            selected -> FnColors.surface
            else -> Color.Transparent
        },
        tween(100),
        label = "drawer-bg",
    )
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 3.dp, height = 18.dp)
                .background(if (selected || focused) FnColors.accent else Color.Transparent, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(12.dp))
        BasicText(
            label,
            style = if (selected) FnType.row.copy(color = FnColors.accent) else FnType.row,
        )
    }
}

@Composable
fun FnDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(FnColors.border))
}
