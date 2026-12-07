package com.ianmusica.android.ui.listen

import com.ianmusica.android.domain.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HomePlayCountMergeTest {

    private fun song(id: String, title: String) = Song(
        id = id,
        title = title,
        artist = "Artist",
        albumUrl = "",
    )

    @Test
    fun `mergeHomePlayCounts never overwrites higher local count with lower cloud count while preserving rank order`() {
        val s1 = song("s1", "First")
        val s2 = song("s2", "Second")
        val initial = HomeUiState.Success(
            frequentSongs = listOf(s1, s2),
            frequentListenCounts = mapOf("s1" to 12, "s2" to 4),
            frequentFromCloud = true,
        )

        val merged = mergeHomePlayCounts(
            state = initial,
            localCounts = mapOf("s1" to 3, "s2" to 15),
        ) as HomeUiState.Success

        assertEquals(12, merged.frequentListenCounts["s1"])
        assertEquals(15, merged.frequentListenCounts["s2"])
        assertEquals(listOf("s1", "s2"), merged.frequentSongs.map { it.id })
    }

    @Test
    fun `mergeHomePlayCounts returns identical state when no count increases or not Success`() {
        val loading = mergeHomePlayCounts(HomeUiState.Loading, mapOf("s1" to 5))
        assertSame(HomeUiState.Loading, loading)

        val s1 = song("s1", "First")
        val initial = HomeUiState.Success(
            frequentSongs = listOf(s1),
            frequentListenCounts = mapOf("s1" to 12),
            frequentFromCloud = true,
        )
        val unchanged = mergeHomePlayCounts(initial, mapOf("s1" to 10))
        assertSame(initial, unchanged)
    }
}
