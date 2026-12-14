package com.ianmusica.android.playback

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * 包装 ExoPlayer 的 ForwardingPlayer，扩展循环播放语义：
 * - 当 repeatMode != REPEAT_MODE_OFF 时，hasNext/hasPreviousMediaItem 永远为 true
 * - seekToNext/seekToPrevious 在无下一首/上一首时直接返回（空队列安全，避免 seekTo(0) 触发异常）
 * - 显式声明 COMMAND_SEEK_TO_NEXT/PREVIOUS 可用，确保 UI 控制按钮始终可见
 */
@UnstableApi
class IanMusicForwardingPlayer(
    player: Player
) : ForwardingPlayer(player) {

    override fun getAvailableCommands(): Player.Commands {
        return super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()
    }

    override fun hasNextMediaItem(): Boolean {
        return super.hasNextMediaItem() || (mediaItemCount > 0 && repeatMode != Player.REPEAT_MODE_OFF)
    }

    override fun hasPreviousMediaItem(): Boolean {
        return super.hasPreviousMediaItem() || (mediaItemCount > 0 && repeatMode != Player.REPEAT_MODE_OFF)
    }

    override fun seekToNext() {
        if (mediaItemCount <= 0 || !super.hasNextMediaItem()) {
            return
        }
        super.seekToNext()
    }

    override fun seekToPrevious() {
        if (mediaItemCount <= 0 || !super.hasPreviousMediaItem()) {
            return
        }
        super.seekToPrevious()
    }

    override fun seekToNextMediaItem() {
        if (mediaItemCount <= 0 || !super.hasNextMediaItem()) {
            return
        }
        super.seekToNextMediaItem()
    }

    override fun seekToPreviousMediaItem() {
        if (mediaItemCount <= 0 || !super.hasPreviousMediaItem()) {
            return
        }
        super.seekToPreviousMediaItem()
    }
}
