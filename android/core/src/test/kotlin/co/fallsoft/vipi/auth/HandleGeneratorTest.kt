package co.fallsoft.vipi.auth

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandleGeneratorTest {
    @Test
    fun allAllowlistedCombinationsMatchBackendUsernameContract() {
        val maxAdj = HandleGenerator.adjectives.maxOf { it.length }
        val maxNoun = HandleGenerator.nouns.maxOf { it.length }
        // "<adj>_<noun>_99999" must always stay within the 24-character limit.
        assertTrue(
            "Max generated length ${maxAdj + 1 + maxNoun + 6} must be <= 24",
            maxAdj + 1 + maxNoun + 6 <= 24,
        )
        assertEquals(HandleGenerator.adjectives.size, HandleGenerator.adjectives.toSet().size)
        assertEquals(HandleGenerator.nouns.size, HandleGenerator.nouns.toSet().size)
        assertTrue(
            "Adjectives and nouns must not overlap",
            HandleGenerator.adjectives.toSet().intersect(HandleGenerator.nouns.toSet()).isEmpty(),
        )
        val keyspace =
            HandleGenerator.adjectives.size.toLong() * HandleGenerator.nouns.size.toLong() * 90_000L
        assertTrue(
            "Expected >= 20B handle combinations, got $keyspace",
            keyspace >= 20_000_000_000L,
        )
        val wordPattern = Regex("^[a-z]{3,8}$")
        for (word in HandleGenerator.adjectives + HandleGenerator.nouns) {
            assertTrue("Invalid allowlist word: $word", wordPattern.matches(word))
        }
    }

    @Test
    fun generatedHandlesAreValidDistinctAndAvoidPreviousValue() {
        val random = Random(42)
        val generated = mutableSetOf<String>()
        var previous: String? = null
        repeat(200) {
            val next = HandleGenerator.generate(excluding = previous, random = random)
            assertTrue("Invalid handle: $next", HandleGenerator.isValid(next))
            assertNotEquals(previous, next)
            val parts = next.split('_')
            assertEquals(3, parts.size)
            assertNotEquals(parts[0], parts[1])
            assertTrue(parts[2].toInt() in 10000..99999)
            generated += next
            previous = next
        }
        assertTrue("Expected high diversity, got ${generated.size}", generated.size >= 195)
    }
}
