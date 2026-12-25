package co.fallsoft.vipi.immersion

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GrammarCatalogUnitTest {
    private fun loadRepoCatalogJson(): String {
        val candidates =
            listOf(
                File("../../data/grammar/grammar-catalog-v1.json"),
                File("../data/grammar/grammar-catalog-v1.json"),
                File("data/grammar/grammar-catalog-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error(
                    "Could not locate data/grammar/grammar-catalog-v1.json from ${File(".").absolutePath}"
                )
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun parsesCanonicalRepositoryCatalog() {
        val catalog = GrammarCatalog.parse(loadRepoCatalogJson())
        assertEquals(GrammarCatalog.CATALOG_SCHEMA, catalog.schema)
        assertEquals(65, catalog.packs.size)
        assertEquals(GrammarCatalog.FLAGSHIP_LANGUAGES.toSet(), catalog.packs.keys)
        assertEquals(catalog.specFor("nb"), catalog.specFor("no"))
        assertEquals(catalog.specFor("nb"), catalog.specFor("nb-NO"))
        assertEquals(catalog.specFor("id"), catalog.specFor("in"))
        assertEquals(catalog.specFor("tl"), catalog.specFor("fil"))

        for (lang in GrammarCatalog.FLAGSHIP_LANGUAGES) {
            val spec = catalog.specFor(lang)
            assertNotNull("Missing pack spec for $lang", spec)
            requireNotNull(spec)
            assertTrue("Expected zero_gpl_lgpl_nc=true for $lang", spec.zeroGplLgplNc)
            assertTrue("Expected positive bytes for $lang", spec.bytes > 0L)
            assertTrue("Expected positive gzipBytes for $lang", spec.gzipBytes > 0L)
            assertEquals("Expected 64-char sha256 for $lang", 64, spec.sha256.length)
            assertEquals("Expected 64-char gzipSha256 for $lang", 64, spec.gzipSha256.length)
            assertTrue("Expected non-empty upstreams for $lang", spec.upstreams.isNotEmpty())
            val url = GrammarCatalog.resolveDownloadUrl(GrammarCatalog.CDN_BASE_URL, spec)
            assertTrue(url.startsWith("https://voices.mambovipi.app/grammar-v1/"))
            assertTrue(url.endsWith(".sqlite.gz"))
            assertEquals(lang in setOf("ar", "he", "fa", "ur", "ug"), spec.isRtl)
        }
    }

    @Test
    fun rejectsUnsafeCatalogEntriesAndUrls() {
        val base = loadRepoCatalogJson()
        val badSchema = base.replace("vipi-grammar-cdn-catalog-1", "bad-schema-99")
        assertThrowsIllegal { GrammarCatalog.parse(badSchema) }

        val badTraversal = base.replace("grammar-v1/ar/", "grammar-v1/../")
        assertThrowsIllegal { GrammarCatalog.parse(badTraversal) }

        val badLicenseFlag =
            base.replace("\"zero_gpl_lgpl_nc\": true", "\"zero_gpl_lgpl_nc\": false")
        assertThrowsIllegal { GrammarCatalog.parse(badLicenseFlag) }

        val catalog = GrammarCatalog.parse(base)
        val ar = catalog.specFor("ar")!!
        assertThrowsIllegal {
            GrammarCatalog.resolveDownloadUrl("http://voices.mambovipi.app/", ar)
        }
        assertThrowsIllegal {
            GrammarCatalog.resolveDownloadUrl("https://user:pass@voices.mambovipi.app/", ar)
        }
        assertThrowsIllegal {
            GrammarCatalog.resolveDownloadUrl("https://voices.mambovipi.app/?token=1", ar)
        }
        val loopback =
            GrammarCatalog.resolveDownloadUrl(
                "http://127.0.0.1:8080/",
                ar,
                allowLoopbackHttp = true,
            )
        assertTrue(loopback.startsWith("http://127.0.0.1:8080/grammar-v1/ar/"))
    }

    @Test
    fun arabicNormalizerPreservesOffsetsAndNormalizesChatForms() {
        val text = "مرحباً @ali https://example.com كتـــاب جميييل!"
        val tokens = ArabicGrammarNormalizer.tokenize(text)
        for (tok in tokens) {
            assertEquals(tok.raw, text.substring(tok.startUtf16, tok.endUtf16))
        }
        assertTrue(tokens.any { it.kind == "protected" && it.raw == "@ali" })
        assertTrue(tokens.any { it.kind == "protected" && it.raw == "https://example.com" })

        val marhaban = tokens.first { it.raw == "مرحباً" }
        assertTrue(marhaban.hasDiacritics)
        assertEquals(ArabicGrammarNormalizer.FATHATAN.toString(), marhaban.trailingTanween)

        val kitab = tokens.first { it.raw == "كتـــاب" }
        assertEquals("كتاب", kitab.norm)
        assertTrue(kitab.chatNotes.any { it.contains("Kashida") })

        val jamil = tokens.first { it.raw == "جميييل" }
        assertEquals("جميل", jamil.cleanUnfolded)
        assertTrue(jamil.chatNotes.any { it.contains("Elongation") })

        assertEquals("مدرسه", ArabicGrammarNormalizer.normAr("مَدْرَسَةٌ"))
        assertEquals("الي", ArabicGrammarNormalizer.normAr("إلى"))
        assertFalse(ArabicGrammarNormalizer.isHarakat('ك'))
        assertTrue(ArabicGrammarNormalizer.isHarakat(ArabicGrammarNormalizer.FATHA))
    }

    @Test
    fun boundedLruCacheEnforcesCapAndConcurrency() {
        val cache = GrammarBoundedCache<Int, Int>(maxEntries = 16)
        for (i in 0 until 100) {
            cache.put(i, i * 10)
        }
        assertEquals(16, cache.size())
        assertEquals(null, cache.get(0))
        assertEquals(990, cache.get(99))

        val concurrent = GrammarBoundedCache<String, Int>(maxEntries = 64)
        val pool = Executors.newFixedThreadPool(4)
        val latch = CountDownLatch(4)
        val errors = AtomicInteger(0)
        repeat(4) { worker ->
            pool.execute {
                try {
                    for (i in 0 until 500) {
                        val key = "k-${(worker * 37 + i) % 120}"
                        concurrent.getOrPut(key) { i }
                        concurrent.get(key)
                    }
                } catch (_: Throwable) {
                    errors.incrementAndGet()
                } finally {
                    latch.countDown()
                }
            }
        }
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertEquals(0, errors.get())
        assertTrue(concurrent.size() <= 64)
    }

    @Test
    fun languageDetectionSelectsExpectedFlagshipPack() {
        assertEquals("ar", GrammarLanguageDetection.detectForMessage("أريد أن أذهب", "es", "de"))
        assertEquals("ko", GrammarLanguageDetection.detectForMessage("오늘 날씨가 좋아요", "es", "en"))
        assertEquals("ja", GrammarLanguageDetection.detectForMessage("昨日駅で待ちました", "zh", "en"))
        assertEquals("zh", GrammarLanguageDetection.detectForMessage("把门关上", "es", "en"))
        assertEquals("ja", GrammarLanguageDetection.detectForMessage("電車", "ja", "en"))
        assertEquals("ru", GrammarLanguageDetection.detectForMessage("Привет мир", "es", "en"))
        assertEquals(
            "tr",
            GrammarLanguageDetection.detectForMessage("İstanbul'da yaşıyorum", null, "en"),
        )
        assertEquals(
            "de",
            GrammarLanguageDetection.detectForMessage("Ich rufe dich später an.", null, "en"),
        )
        assertEquals("es", GrammarLanguageDetection.detectForMessage("¿Cómo estás?", null, "en"))
        assertEquals(
            "pt",
            GrammarLanguageDetection.detectForMessage("Vou à estação amanhã.", null, "en"),
        )
        assertEquals(
            "fr",
            GrammarLanguageDetection.detectForMessage("Mon cœur bat vite.", null, "en"),
        )
        assertEquals(
            "fr",
            GrammarLanguageDetection.detectForMessage("Bonjour à tous", "fr-FR", "en"),
        )
        assertEquals(
            "pt",
            GrammarLanguageDetection.detectForMessage("Tudo bem com você?", "pt-BR", "en"),
        )
        assertEquals(
            "he",
            GrammarLanguageDetection.detectForMessage("מה קורה? אני בדרך לתחנה", "en", "en"),
        )
        assertEquals(
            "hi",
            GrammarLanguageDetection.detectForMessage("मैं अभी स्टेशन पहुँच रहा हूँ।", "en", "en"),
        )
        assertEquals(
            "ur",
            GrammarLanguageDetection.detectForMessage("میں ابھی اسٹیشن پہنچ رہا ہوں۔", "en", "en"),
        )
        assertEquals(
            "fa",
            GrammarLanguageDetection.detectForMessage("دارم به ایستگاه قطار می‌روم.", "en", "en"),
        )
        assertEquals(
            "it",
            GrammarLanguageDetection.detectForMessage("Domani andrò alla stazione.", "it-IT", "en"),
        )
        assertEquals(
            "en",
            GrammarLanguageDetection.detectForMessage(
                "I'd've called you back sooner.",
                "en-US",
                "es",
            ),
        )
        assertEquals(
            "uk",
            GrammarLanguageDetection.detectForMessage("Привіт, друже! Ми п'ємо каву.", "en", "en"),
        )
        assertEquals(
            "el",
            GrammarLanguageDetection.detectForMessage("Ο φίλος πηγαίνει στο γραφείο.", "en", "en"),
        )
        assertEquals(
            "pl",
            GrammarLanguageDetection.detectForMessage("Piję dobrą kawę z bratem.", null, "en"),
        )
        assertEquals(
            "cs",
            GrammarLanguageDetection.detectForMessage("Ahoj Petře, jak se máte?", null, "en"),
        )
        assertEquals(
            "ro",
            GrammarLanguageDetection.detectForMessage("Vreau să merg la școală.", null, "en"),
        )
        assertEquals(
            "ca",
            GrammarLanguageDetection.detectForMessage("Vam veure una pel·lícula.", null, "en"),
        )
        assertEquals(
            "sv",
            GrammarLanguageDetection.detectForMessage("Igår ringde hon mig.", null, "en"),
        )
        assertEquals(
            "da",
            GrammarLanguageDetection.detectForMessage("I morgen tager vi toget.", "da-DK", "en"),
        )
        assertEquals(
            "nb",
            GrammarLanguageDetection.detectForMessage("Det store huset står nær boka.", "no", "en"),
        )
        assertEquals(
            "nl",
            GrammarLanguageDetection.detectForMessage("Ik bel je morgen op.", "nl-NL", "en"),
        )
        assertEquals(
            "sr",
            GrammarLanguageDetection.detectForMessage(
                "Хоћу да идем кући и љубав.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "bg",
            GrammarLanguageDetection.detectForMessage(
                "Градът е красив и книгата е на масата.",
                "bg-BG",
                "en",
            ),
        )
        assertEquals(
            "is",
            GrammarLanguageDetection.detectForMessage("Mér finnst þetta flott.", null, "en"),
        )
        assertEquals(
            "hu",
            GrammarLanguageDetection.detectForMessage("Örülök, hogy ő itt van.", null, "en"),
        )
        assertEquals(
            "lt",
            GrammarLanguageDetection.detectForMessage("Važiuoju į darbą rytoj.", null, "en"),
        )
        assertEquals(
            "lv",
            GrammarLanguageDetection.detectForMessage("Es dzīvoju Rīgā.", null, "en"),
        )
        assertEquals(
            "sk",
            GrammarLanguageDetection.detectForMessage("Dobrý deň, ľúbim ťa.", null, "en"),
        )
        assertEquals(
            "hr",
            GrammarLanguageDetection.detectForMessage("Idemo u Đakovo sutra.", null, "en"),
        )
        assertEquals(
            "fi",
            GrammarLanguageDetection.detectForMessage("Asun Helsingissä talossa.", "fi-FI", "en"),
        )
        assertEquals(
            "et",
            GrammarLanguageDetection.detectForMessage("Elan Tallinnas sõbraga.", "et-EE", "en"),
        )
        assertEquals(
            "sl",
            GrammarLanguageDetection.detectForMessage("Midva sva dobra prijatelja.", "sl-SI", "en"),
        )
        assertEquals(
            "sq",
            GrammarLanguageDetection.detectForMessage("Libri i mikut është këtu.", "sq-AL", "en"),
        )
        assertEquals(
            "sw",
            GrammarLanguageDetection.detectForMessage("Ninakupenda sana rafiki.", "sw-KE", "en"),
        )
        assertEquals(
            "vi",
            GrammarLanguageDetection.detectForMessage(
                "Xin chào bạn, hôm nay bạn có khỏe không?",
                null,
                "en",
            ),
        )
        assertEquals(
            "be",
            GrammarLanguageDetection.detectForMessage(
                "Прывітанне, сябра! Сёння цёпла і ўтульна.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "mk",
            GrammarLanguageDetection.detectForMessage(
                "Добар ден, ќе дојдам утре со книгата.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "az",
            GrammarLanguageDetection.detectForMessage(
                "Salam, mən evdə kitab oxuyuram.",
                null,
                "en",
            ),
        )
        assertEquals(
            "cy",
            GrammarLanguageDetection.detectForMessage(
                "Mae'r dŵr yn oer heddiw yn fy nhŷ.",
                null,
                "en",
            ),
        )
        assertEquals(
            "id",
            GrammarLanguageDetection.detectForMessage(
                "Saya sedang membaca buku di rumah.",
                "id-ID",
                "en",
            ),
        )
        assertEquals(
            "ms",
            GrammarLanguageDetection.detectForMessage(
                "Saya hendak pergi ke pejabat esok.",
                "ms-MY",
                "en",
            ),
        )
        assertEquals(
            "tl",
            GrammarLanguageDetection.detectForMessage(
                "Kumain na ba kayo sa bahay?",
                "fil-PH",
                "en",
            ),
        )
        assertEquals(
            "af",
            GrammarLanguageDetection.detectForMessage(
                "Ek het nie die boek gelees nie.",
                "af-ZA",
                "en",
            ),
        )
        assertEquals(
            "eu",
            GrammarLanguageDetection.detectForMessage(
                "Nik liburua irakurri dut gaur.",
                "eu-ES",
                "en",
            ),
        )
        assertEquals(
            "bs",
            GrammarLanguageDetection.detectForMessage(
                "Doći ću sutra u Sarajevo.",
                "bs-BA",
                "en",
            ),
        )
        assertEquals(
            "gl",
            GrammarLanguageDetection.detectForMessage(
                "Mañá vou pola rúa coa miña amiga.",
                null,
                "gl",
            ),
        )
        assertEquals(
            "ga",
            GrammarLanguageDetection.detectForMessage(
                "Tá an leabhar agam sa bhaile.",
                "ga-IE",
                "en",
            ),
        )
        assertEquals(
            "th",
            GrammarLanguageDetection.detectForMessage(
                "สวัสดีครับ วันนี้สบายดีไหม",
                "en",
                "en",
            ),
        )
        assertEquals(
            "bn",
            GrammarLanguageDetection.detectForMessage(
                "আমি আজ বাংলা বই পড়ছি।",
                "en",
                "en",
            ),
        )
        assertEquals(
            "ta",
            GrammarLanguageDetection.detectForMessage(
                "நான் இன்று புத்தகம் படிக்கிறேன்.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "te",
            GrammarLanguageDetection.detectForMessage(
                "నేను ఈరోజు పుస్తకం చదువుతున్నాను.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "mr",
            GrammarLanguageDetection.detectForMessage(
                "मी आज सकाळी शाळेत गेलो होतो.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "gu",
            GrammarLanguageDetection.detectForMessage(
                "હું આજે ગુજરાતી પુસ્તક વાંચું છું.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "kn",
            GrammarLanguageDetection.detectForMessage(
                "ನಾನು ಇಂದು ಪುಸ್ತಕ ಓದುತ್ತಿದ್ದೇನೆ.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "ml",
            GrammarLanguageDetection.detectForMessage(
                "ഞാൻ ഇന്ന് പുസ്തകം വായിക്കുന്നു.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "ka",
            GrammarLanguageDetection.detectForMessage(
                "მე დღეს წიგნს ვკითხულობ.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "ug",
            GrammarLanguageDetection.detectForMessage(
                "مەن بۈگۈن مەكتەپتە كىتاب ئوقۇۋاتىمەن.",
                "en",
                "en",
            ),
        )
        assertEquals(
            "eo",
            GrammarLanguageDetection.detectForMessage(
                "Ĉu vi ŝatas legi librojn ĉi tie?",
                null,
                "en",
            ),
        )
        assertEquals(
            "ht",
            GrammarLanguageDetection.detectForMessage(
                "Mwen pral lakay mwen demen.",
                "ht-HT",
                "en",
            ),
        )
        assertEquals(
            "mt",
            GrammarLanguageDetection.detectForMessage(
                "Il-ħobż u l-ġobon huma ħelu ħafna.",
                null,
                "en",
            ),
        )
    }

    private fun assertThrowsIllegal(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }
}
