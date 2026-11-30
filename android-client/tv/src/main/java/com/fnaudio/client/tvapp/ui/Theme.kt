package com.fnaudio.client.tvapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 十英尺界面的一套最小组件集。
 *
 * 这里刻意不依赖 tv-material：TV 的交互差异几乎全部来自焦点与 D-pad，而这两件事
 * compose.foundation 已经提供；自己实现焦点态（缩放 + 描边）比跟随 tv-material 的
 * 版本节奏更稳，也让「焦点必须可见」这条要求只有一处实现。
 */
object FnColors {
    val background = Color(0xFF0B0D10)
    val surface = Color(0xFF141821)
    val surfaceHigh = Color(0xFF1C2230)
    val border = Color(0xFF2A3342)
    val accent = Color(0xFF4EA1FF)
    val accentSoft = Color(0xFF1B3A5C)
    val text = Color(0xFFE8EDF5)
    val textMuted = Color(0xFF93A0B4)
    val playing = Color(0xFF7FE3C0)
    val danger = Color(0xFFFF6B6B)
}

object FnType {
    val hero = TextStyle(color = FnColors.text, fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
    val section = TextStyle(color = FnColors.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    val card = TextStyle(color = FnColors.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    val cardSub = TextStyle(color = FnColors.textMuted, fontSize = 13.sp)
    val row = TextStyle(color = FnColors.text, fontSize = 17.sp)
    val rowSub = TextStyle(color = FnColors.textMuted, fontSize = 13.sp)
    val body = TextStyle(color = FnColors.text, fontSize = 16.sp)
    val muted = TextStyle(color = FnColors.textMuted, fontSize = 14.sp)
    val badge = TextStyle(color = FnColors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    val lyric = TextStyle(color = FnColors.text, fontSize = 22.sp)
    val lyricActive = TextStyle(color = FnColors.playing, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
}

/** 页面级容器：统一背景与 48dp 安全边距（overscan 5% 在 1080p 上约 54px）。 */
@Composable
fun FnScreen(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxSize()
            .background(FnColors.background)
            .padding(horizontal = 48.dp, vertical = 32.dp),
    ) {
        content()
    }
}

@Composable
fun FnSectionTitle(text: String, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(
        text = text,
        style = FnType.section,
        modifier = modifier.padding(bottom = 12.dp),
    )
}

@Composable
fun FnEmpty(message: String, hint: String? = null, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.text.BasicText(message, style = FnType.body)
        if (hint != null) {
            androidx.compose.foundation.text.BasicText(
                hint,
                style = FnType.muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
fun FnCardShape() = RoundedCornerShape(10.dp)

@Composable
fun FnRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) { content() }
}
