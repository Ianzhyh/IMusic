package com.ianmusica.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PendingCloudOp] / [PendingOpMerger] 的纯逻辑单测。
 *
 * 这张队列承载所有「弱网下延迟写回云端」的操作，语义错一次就会把用户的
 * 歌单/收藏状态写反，所以合并、去重、派发顺序、换号清理都要钉住。
 */
class PendingCloudOpTest {

    private fun op(
        type: PendingOpType = PendingOpType.LIKE,
        targetId: String = "mid1",
        enabled: Boolean = true,
        payload: String = "",
        updatedAt: Long = 0L,
        attempts: Int = 0,
    ) = PendingCloudOp(type, targetId, enabled, payload, attempts, updatedAt)

    // ==================== dedupeKey ====================

    @Test
    fun `dedupeKey 由类型与目标组成且同歌单增删共享键、不喜欢按分类隔离`() {
        assertEquals("LIKE|mid1", op().dedupeKey)
        assertEquals("PLAYLIST_TRACK|201:mid1", op(PendingOpType.PLAYLIST_ADD, "201:mid1").dedupeKey)
        assertEquals(
            "同歌单曲目加后又删应合并覆盖只留最后一次意图",
            op(PendingOpType.PLAYLIST_ADD, "201:mid1").dedupeKey,
            op(PendingOpType.PLAYLIST_REMOVE, "201:mid1", enabled = false).dedupeKey,
        )
        assertFalse(
            "歌曲不喜欢与歌手不喜欢同数字 ID 不应撞键",
            op(PendingOpType.DISLIKE, "100", payload = DislikeCategory.SONGS.name).dedupeKey ==
                op(PendingOpType.DISLIKE, "100", payload = DislikeCategory.ARTISTS.name).dedupeKey,
        )
    }

    @Test
    fun `不同类型同一目标不冲突`() {
        assertFalse(
            "同一首歌的喜欢与不喜欢是独立操作",
            op(PendingOpType.LIKE, "mid1").dedupeKey == op(PendingOpType.DISLIKE, "mid1").dedupeKey,
        )
    }

    // ==================== merge ====================

    @Test
    fun `merge 新条目追加到队尾保持入队顺序`() {
        val queue = PendingOpMerger.merge(emptyList(), op(targetId = "a", updatedAt = 1))
        val queue2 = PendingOpMerger.merge(queue, op(targetId = "b", updatedAt = 2))
        assertEquals(listOf("a", "b"), queue2.map { it.targetId })
    }

    @Test
    fun `merge 同类型同目标覆盖而非追加`() {
        var queue = PendingOpMerger.merge(emptyList(), op(targetId = "a", enabled = true, updatedAt = 1))
        queue = PendingOpMerger.merge(queue, op(targetId = "a", enabled = false, updatedAt = 2))
        assertEquals("点了又取消只应留一条", 1, queue.size)
        assertFalse("最终意图应覆盖前一次", queue[0].enabled)
        assertEquals("位置不变，保持原入队顺序", 0, queue.indexOfFirst { it.targetId == "a" })
    }

    @Test
    fun `merge 覆盖时 attempts 归零（新意图不该继承旧失败计数）`() {
        val first = op(targetId = "a", attempts = 4)
        val queue = PendingOpMerger.merge(listOf(first), op(targetId = "a", enabled = false))
        assertEquals(0, queue.single().attempts)
    }

    @Test
    fun `merge 不同类型互不影响`() {
        var queue = PendingOpMerger.merge(emptyList(), op(PendingOpType.LIKE, "mid1"))
        queue = PendingOpMerger.merge(queue, op(PendingOpType.DISLIKE, "mid1"))
        assertEquals(2, queue.size)
    }

    // ==================== remove ====================

    @Test
    fun `remove 只移除匹配条目`() {
        val a = op(targetId = "a")
        val b = op(targetId = "b")
        val after = PendingOpMerger.remove(listOf(a, b), a)
        assertEquals(listOf("b"), after.map { it.targetId })
    }

    // ==================== bumpAndPrune ====================

    @Test
    fun `bumpAndPrune 累加失败次数`() {
        val a = op(targetId = "a", attempts = 1)
        val (alive, dropped) = PendingOpMerger.bumpAndPrune(listOf(a), a, maxAttempts = 5)
        assertEquals(2, alive.single().attempts)
        assertTrue(dropped.isEmpty())
    }

    @Test
    fun `bumpAndPrune 达上限的条目被清出`() {
        val a = op(targetId = "a", attempts = 4)
        val (alive, dropped) = PendingOpMerger.bumpAndPrune(listOf(a), a, maxAttempts = 5)
        assertTrue("达到上限应从队列移除，避免永久堵死", alive.isEmpty())
        assertEquals(1, dropped.size)
        assertEquals(5, dropped.single().attempts)
    }

    @Test
    fun `isExhausted 边界`() {
        assertFalse(op(attempts = 4).isExhausted(5))
        assertTrue(op(attempts = 5).isExhausted(5))
        assertTrue(op(attempts = 6).isExhausted(5))
    }

    // ==================== nextBatch ====================

    @Test
    fun `nextBatch 按入队时间升序并跳过超限条目`() {
        val queue = listOf(
            op(targetId = "c", updatedAt = 30),
            op(targetId = "a", updatedAt = 10),
            op(targetId = "exhausted", updatedAt = 5, attempts = 9),
            op(targetId = "b", updatedAt = 20),
        )
        val batch = PendingOpMerger.nextBatch(queue, maxAttempts = 5, limit = 10)
        assertEquals(listOf("a", "b", "c"), batch.map { it.targetId })
    }

    @Test
    fun `nextBatch 严格遵守 limit`() {
        val queue = (1..10).map { op(targetId = "t$it", updatedAt = it.toLong()) }
        assertEquals(3, PendingOpMerger.nextBatch(queue, maxAttempts = 5, limit = 3).size)
        assertEquals(1, PendingOpMerger.nextBatch(queue, maxAttempts = 5, limit = 0).size)
    }

    // ==================== clearOnAccountSwitch ====================

    @Test
    fun `同账号时保留队列`() {
        val queue = listOf(op())
        assertEquals(queue, PendingOpMerger.clearOnAccountSwitch(queue, "100", "100"))
    }

    @Test
    fun `换账号时清空队列`() {
        val queue = listOf(op())
        assertTrue(
            "把 A 的红心写进 B 的账号是灾难",
            PendingOpMerger.clearOnAccountSwitch(queue, "200", "100").isEmpty(),
        )
    }
}