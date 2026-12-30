package co.fallsoft.vipi.immersion

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Verifies Spanish common function-word gloss & POS hygiene against both pure gloss utilities and
 * the real BunnyCDN-parity `spanish-grammar-v1.sqlite` pack when present locally.
 */
class SpanishGrammarFunctionWordsUnitTest {

    @Test
    fun glossCleanerFiltersObsoleteEntriesAndNeverTruncatesMidWord() {
        assertTrue(V2GrammarPackEngine.isArchaicOrObsoleteGloss("obsolete spelling "))
        assertTrue(V2GrammarPackEngine.isArchaicOrObsoleteGloss("Archaic form of x"))
        assertTrue(V2GrammarPackEngine.isArchaicOrObsoleteGloss("The name of the La"))
        assertFalse(V2GrammarPackEngine.isArchaicOrObsoleteGloss("already / now"))
        assertFalse(V2GrammarPackEngine.isArchaicOrObsoleteGloss("to / at"))

        val cleanedTe =
            V2GrammarPackEngine.cleanPrimaryGloss(
                rawGloss = "dative of tú and v",
                senses = "dative of tú and vos: to you, for you | accusative of tú and vos: you",
            )
        assertFalse("Must never end in truncated token 'v': $cleanedTe", cleanedTe.endsWith(" v"))
        assertTrue("Expected full sense recovery, got '$cleanedTe'", cleanedTe.contains("vos"))

        val collapsed = V2GrammarPackEngine.cleanPrimaryGloss("first  then")
        assertEquals("first then", collapsed)

        assertEquals("Pronoun", displayPosLabel("pron"))
        assertEquals("Preposition", displayPosLabel("prep"))
        assertEquals("Adverb", displayPosLabel("adv"))
        assertEquals("Article", displayPosLabel("det"))
        assertEquals("Conjunction", displayPosLabel("conj_sub"))
    }

    @Test
    fun realSpanishPackAnalyzesYaTeEscriboCuandoLlegueACasaCleanly() {
        val dbFile = File("/home/ai/Development/vipi-grammar-lab/dist/spanish-grammar-v1.sqlite")
        assumeTrue("Real Spanish grammar SQLite pack not present locally", dbFile.isFile)

        EsGrammarAnalyzer(GrammarDbSupport("es", PythonSqliteBackend(dbFile))).use { es ->
            val msg = es.explain("Ya te escribo cuando llegue a casa.")
            val words = msg.tokens.filter { it.kind == "word" }.associateBy { it.raw }

            val ya = words["Ya"]?.primary
            assertNotNull(ya)
            assertEquals("adv", ya!!.pos)
            assertEquals("Adverb", displayPosLabel(ya.pos))
            assertFalse("Ya must not use rare 'first then' gloss", ya.shortGloss.contains("first"))
            assertTrue(
                "Expected modern gloss for Ya, got '${ya.shortGloss}'",
                ya.shortGloss.contains("already"),
            )

            val te = words["te"]?.primary
            assertNotNull(te)
            assertEquals("pron", te!!.pos)
            assertEquals("Pronoun", displayPosLabel(te.pos))
            assertEquals("you (object)", te.shortGloss)
            assertFalse(te.shortGloss.contains("and v"))

            val a = words["a"]?.primary
            assertNotNull(a)
            assertEquals("prep", a!!.pos)
            assertEquals("Preposition", displayPosLabel(a.pos))
            assertFalse(
                "a must never show 'obsolete spelling', got '${a.shortGloss}'",
                a.shortGloss.contains("obsolete", ignoreCase = true),
            )
            assertEquals("to / at", a.shortGloss)

            assertEquals("escribir", words["escribo"]?.primary?.lemma)
            assertEquals("verb", words["escribo"]?.primary?.pos)
            assertEquals("llegar", words["llegue"]?.primary?.lemma)
            assertEquals("verb", words["llegue"]?.primary?.pos)
            assertEquals("casa", words["casa"]?.primary?.lemma)
            assertEquals("noun", words["casa"]?.primary?.pos)

            // Verify key accented homographs are never clobbered by unaccented overrides.
            val teTea = es.explain("Quiero té").tokens.first { it.raw == "té" }.primary
            assertFalse(
                "accented 'té' must not receive the unaccented 'te' override gloss",
                teTea?.shortGloss == "you (object)",
            )
            val seKnow = es.explain("No sé").tokens.first { it.raw == "sé" }.primary
            assertFalse("sé must not be overridden by pronoun 'se'", seKnow?.pos == "pron")
            val siIf = es.explain("si vienes").tokens.first { it.raw == "si" }.primary
            assertEquals("if", siIf?.shortGloss)
            val siYes = es.explain("sí quiero").tokens.first { it.raw == "sí" }.primary
            assertEquals("yes", siYes?.shortGloss)
            val elHe = es.explain("él viene").tokens.first { it.raw == "él" }.primary
            assertEquals("pron", elHe?.pos)
            assertEquals("Pronoun", displayPosLabel(elHe?.pos))
            val elThe = es.explain("el libro").tokens.first { it.raw == "el" }.primary
            assertEquals("det", elThe?.pos)

            val fullMsg = es.explain("Ya te llamo en cinco minutos cuando llegue a la estación")
            val explanation = GrammarSentenceExplainer.explain(fullMsg, es.concepts)
            println("REAL_SQLITE_ES_SUMMARY: ${explanation.summary}")
            println("REAL_SQLITE_ES_PARAGRAPH: ${explanation.paragraph}")
            assertTrue(
                "summary=${explanation.summary}",
                explanation.summary.contains("te llamo") &&
                    explanation.summary.contains("cuando llegue") &&
                    explanation.summary.contains("subjunctive", ignoreCase = true),
            )
            assertTrue(
                "paragraph=${explanation.paragraph}",
                explanation.paragraph.contains("te llamo") &&
                    explanation.paragraph.contains("object pronoun", ignoreCase = true) &&
                    explanation.paragraph.contains("cuando llegue") &&
                    explanation.paragraph.contains("subjunctive", ignoreCase = true) &&
                    explanation.paragraph.contains("a la estación"),
            )
        }
    }

    private class PythonSqliteBackend(dbFile: File) : GrammarSqlBackend {
        private val script =
            """
            import json, sqlite3, sys
            con = sqlite3.connect(f'file:{sys.argv[1]}?mode=ro', uri=True)
            for line in sys.stdin:
                req = json.loads(line)
                if req.get('close'):
                    break
                cur = con.execute(req['sql'], req.get('args') or [])
                cols = [d[0] for d in (cur.description or [])]
                rows = cur.fetchall()
                sys.stdout.write(json.dumps({'cols': cols, 'rows': rows}) + '\n')
                sys.stdout.flush()
            con.close()
            """
                .trimIndent()
        private val proc = ProcessBuilder("python3", "-c", script, dbFile.absolutePath).start()
        private val writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
        private val reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))

        override fun rawQuery(sql: String, args: Array<String>?): GrammarSqlCursor {
            val req = JSONObject().put("sql", sql)
            if (args != null) req.put("args", JSONArray(args.toList()))
            writer.write(req.toString())
            writer.write("\n")
            writer.flush()
            val resp = JSONObject(reader.readLine() ?: error("SQLite helper closed unexpectedly"))
            val cols = resp.getJSONArray("cols")
            val rows = resp.getJSONArray("rows")
            return object : GrammarSqlCursor {
                private var idx = -1

                override fun moveToFirst(): Boolean {
                    idx = 0
                    return idx < rows.length()
                }

                override fun moveToNext(): Boolean {
                    idx += 1
                    return idx < rows.length()
                }

                private fun cell(i: Int): Any? {
                    val v = rows.getJSONArray(idx).get(i)
                    return if (v === JSONObject.NULL) null else v
                }

                override fun getString(index: Int): String = cell(index)?.toString().orEmpty()

                override fun optString(index: Int): String? = cell(index)?.toString()

                override fun getInt(index: Int): Int = (cell(index) as? Number)?.toInt() ?: 0

                override fun getDouble(index: Int): Double =
                    (cell(index) as? Number)?.toDouble() ?: 0.0

                override fun columnCount(): Int = cols.length()

                override fun close() = Unit
            }
        }

        override fun close() {
            runCatching {
                writer.write("""{"close":true}""" + "\n")
                writer.flush()
                writer.close()
            }
            runCatching { reader.close() }
            proc.waitFor()
        }
    }
}
