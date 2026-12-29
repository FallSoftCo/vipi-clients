package co.fallsoft.vipi.immersion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteralMaskingTest {
    @Test
    fun masksAndRestoresStrictlyAndFuzzilyWithSharedLinearHelper() {
        val original =
            "Check https://example.com/a_(b)?x=1, @dev_1, `val y = 2`, and <msg>tag</msg>."
        val withTags = LiteralMasking.mask(original, maskWrapperTags = true)
        assertFalse(withTags.masked.contains("<msg>"))
        assertFalse(withTags.masked.contains("</msg>"))
        assertEquals(
            original,
            LiteralMasking.restore(
                withTags.masked,
                withTags.placeholders,
                allowFuzzyCaseAndSpacing = false,
            ),
        )
        // Strict mode rejects lowercased or whitespace-split tokens (GenAI safety).
        val lowered = withTags.masked.replace("VURL0V", "vurl0v")
        assertNull(
            LiteralMasking.restore(lowered, withTags.placeholders, allowFuzzyCaseAndSpacing = false)
        )
        // Fuzzy mode recovers SentencePiece lowercasing and spacing (Bergamot safety).
        assertEquals(
            original,
            LiteralMasking.restore(
                lowered.replace("VCOD0V", "VCOD 0 V"),
                withTags.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ),
        )

        val withoutTags = LiteralMasking.mask(original, maskWrapperTags = false)
        assertTrue(withoutTags.masked.contains("<msg>"))
        assertEquals(3, withoutTags.placeholders.size)
        assertEquals(
            original,
            LiteralMasking.restore(
                withoutTags.masked,
                withoutTags.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ),
        )
    }

    @Test
    fun stripPlaceholdersAndTrailingUrlPunctuationRunInLinearTime() {
        val parensUrl = "https://vipi.app" + ")".repeat(65_000)
        val start = System.nanoTime()
        val maskedGenAi = GenAiTranslationPrompt.maskTechnicalLiterals(parensUrl)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertEquals("https://vipi.app", maskedGenAi.placeholders.single().original)
        assertTrue(
            "Expected linear GenAI masking (< 2000ms), took ${elapsedMs}ms",
            elapsedMs < 2000,
        )

        assertEquals(
            "https://vipi.app/{id}" to "}.",
            LiteralMasking.splitTrailingUrlPunctuation("https://vipi.app/{id}}."),
        )

        val manyHandles = (1..8_000).joinToString(" ") { "@u" }
        val masked = LiteralMasking.mask(manyHandles, maskWrapperTags = true)
        assertEquals(8_000, masked.placeholders.size)
        val stripped = LiteralMasking.stripPlaceholders(masked.masked, masked.placeholders)
        assertTrue(stripped.isBlank())
        assertEquals(
            manyHandles,
            LiteralMasking.restore(
                masked.masked,
                masked.placeholders,
                allowFuzzyCaseAndSpacing = false,
            ),
        )
    }

    @Test
    fun protectsBareDomainsAndEmailsWithoutBreakingOrdinaryProse() {
        val ntpText = "check pool.ntp.org tomorrow"
        val ntpMasked = LiteralMasking.mask(ntpText, maskWrapperTags = false)
        assertEquals(1, ntpMasked.placeholders.size)
        assertEquals("pool.ntp.org", ntpMasked.placeholders[0].original)
        assertEquals("check VURL0V tomorrow", ntpMasked.masked)
        val simulatedEs = ntpMasked.masked.replace("check", "revisa").replace("tomorrow", "mañana")
        assertEquals(
            "revisa pool.ntp.org mañana",
            LiteralMasking.restore(
                simulatedEs,
                ntpMasked.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ),
        )

        val multi =
            "Visit vipi.app, docs.github.io/guide., bbc.co.uk, POOL.NTP.ORG, and bob@example.com!"
        val multiMasked = LiteralMasking.mask(multi, maskWrapperTags = false)
        val originals = multiMasked.placeholders.map { it.original }.toSet()
        assertEquals(
            setOf("vipi.app", "docs.github.io/guide", "bbc.co.uk", "POOL.NTP.ORG"),
            originals,
        )
        // Email address stays intact (neither @handle nor bare-domain mangles bob@example.com).
        assertTrue(multiMasked.masked.contains("bob@example.com"))
        assertEquals(
            multi,
            LiteralMasking.restore(
                multiMasked.masked,
                multiMasked.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ),
        )

        // Ordinary prose punctuation, non-TLD words, TitleCase sentence joins, package names,
        // accented non-spaceless words, and combining marks must NOT be masked as bare domains.
        val prose =
            "hello.world end.Next agree.In left.Me done.Co went.IN com.example.App v1.0 " +
                "foo.coût x.frères a.değil foo.co\u0302te"
        val proseMasked = LiteralMasking.mask(prose, maskWrapperTags = false)
        assertTrue(
            "Expected zero placeholders for prose, got ${proseMasked.placeholders}",
            proseMasked.placeholders.isEmpty(),
        )
        assertEquals(prose, proseMasked.masked)

        // CJK-prefixed/suffixed bare domains (spaceless scripts) ARE protected verbatim.
        val cjkDomain = "設定でpool.ntp.orgを使う"
        val cjkMasked = LiteralMasking.mask(cjkDomain, maskWrapperTags = false)
        assertEquals(1, cjkMasked.placeholders.size)
        assertEquals("pool.ntp.org", cjkMasked.placeholders[0].original)
        assertEquals("設定でVURL0Vを使う", cjkMasked.masked)
        assertEquals(
            cjkDomain,
            LiteralMasking.restore(
                cjkMasked.masked,
                cjkMasked.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ),
        )

        // Bare-domain scanner MUST NEVER swallow already-allocated VCOD*V placeholders.
        val codePrefixDomain = "Run `pkg`.io now"
        val codePrefixMasked = LiteralMasking.mask(codePrefixDomain, maskWrapperTags = false)
        assertEquals(listOf("`pkg`"), codePrefixMasked.placeholders.map { it.original })
        assertEquals(
            codePrefixDomain,
            LiteralMasking.restore(
                codePrefixMasked.masked,
                codePrefixMasked.placeholders,
                allowFuzzyCaseAndSpacing = false,
            ),
        )

        val codePathDomain = "Open vipi.app/`id` now"
        val codePathMasked = LiteralMasking.mask(codePathDomain, maskWrapperTags = false)
        assertEquals(
            setOf("`id`", "vipi.app"),
            codePathMasked.placeholders.map { it.original }.toSet(),
        )
        assertEquals(
            codePathDomain,
            LiteralMasking.restore(
                codePathMasked.masked,
                codePathMasked.placeholders,
                allowFuzzyCaseAndSpacing = false,
            ),
        )

        // Linear-time safety on adversarial dot-heavy inputs.
        val adversarial = "a.".repeat(10_000) + " " + "b".repeat(40_000)
        val start = System.nanoTime()
        val advMasked = LiteralMasking.mask(adversarial, maskWrapperTags = false)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertTrue(advMasked.placeholders.isEmpty())
        assertTrue(
            "Expected linear bare-domain scan (< 1000ms), took ${elapsedMs}ms",
            elapsedMs < 1000L,
        )
    }
}
