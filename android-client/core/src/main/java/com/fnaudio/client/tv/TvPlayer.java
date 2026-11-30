package com.fnaudio.client.tv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

import com.fnaudio.client.network.HttpClientFactory;

import okhttp3.OkHttpClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Local playback for the television client.
 *
 * <p>The phone app hands playback to a MediaSessionService so the music keeps
 * running while the WebView is in the background. A TV client never leaves the
 * foreground, so it owns one {@link ExoPlayer} directly. That removes the
 * controller handshake, the notification, and the session token dance from the
 * critical path while keeping the same server-side stream endpoint.
 *
 * <p>Queue semantics deliberately mirror the WebView: the queue is an ordered
 * list plus a cursor, "next" advances the cursor, and the end of the list either
 * stops or wraps depending on {@link #setRepeatAll(boolean)}. Shuffle picks a
 * random index other than the current one on every advance, exactly like
 * {@code PlaybackCore.next_track()}, rather than pre-shuffling the list.
 */
public final class TvPlayer {
    public interface Listener {
        void onTrackChanged(@Nullable TvApi.Track track, int index);
        void onPlayingChanged(boolean playing);
        void onProgress(long positionMs, long durationMs);
        void onQueueChanged();

        /**
         * One item could not be played. The television has no console, so this
         * is the only chance to say <em>why</em> instead of silently skipping -
         * which is what made "点了没反应" indistinguishable from a stuck queue.
         */
        default void onPlaybackError(@Nullable TvApi.Track track, String message) {
            // 默认空实现：旧界面（仍随手机包发布的电视入口）没有错误提示位置，
            // 不该因为播放器多了一个回调就编译不过。
        }
    }

    private static final long TICK_MS = 500L;

    private final Context context;
    private final TvApi api;
    private final ExoPlayer player;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<TvApi.Track> queue = new ArrayList<>();

    @Nullable private Listener listener;
    private int cursor = -1;
    private boolean repeatAll;
    private boolean shuffle;
    private boolean ticking;
    /** Consecutive failures; a whole queue of dead files must stop, not loop. */
    private int consecutiveErrors;
    private final java.util.Random random = new java.util.Random();

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (listener != null) {
                listener.onProgress(player.getCurrentPosition(), player.getDuration());
            }
            if (ticking) handler.postDelayed(this, TICK_MS);
        }
    };

    public TvPlayer(Context context, TvApi api) {
        this.context = context.getApplicationContext();
        this.api = api;
        this.player = buildPlayer();
        player.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean isPlaying) {
                if (listener != null) listener.onPlayingChanged(isPlaying);
                setTicking(isPlaying);
            }

            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) advance(true);
                if (state == Player.STATE_READY) {
                    consecutiveErrors = 0;
                    if (listener != null) {
                        listener.onProgress(player.getCurrentPosition(), player.getDuration());
                        listener.onPlaybackError(null, "");
                    }
                }
            }

            @Override public void onPlayerError(PlaybackException error) {
                // A dead track must not freeze the queue, but a queue where every
                // item is dead must not spin either: each failure used to advance
                // to the next item, so an album of unsupported files walked the
                // whole list at network speed and ended on an empty screen.
                consecutiveErrors++;
                TvApi.Track failed = current();
                if (listener != null) {
                    listener.onPlaybackError(failed, describe(error));
                }
                if (consecutiveErrors >= Math.max(1, queue.size())) {
                    player.pause();
                    if (listener != null) listener.onPlayingChanged(false);
                    return;
                }
                advance(true);
            }
        });
    }

    private ExoPlayer buildPlayer() {
        // 用与曲库请求同一个 OkHttp 客户端，而不是自己拼 Authorization/Cookie：
        // 访问码、会话 Cookie、自签名证书的信任策略都封装在 HttpClientFactory 里，
        // 手写一份只在"有 token 的档案"上是对的——webSession 档案会连一个鉴权头
        // 都没有，播放请求直接 401。
        OkHttpClient mediaClient = HttpClientFactory.createMediaClient(context, api.profile())
                .newBuilder()
                // 首次播放 APE / DSD 时服务端是同步转码后才发第一个字节，一张整轨
                // 镜像可能超过 30 秒；读超时卡在这里会表现为"格式不支持"。
                .readTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
                .build();
        Map<String, String> headers = new HashMap<>();
        if (!api.profile().webSession) {
            headers.put("Authorization", "Bearer " + api.profile().token);
            headers.put("X-Fnaudio-Trim-Token", api.profile().token);
            headers.put("Cookie", api.cookieHeader());
        }
        DataSource.Factory dataSource = new OkHttpDataSource.Factory(mediaClient)
                .setDefaultRequestProperties(headers);
        return new ExoPlayer.Builder(context)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dataSource))
                .setHandleAudioBecomingNoisy(true)
                .build();
    }

    public void setListener(@Nullable Listener value) {
        this.listener = value;
    }

    public List<TvApi.Track> queue() {
        return Collections.unmodifiableList(queue);
    }

    public int cursor() {
        return cursor;
    }

    @Nullable
    public TvApi.Track current() {
        return cursor >= 0 && cursor < queue.size() ? queue.get(cursor) : null;
    }

    /** The underlying player, for a MediaSession that has to own the same instance. */
    public ExoPlayer exoPlayer() {
        return player;
    }

    public boolean isPlaying() {
        return player.isPlaying();
    }

    /** Replaces the queue and starts at {@code startIndex}. */
    public void play(List<TvApi.Track> tracks, int startIndex) {
        if (tracks == null || tracks.isEmpty()) return;
        int start = Math.max(0, Math.min(tracks.size() - 1, startIndex));
        queue.clear();
        queue.addAll(tracks);
        cursor = start;
        loadCurrent(true);
        if (listener != null) listener.onQueueChanged();
    }

    /** Appends to the queue without interrupting playback. */
    public void enqueue(TvApi.Track track) {
        if (track == null) return;
        for (TvApi.Track existing : queue) {
            if (existing.id.equals(track.id)) return;
        }
        queue.add(track);
        if (cursor < 0) {
            cursor = 0;
            loadCurrent(true);
        }
        if (listener != null) listener.onQueueChanged();
    }

    public void toggle() {
        if (current() == null) {
            if (!queue.isEmpty()) {
                cursor = 0;
                loadCurrent(true);
            }
            return;
        }
        if (player.isPlaying()) player.pause(); else player.play();
    }

    public void next() {
        advance(false);
    }

    public void previous() {
        if (queue.isEmpty()) return;
        if (player.getCurrentPosition() > 5000) {
            player.seekTo(0);
            return;
        }
        if (cursor <= 0) {
            if (!repeatAll) {
                player.seekTo(0);
                return;
            }
            cursor = queue.size() - 1;
        } else {
            cursor--;
        }
        loadCurrent(true);
    }

    public void seekTo(long positionMs) {
        player.seekTo(Math.max(0, positionMs));
    }

    /** Current position in the loaded item; 0 when nothing is prepared. */
    public long position() {
        return Math.max(0, player.getCurrentPosition());
    }

    /** Loaded item length, or -1 while the player has no timeline yet. */
    public long duration() {
        return player.getDuration();
    }

    public void playAt(int index) {
        if (index < 0 || index >= queue.size()) return;
        cursor = index;
        loadCurrent(true);
    }

    public void setRepeatAll(boolean enabled) {
        repeatAll = enabled;
    }

    public boolean repeatAll() {
        return repeatAll;
    }

    public void setShuffle(boolean enabled) {
        shuffle = enabled;
    }

    public boolean shuffle() {
        return shuffle;
    }

    public void release() {
        setTicking(false);
        player.release();
    }

    private void advance(boolean auto) {
        if (queue.isEmpty()) return;
        if (shuffle && queue.size() > 1) {
            int next = cursor;
            while (next == cursor) next = random.nextInt(queue.size());
            cursor = next;
            loadCurrent(auto);
            return;
        }
        if (cursor + 1 < queue.size()) {
            cursor++;
        } else if (repeatAll) {
            cursor = 0;
        } else {
            player.pause();
            if (!auto) player.seekTo(0);
            if (listener != null) listener.onPlayingChanged(false);
            return;
        }
        loadCurrent(auto);
    }

    private void loadCurrent(boolean playNow) {
        TvApi.Track track = current();
        if (track == null) return;
        try {
            MediaItem item = new MediaItem.Builder()
                    .setUri(api.mediaUrl(track))
                    .setMediaId(track.id)
                    .build();
            player.setMediaItem(item);
            player.prepare();
            if (playNow) player.play();
        } catch (RuntimeException failure) {
            // A malformed URL or a player in an invalid state must not take the
            // whole app down; report it and let the caller decide.
            if (listener != null) listener.onPlaybackError(track, describe(failure));
            return;
        }
        if (listener != null) {
            listener.onTrackChanged(track, cursor);
            listener.onProgress(0, track.durationMs);
        }
    }

    /** One line a viewer can act on, not a stack trace. */
    private static String describe(Throwable error) {
        if (error instanceof PlaybackException) {
            PlaybackException playback = (PlaybackException) error;
            String code = playback.getErrorCodeName();
            String cause = playback.getCause() == null ? "" : playback.getCause().getMessage();
            if (cause == null || cause.isEmpty()) return code;
            return code + " · " + cause;
        }
        String message = error.getMessage();
        return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private void setTicking(boolean on) {
        if (on == ticking) return;
        ticking = on;
        handler.removeCallbacks(tick);
        if (on) handler.post(tick);
    }
}
