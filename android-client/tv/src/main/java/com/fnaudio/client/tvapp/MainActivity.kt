package com.fnaudio.client.tvapp

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.session.MediaSession
import com.fnaudio.client.tvapp.ui.FnTvApp

class MainActivity : ComponentActivity() {

    private var mediaSession: MediaSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: TvViewModel = viewModel()
            // 播放期间保持亮屏；只在这一件事上动 window flag，暂停立刻撤销。
            DisposableEffect(vm.playing) {
                if (vm.playing) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            DisposableEffect(vm.hasProfile) {
                if (vm.hasProfile) attachSession(vm.playerOrNull()) else attachSession(null)
                onDispose { }
            }
            FnTvApp(vm)
        }
    }

    /**
     * 媒体键交给 MediaSession，而不是自己拦 key：电视遥控器的按键语义由系统分派，
     * 自己拦会漏掉蓝牙遥控与 CEC。
     */
    private fun attachSession(player: androidx.media3.common.Player?) {
        mediaSession?.release()
        mediaSession = player?.let { MediaSession.Builder(this, it).build() }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
