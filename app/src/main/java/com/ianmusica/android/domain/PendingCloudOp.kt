package com.ianmusica.android.domain

/**
 * 离线写回队列的操作类型。
 *
 * 背景：目前只有「我喜欢」有落盘重试队列（`pending_like_sync`）。
 * 歌单增删、收藏专辑/歌单、关注歌手、不喜欢在弱网或未登录时会直接丢失，
 * 用户看到的是「点了没反应，重进也没了」。
 *
 * 这里把「待写回的操作」抽象成同一套模型，让一张表承载所有类型；
 * 每类操作的差异只体现在 [PendingCloudOpEntity.key] 的构造与派发时的处理函数上。
 */
enum class PendingOpType {
    /** 红心喜欢 / 取消喜欢（dirId=201）。 */
    LIKE,

    /** 把歌曲加入某个自建歌单。 */
    PLAYLIST_ADD,

    /** 把歌曲从某个自建歌单移除。 */
    PLAYLIST_REMOVE,

    /** 收藏 / 取消收藏某张专辑。 */
    ALBUM_FAV,

    /** 收藏 / 取消收藏某个外部歌单。 */
    PLAYLIST_FAV,

    /** 关注 / 取消关注某个歌手。 */
    ARTIST_FOLLOW,

    /** 添加 / 取消「不喜欢」。 */
    DISLIKE,
}

/**
 * 一条待写回操作的**纯值**表示（与 Room 实体解耦，便于单测）。
 *
 * @param type 操作类型
 * @param targetId 主目标标识：
 *   - LIKE / DISLIKE：songmid
 *   - PLAYLIST_ADD / PLAYLIST_REMOVE：`"{dirId}:{songmid}"`
 *   - ALBUM_FAV：数字 albumId
 *   - PLAYLIST_FAV：dissId
 *   - ARTIST_FOLLOW：singerMid
 * @param enabled 目标状态（喜欢/收藏/关注为 true；取消为 false）
 * @param payload 附加参数（如 dislike 的 idType、歌单的 songType）
 * @param attempts 已失败次数
 * @param updatedAt 最后更新时间（毫秒），用于按入队顺序派发
 */
data class PendingCloudOp(
    val type: PendingOpType,
    val targetId: String,
    val enabled: Boolean,
    val payload: String = "",
    val attempts: Int = 0,
    val updatedAt: Long = 0L,
) {
    /**
     * 队列表主键：保证同一目标的相反操作互相覆盖，且不同维度不冲突：
     * - `PLAYLIST_ADD` / `PLAYLIST_REMOVE` 共享 `PLAYLIST_TRACK|{dirId}:{songmid}`，加后又删只留最后意图；
     * - `DISLIKE` 带分类 `DISLIKE|{category}|{id}`，避免歌曲 ID 与歌手 ID 撞键。
     */
    val dedupeKey: String get() = buildOpKey(type, targetId, payload)

    /** 是否已超过重试上限（超过后从队列清出，避免一条坏数据永久堵死队列）。 */
    fun isExhausted(maxAttempts: Int): Boolean = attempts >= maxAttempts

    companion object {
        fun buildOpKey(type: PendingOpType, targetId: String, payload: String = ""): String = when (type) {
            PendingOpType.PLAYLIST_ADD, PendingOpType.PLAYLIST_REMOVE -> "PLAYLIST_TRACK|$targetId"
            PendingOpType.DISLIKE -> {
                val category = payload.ifBlank { DislikeCategory.SONGS.name }
                "DISLIKE|$category|$targetId"
            }
            else -> "${type.name}|$targetId"
        }
    }
}

/**
 * 队列的合并规则（纯逻辑，供 Repository 与单测共用）。
 *
 * 关键语义：
 * - **同类型同目标只保留最后一次意图**：用户「点了又取消」不应在队列里
 *   留下两条互相抵消的记录，否则派发顺序一变就会把最终状态写反。
 * - **不同类型互不影响**：同一首歌的「喜欢」与「不喜欢」是两个独立操作。
 * - **派发顺序按入队时间**：保证「先加歌单 A 再移除」这类顺序敏感的
 *   组合在重放时仍然得到正确结果。
 */
object PendingOpMerger {

    /**
     * 把 [newOp] 合并进 [current]，返回新的队列（保持入队顺序）。
     *
     * 已存在同 key 的条目会被**替换**（位置不变、内容更新、attempts 归零），
     * 因为这是一次新的用户意图，不应继承上一条的失败计数。
     */
    fun merge(current: List<PendingCloudOp>, newOp: PendingCloudOp): List<PendingCloudOp> {
        val index = current.indexOfFirst { it.dedupeKey == newOp.dedupeKey }
        if (index < 0) return current + newOp
        return current.toMutableList().also { it[index] = newOp.copy(attempts = 0) }
    }

    /**
     * 从队列中移除一条（写回成功后调用）。
     */
    fun remove(current: List<PendingCloudOp>, op: PendingCloudOp): List<PendingCloudOp> =
        current.filterNot { it.dedupeKey == op.dedupeKey }

    /**
     * 累加失败次数并把超限条目清出队列。
     *
     * @return 处理后的队列与「被清出的条目」（供上层记录日志/提示）
     */
    fun bumpAndPrune(
        current: List<PendingCloudOp>,
        op: PendingCloudOp,
        maxAttempts: Int,
    ): Pair<List<PendingCloudOp>, List<PendingCloudOp>> {
        val bumped = current.map {
            if (it.dedupeKey == op.dedupeKey) it.copy(attempts = it.attempts + 1) else it
        }
        val alive = bumped.filterNot { it.isExhausted(maxAttempts) }
        val dropped = bumped.filter { it.isExhausted(maxAttempts) }
        return alive to dropped
    }

    /**
     * 取下一批待派发条目（按入队顺序，跳过已达上限的）。
     */
    fun nextBatch(current: List<PendingCloudOp>, maxAttempts: Int, limit: Int): List<PendingCloudOp> =
        current.asSequence()
            .filterNot { it.isExhausted(maxAttempts) }
            .sortedBy { it.updatedAt }
            .take(limit.coerceAtLeast(1))
            .toList()

    /**
     * 换账号时清空队列：把 A 的「喜欢」写进 B 的账号是灾难。
     */
    fun clearOnAccountSwitch(current: List<PendingCloudOp>, currentUin: String, queuedUin: String): List<PendingCloudOp> =
        if (currentUin != queuedUin) emptyList() else current
}
