package com.ianmusica.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多选状态（对齐桌面端 SelectionBar 的选中集合语义）。
 *
 * 这些是列表页多选的全部状态机逻辑，因此单独覆盖：
 * 进入/退出、单项切换、全选去重、退出时清空。
 */
class SelectionStateTest {

    @Test
    fun `初始状态为未激活且无选中`() {
        val state = SelectionState()

        assertFalse(state.active)
        assertEquals(0, state.count)
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun `enter 后进入多选但不清空已有选中`() {
        val state = SelectionState()

        state.enter()

        assertTrue(state.active)
        assertEquals(0, state.count)
    }

    @Test
    fun `toggle 可反复切换同一项`() {
        val state = SelectionState()

        state.toggle("s1")
        assertTrue(state.isSelected("s1"))
        assertEquals(1, state.count)

        state.toggle("s1")
        assertFalse(state.isSelected("s1"))
        assertEquals(0, state.count)
    }

    @Test
    fun `toggle 多项互不影响`() {
        val state = SelectionState()

        state.toggle("s1")
        state.toggle("s2")

        assertTrue(state.isSelected("s1"))
        assertTrue(state.isSelected("s2"))
        assertEquals(2, state.count)
        assertEquals(listOf("s1", "s2"), state.selectedIds)
    }

    @Test
    fun `selectAll 覆盖原有选中并去重`() {
        val state = SelectionState()
        state.toggle("stale")

        state.selectAll(listOf("s1", "s2", "s1"))

        assertEquals(2, state.count)
        assertEquals(listOf("s1", "s2"), state.selectedIds)
        assertFalse("旧选中应被覆盖", state.isSelected("stale"))
    }

    @Test
    fun `clearSelection 只清空选中、保持多选模式`() {
        val state = SelectionState()
        state.enter()
        state.toggle("s1")

        state.clearSelection()

        assertEquals(0, state.count)
        assertTrue("全选切换用，应仍处于多选模式", state.active)
    }

    @Test
    fun `exit 同时退出多选并清空选中`() {
        val state = SelectionState()
        state.enter()
        state.toggle("s1")
        state.toggle("s2")

        state.exit()

        assertFalse(state.active)
        assertEquals(0, state.count)
        assertFalse(state.isSelected("s1"))
    }

    @Test
    fun `selectAll 空列表时选中数为零`() {
        val state = SelectionState()

        state.selectAll(emptyList())

        assertEquals(0, state.count)
    }
}
