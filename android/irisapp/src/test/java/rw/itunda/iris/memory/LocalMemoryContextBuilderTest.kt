package rw.itunda.iris.memory

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalMemoryContextBuilderTest {
    private fun memory(id: String, category: String, content: String, updated: Long = 100L) =
        SavedMemory(id = id, category = category, content = content,
            createdAtEpochMillis = 50L, updatedAtEpochMillis = updated)

    @Test fun returnsOnlyRelevantApprovedMemoriesInRankOrder() {
        val memories = listOf(
            memory("a", "preference", "Prefers concise English explanations"),
            memory("b", "goal", "Learning Japanese speaking"),
            memory("c", "profile", "Lives in Korea"),
        )
        val context = LocalMemoryContextBuilder.build("Help me practice Japanese speaking", memories)
        assertTrue(context!!.contains("Learning Japanese speaking"))
        assertTrue(!context.contains("Prefers concise"))
        assertTrue(!context.contains("Lives in Korea"))
    }

    @Test fun excludesMemoriesTheUserOptedOutOf() {
        val memories = listOf(
            memory("disabled", "goal", "Learn Japanese", 100L).copy(useForPersonalization = false),
            memory("enabled", "goal", "Practice Japanese speaking", 90L),
        )
        val context = LocalMemoryContextBuilder.build("Japanese speaking", memories)
        assertTrue(context!!.contains("Practice Japanese speaking"))
        assertTrue(!context.contains("Learn Japanese"))
    }

    @Test fun returnsNullForUnmatchedOrEmptyQueries() {
        val memories = listOf(memory("a", "goal", "Learn Japanese"))
        assertNull(LocalMemoryContextBuilder.build("weather tomorrow", memories))
        assertNull(LocalMemoryContextBuilder.build("   ", memories))
    }

    @Test fun enforcesContextSizeAndMemoryCountLimits() {
        val memories = (1..8).map {
            memory("id-$it", "preference", "Japanese speaking practice $it", it.toLong())
        }
        val context = LocalMemoryContextBuilder.build(
            query = "Japanese speaking practice",
            memories = memories,
            maxMemories = 2,
            maxCharacters = 180,
        )
        assertTrue(context!!.lines().size <= 3)
        assertTrue(context.length <= 180)
        try {
            LocalMemoryContextBuilder.build("Japanese", memories, maxMemories = 11)
            throw AssertionError("Invalid result limit should fail.")
        } catch (_: IllegalArgumentException) { }
    }
}
