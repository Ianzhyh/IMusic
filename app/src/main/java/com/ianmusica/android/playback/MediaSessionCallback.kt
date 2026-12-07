package com.ianmusica.android.playback

import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ianmusica.android.R

/**
 * MediaSession 的连接与命令回调。
 *
 * - onConnect: 声明 session/player 命令集与自定义 like 按钮（按当前歌曲收藏状态显示实心/空心红心）
 * - onCustomCommand: 响应通知栏 / 车机 / 蓝牙设备的 like 收藏切换命令
 * - onAddMediaItems: 直接透传 mediaItems（URI 已由 StreamResolver 在数据源层解析）
 */
@UnstableApi
class MediaSessionCallback(
    private val isCurrentFavorite: () -> Boolean = { false },
    private val onToggleLike: () -> Unit = {},
) : MediaSession.Callback {

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): MediaSession.ConnectionResult {
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            .add(SessionCommand(COMMAND_REFRESH, Bundle.EMPTY))
            .add(SessionCommand(COMMAND_LIKE, Bundle.EMPTY))
            .build()
        val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

        session.setCustomLayout(controller, ImmutableList.of(buildLikeButton(isCurrentFavorite())))

        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(sessionCommands)
            .setAvailablePlayerCommands(playerCommands)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction == COMMAND_LIKE) {
            onToggleLike()
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onAddMediaItems(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<androidx.media3.common.MediaItem>
    ): ListenableFuture<MutableList<androidx.media3.common.MediaItem>> {
        // 直接透传，URI 已由 ResolvingDataSource 在数据源层解析
        return Futures.immediateFuture(mediaItems)
    }

    companion object {
        const val COMMAND_REFRESH = "refresh"
        const val COMMAND_LIKE = "like"

        @Suppress("DEPRECATION")
        fun buildLikeButton(isFavorite: Boolean): CommandButton =
            CommandButton.Builder()
                .setDisplayName(if (isFavorite) "取消喜欢" else "喜欢")
                .setIconResId(if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
                .setSessionCommand(SessionCommand(COMMAND_LIKE, Bundle.EMPTY))
                .build()
    }
}
