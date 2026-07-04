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
 * - onConnect: 声明 session/player 命令集与自定义 like 按钮
 * - onCustomCommand: 接收 refresh/like 等自定义命令（当前仅返回成功）
 * - onAddMediaItems: 直接透传 mediaItems（URI 已由 StreamResolver 在数据源层解析）
 */
@UnstableApi
class MediaSessionCallback : MediaSession.Callback {

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): MediaSession.ConnectionResult {
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            .add(SessionCommand("refresh", Bundle.EMPTY))
            .add(SessionCommand("like", Bundle.EMPTY))
            .build()
        val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

        @Suppress("DEPRECATION")
        val likeButton = CommandButton.Builder()
            .setDisplayName("Like")
            .setIconResId(R.drawable.ic_favorite_border)
            .setSessionCommand(SessionCommand("like", Bundle.EMPTY))
            .build()

        session.setCustomLayout(controller, ImmutableList.of(likeButton))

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
}
