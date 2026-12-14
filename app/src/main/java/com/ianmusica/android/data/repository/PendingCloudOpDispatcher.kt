package com.ianmusica.android.data.repository

import android.util.Log
import com.ianmusica.android.data.local.PendingCloudOpEntity
import com.ianmusica.android.domain.DislikeCategory
import com.ianmusica.android.domain.PendingOpType
import com.ianmusica.android.network.QQUserCloudProtocol
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 离线写回队列的派发器：把一条 [PendingCloudOpEntity] 翻译成具体的云端调用。
 *
 * 为什么单独一层：
 * 队列只负责「记住要做什么」，具体「怎么调」分散在 [QQUserCloudProtocol] 的
 * 五六个方法里。把翻译逻辑集中在派发器，可以让队列的合并/重试规则保持纯逻辑，
 * 也让「新增一类可离线重试的操作」只需改这一个文件。
 *
 * 约定：
 * - 返回 true 表示**云端已接受**（可以出队）；
 * - 返回 false 或抛异常表示需要重试；
 * - 任何分支都不吞异常（由调用方决定计数与清理）。
 */
@Singleton
class PendingCloudOpDispatcher @Inject constructor(
    private val cloudProtocol: QQUserCloudProtocol,
) {

    companion object {
        private const val TAG = "PendingOpDispatch"
    }

    /**
     * 派发一条操作。
     *
     * @return true = 云端已接受，可出队；false = 需要重试
     */
    suspend fun dispatch(op: PendingCloudOpEntity): Boolean {
        val type = runCatching { PendingOpType.valueOf(op.type) }.getOrNull()
        if (type == null) {
            // 类型无法识别（旧版本写入 / 枚举被删）：直接判定「不必重试」，
            // 否则这条脏数据会一直占用队列。
            Log.w(TAG, "未知操作类型 ${op.type}，跳过: ${op.opKey}")
            return true
        }
        return try {
            when (type) {
                // 红心仍走历史队列（pending_like_sync），这里兼容处理以防两类队列混用。
                PendingOpType.LIKE -> cloudProtocol.syncLikeSong(op.targetId, op.enabled)

                PendingOpType.PLAYLIST_ADD,
                PendingOpType.PLAYLIST_REMOVE,
                -> dispatchPlaylistTrack(type, op)

                PendingOpType.ALBUM_FAV -> {
                    val albumId = op.targetId.toLongOrNull()
                    if (albumId == null || albumId <= 0L) {
                        Log.w(TAG, "专辑 ID 非法，跳过: ${op.targetId}")
                        true
                    } else {
                        cloudProtocol.favAlbumCloud(albumId, op.enabled)
                    }
                }

                PendingOpType.PLAYLIST_FAV -> cloudProtocol.favPlaylistCloud(op.targetId, op.enabled)

                PendingOpType.ARTIST_FOLLOW -> cloudProtocol.setArtistFollowed(op.targetId, op.enabled)

                PendingOpType.DISLIKE -> dispatchDislike(op)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "派发失败 type=${op.type} target=${op.targetId}", e)
            false
        }
    }

    /**
     * 歌单增删。
     *
     * `targetId` 格式为 `"{dirId}:{songmid}"`；`payload` 可选携带 `songType`
     * （歌单写接口对部分歌曲类型敏感，缺省按 0 处理）。
     */
    private suspend fun dispatchPlaylistTrack(type: PendingOpType, op: PendingCloudOpEntity): Boolean {
        val separator = op.targetId.indexOf(':')
        if (separator <= 0) {
            Log.w(TAG, "歌单操作 targetId 格式非法，跳过: ${op.targetId}")
            return true
        }
        val dirId = op.targetId.substring(0, separator).toIntOrNull()
        val songmid = op.targetId.substring(separator + 1)
        if (dirId == null || dirId <= 0 || songmid.isBlank()) {
            Log.w(TAG, "歌单操作参数非法，跳过: ${op.targetId}")
            return true
        }
        return cloudProtocol.syncPlaylistTracks(
            dirId = dirId,
            songmids = listOf(songmid),
            add = type == PendingOpType.PLAYLIST_ADD,
        )
    }

    /**
     * 不喜欢。
     *
     * `payload` 携带分类（`SONGS` / `ARTISTS` / `STYLES`），缺省按 `SONGS` 处理。
     * 队列保证同一目标只有一条，因此这里只提交单个值。
     */
    private suspend fun dispatchDislike(op: PendingCloudOpEntity): Boolean {
        val category = runCatching { DislikeCategory.valueOf(op.payload) }.getOrNull()
            ?: DislikeCategory.SONGS
        val value = op.targetId.toLongOrNull()
        if (value == null || value <= 0L) {
            Log.w(TAG, "不喜欢目标 ID 非法，跳过: ${op.targetId}")
            return true
        }
        return cloudProtocol.setDislike(category, listOf(value), dislike = op.enabled)
    }
}
