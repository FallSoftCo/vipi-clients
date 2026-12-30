package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.shouldShowOnboardingSpeechHelp
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 10 regression guard covering:
 * - Zero standalone Gesture Guide modal & zero multi-button tooltip chrome
 * - Global `strings.xml` + UI literal diction purity
 * - Narwhal & aquatic/bird `wave_hi` palette consistency (no mismatched tan paw)
 * - Onboarding Page 2 zero premature TTS download warning before user taps to hear
 */
class Step10PolishAndDictionUnitTest {
    private fun androidAppRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val candidate = File(dir, "app/src/main/res/values/strings.xml")
            if (candidate.isFile) return File(dir, "app")
            val nested = File(dir, "android/app/src/main/res/values/strings.xml")
            if (nested.isFile) return File(dir, "android/app")
            dir = dir.parentFile
        }
        error("Could not locate android/app from ${System.getProperty("user.dir")}")
    }

    @Test
    fun noStandaloneGestureGuideModalOrMultiButtonTooltipChromeExists() {
        val appMain = File(androidAppRoot(), "src/main/java/co/fallsoft/vipi")
        val allSources = appMain.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val guideHits = allSources.filter { f ->
            val text = f.readText()
            "ChatGesturesGuideDialog" in text ||
                "ChatGesturesFloatingBanner" in text ||
                "ChatGesturesGuideStore" in text ||
                "conversation-gestures-guide" in text ||
                "group-conversation-gestures" in text
        }
        assertTrue(
            "Expected zero standalone Gesture Guide modal references, found: ${guideHits.map { it.name }}",
            guideHits.isEmpty(),
        )

        val tooltipsKt = File(appMain, "chat/ChatGestureTooltips.kt").readText()
        assertFalse(tooltipsKt.contains("AnchoredGestureTooltipActions"))
        assertFalse(tooltipsKt.contains("gesture-coach-guide-button"))
        assertFalse(tooltipsKt.contains("gesture-coach-dismiss-button"))
        assertFalse(tooltipsKt.contains("gesture-coach-close-button"))
        assertFalse(tooltipsKt.contains("onOpenGuide"))

        val deepTooltipKt = File(appMain, "chat/DeepImmersionTooltipCard.kt").readText()
        assertFalse(deepTooltipKt.contains("deep-immersion-tooltip-card"))
        assertFalse(deepTooltipKt.contains("deep-tooltip-keep-deep"))
        assertFalse(deepTooltipKt.contains("OutlinedButton("))
        assertTrue(deepTooltipKt.contains("deep-immersion-header-tooltip"))
    }

    @Test
    fun stringsXmlAndUiLiteralsContainZeroLeakedInternalJargon() {
        val appRoot = androidAppRoot()
        val stringsXml = File(appRoot, "src/main/res/values/strings.xml")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stringsXml)
        val forbidden =
            listOf(
                Regex("""Tune Vipi""", RegexOption.IGNORE_CASE),
                Regex("""Your feel""", RegexOption.IGNORE_CASE),
                Regex("""Capability Atlas""", RegexOption.IGNORE_CASE),
                Regex("""Grammar Lab""", RegexOption.IGNORE_CASE),
                Regex("""Mirror Studio""", RegexOption.IGNORE_CASE),
                Regex("""Living Horizon""", RegexOption.IGNORE_CASE),
                Regex("""Floor\s*[-+–−]?\s*[0-3]""", RegexOption.IGNORE_CASE),
                Regex("""push_wakes""", RegexOption.IGNORE_CASE),
                Regex("""Guided Story""", RegexOption.IGNORE_CASE),
                Regex("""VIP Breakthrough""", RegexOption.IGNORE_CASE),
                Regex("""Sanctuary active""", RegexOption.IGNORE_CASE),
                Regex("""1×,\s*2×"""),
                Regex("""Just yours""", RegexOption.IGNORE_CASE),
                Regex("""Just for you""", RegexOption.IGNORE_CASE),
                Regex("""quiet control room""", RegexOption.IGNORE_CASE),
                Regex("""Me is your""", RegexOption.IGNORE_CASE),
                Regex("""Studio\s*/\s*Workshop""", RegexOption.IGNORE_CASE),
                Regex("""Open Me\b"""),
                Regex("""About Me\b"""),
                Regex("""\bin Me\b"""),
                Regex("""\bto Me\b"""),
                Regex("""\bfor Me\b"""),
            )

        val violations = mutableListOf<String>()
        val strings = doc.getElementsByTagName("string")
        for (i in 0 until strings.length) {
            val el = strings.item(i)
            val name = el.attributes.getNamedItem("name").nodeValue
            val value = el.textContent
            for (rx in forbidden) {
                if (rx.containsMatchIn(value)) {
                    violations += "strings.xml:$name -> '$value' matched ${rx.pattern}"
                }
            }
        }
        val plurals = doc.getElementsByTagName("plurals")
        for (i in 0 until plurals.length) {
            val pl = plurals.item(i)
            val name = pl.attributes.getNamedItem("name").nodeValue
            val items = pl.childNodes
            for (j in 0 until items.length) {
                val child = items.item(j)
                if (child.nodeName == "item") {
                    val value = child.textContent
                    for (rx in forbidden) {
                        if (rx.containsMatchIn(value)) {
                            violations += "strings.xml:$name -> '$value' matched ${rx.pattern}"
                        }
                    }
                }
            }
        }

        val uiLiteralRx = Regex(""""([^"\\]*(?:\\.[^"\\]*)*)"""")
        val uiDir = File(appRoot, "src/main/java/co/fallsoft/vipi")
        for (f in uiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
            f.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (
                    trimmed.startsWith("//") ||
                        trimmed.startsWith("/*") ||
                        trimmed.startsWith("*") ||
                        trimmed.startsWith("import ") ||
                        trimmed.startsWith("package ") ||
                        "testTag(" in line ||
                        "label = \"" in line ||
                        "const val " in line ||
                        "Log." in line ||
                        "require(" in line
                ) {
                    return@forEachIndexed
                }
                for (m in uiLiteralRx.findAll(line)) {
                    val lit = m.groupValues[1]
                    for (rx in forbidden) {
                        if (rx.containsMatchIn(lit)) {
                            violations += "${f.name}:${idx + 1} -> '$lit' matched ${rx.pattern}"
                        }
                    }
                }
            }
        }

        assertTrue(
            "Found leaked internal jargon:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun narwhalAndAquaticSpeciesWaveHiUseMatchingBodyPaletteWithoutTanPaw() {
        val catalog = MirrorV3CatalogCodec.CORE_PACK_V3
        val forbiddenTanArmHex = setOf("#DFC49C", "#C4A276", "#A48056")
        val fittedMammalPads =
            setOf(
                "capybara",
                "corgi",
                "cottontail_rabbit",
                "fennec_fox",
                "grizzly_bear",
                "hedgehog",
                "koala",
                "red_fox",
                "red_panda",
                "sea_otter",
                "shiba_inu",
                "snow_leopard",
                "tanuki",
                "tree_frog",
                "tuxedo_cat",
            )
        val fittedWarmTanCuffSpecies = setOf("grizzly_bear", "red_fox", "snow_leopard")
        val aquaticAndBirdSpecies =
            setOf(
                "narwhal",
                "blue_whale",
                "sea_turtle",
                "octopus",
                "axolotl",
                "atlantic_puffin",
                "kingfisher",
                "flamingo",
            )
        assertTrue("Expected full 36-species catalog", catalog.species.size >= 36)
        for (speciesId in catalog.species.keys.sorted()) {
            val baseFur =
                requireNotNull(catalog.species[speciesId]?.defaultTints?.get("fur_primary")) {
                    "Missing fur_primary for $speciesId"
                }
            for (timeMs in listOf(0L, 250L, 500L, 750L, 1000L)) {
                val scene =
                    MirrorLayerGraph.compileScene(
                        identity = MirrorIdentityDescriptor(revision = 1L, speciesId = speciesId),
                        catalog = catalog,
                        activeClips = listOf(MirrorActiveClipInstance(clipId = "wave_hi")),
                        timeMs = timeMs,
                        framing = MirrorFraming.FULL_BODY,
                    )
                assertTrue("$speciesId wave_hi @$timeMs invalid: ${scene.errorReason}", scene.valid)
                val waveLayers = scene.layers.filter { it.partId.startsWith("pose_wave_") }
                assertTrue("Expected wave layer for $speciesId @$timeMs", waveLayers.isNotEmpty())
                val usedHexes = mutableSetOf<String>()
                for (layer in waveLayers) {
                    for (prim in layer.primitives) {
                        prim.fillHex?.let { usedHexes += it.uppercase() }
                        prim.fillGradient?.stops?.forEach { usedHexes += it.hex.uppercase() }
                    }
                }
                if (speciesId !in fittedWarmTanCuffSpecies) {
                    assertTrue(
                        "$speciesId wave_hi @$timeMs leaked tan arm hexes: ${usedHexes.intersect(forbiddenTanArmHex)}",
                        usedHexes.intersect(forbiddenTanArmHex).isEmpty(),
                    )
                    assertTrue(
                        "$speciesId wave_hi @$timeMs leaked plum paw hex #4B343E",
                        "#4B343E" !in usedHexes,
                    )
                }
                if (speciesId == "t_rex") {
                    assertTrue(
                        "t_rex wave_hi @$timeMs should remap #4B343E to dark green #59684A, got $usedHexes",
                        "#59684A" in usedHexes,
                    )
                }
                if (speciesId !in fittedMammalPads) {
                    assertTrue(
                        "$speciesId wave_hi @$timeMs leaked pink paw pad #E8A4A0",
                        "#E8A4A0" !in usedHexes,
                    )
                }
                if (speciesId in aquaticAndBirdSpecies) {
                    assertTrue(
                        "$speciesId wave_hi @$timeMs should use matching fur_primary $baseFur, got $usedHexes",
                        baseFur.uppercase() in usedHexes,
                    )
                    assertEquals(
                        "$speciesId wave_hi @$timeMs should render a single sleek flipper/wing",
                        1,
                        waveLayers.sumOf { it.primitives.size },
                    )
                }
            }
        }
    }

    @Test
    fun allFourteenLocaleStringsHaveZeroHandleLeaksGrammarMultipliersOrFourBeatLabels() {
        val resDir = File(androidAppRoot(), "src/main/res")
        val xmlFiles =
            resDir
                .listFiles { f -> f.isDirectory && f.name.startsWith("values") }
                ?.map { File(it, "strings.xml") }
                ?.filter { it.isFile }
                ?.sortedBy { it.path }
                .orEmpty()
        assertEquals("Expected all 14 values*/strings.xml files", 14, xmlFiles.size)

        val multiplierKeys =
            setOf(
                "gesture_tooltip_pinch_body",
                "grammar_packs_pinch_hint",
                "grammar_packs_preview_1x",
                "grammar_packs_open_2x",
                "tab_split_shares_label",
            )
        val multiplierRx = Regex("""[012]×""")
        val parameterizedPersonalKeys =
            setOf("omnibar_placeholder", "omnibar_jump_to_me_a11y", "me_wizard_open_me")
        val noLiteralMeKeys =
            setOf(
                "me_wizard_step1_title",
                "me_wizard_step1_body",
                "me_space_subtitle",
                "me_wizard_immersion_comfort",
                "me_directory_title",
                "me_receipt_action_applied",
                "mirror_studio_back_action",
                "alone_time_back_to_me",
                "alone_time_unwind_placeholder",
                "omnibar_route_me_command",
                "omnibar_route_save_to_me",
                "share_target_me",
                "me_wizard_day_studio",
                "me_wizard_eve_studio",
                "horizon_parcel_archived_note",
            )
        val literalMeRx = Regex("""(?<![A-Za-zÀ-ÿ])Me(?![A-Za-zÀ-ÿ])""")
        val violations = mutableListOf<String>()
        for (file in xmlFiles) {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val strings = doc.getElementsByTagName("string")
            val seenParameterized = mutableSetOf<String>()
            for (i in 0 until strings.length) {
                val el = strings.item(i)
                val name = el.attributes.getNamedItem("name").nodeValue
                val text = el.textContent
                if ("rjuniyer" in text) {
                    violations += "${file.parentFile?.name}:$name leaked @rjuniyer"
                }
                if ("4-beat story" in text.lowercase()) {
                    violations += "${file.parentFile?.name}:$name leaked 4-beat story"
                }
                if (name in noLiteralMeKeys && literalMeRx.containsMatchIn(text)) {
                    violations += "${file.parentFile?.name}:$name leaked literal 'Me': '$text'"
                }
                if (name in multiplierKeys && multiplierRx.containsMatchIn(text)) {
                    violations += "${file.parentFile?.name}:$name leaked multiplier '$text'"
                }
                if (name in parameterizedPersonalKeys) {
                    seenParameterized += name
                    if ("%1\$s" !in text) {
                        violations +=
                            "${file.parentFile?.name}:$name missing %1\$s placeholder: '$text'"
                    }
                }
            }
            for (key in parameterizedPersonalKeys - seenParameterized) {
                violations += "${file.parentFile?.name}: missing key $key"
            }
        }
        val mainDir = File(androidAppRoot(), "src/main/java/co/fallsoft/vipi")
        for (kt in mainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
            kt.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if ("4-beat story" in line.lowercase()) {
                    violations += "${kt.name}:${idx + 1} leaked 4-beat story"
                }
            }
        }
        assertTrue(
            "Locale/UI purity violations:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )

        val enDoc =
            DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(File(resDir, "values/strings.xml"))
        val enMap = mutableMapOf<String, String>()
        val nodes = enDoc.getElementsByTagName("string")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            enMap[el.attributes.getNamedItem("name").nodeValue] = el.textContent
        }
        val diegeticLabels =
            setOf(
                enMap["horizon_kite_unlit_a11y"],
                enMap["horizon_kettle_unlit_a11y"],
                enMap["horizon_lantern_unlit_a11y"],
            )
        assertEquals(
            "Kite, kettle, and lantern must have distinct a11y descriptions",
            3,
            diegeticLabels.filterNotNull().size,
        )
    }

    @Test
    fun onboardingPage2DoesNotShowPrematureVoiceDownloadErrorBeforeTap() {
        assertFalse(
            shouldShowOnboardingSpeechHelp(
                showOnlyAfterTap = true,
                userRequestedPlayback = false,
            )
        )
        assertTrue(
            shouldShowOnboardingSpeechHelp(
                showOnlyAfterTap = true,
                userRequestedPlayback = true,
            )
        )
        assertTrue(
            shouldShowOnboardingSpeechHelp(
                showOnlyAfterTap = false,
                userRequestedPlayback = false,
            )
        )
        val mamboDemoKt =
            File(androidAppRoot(), "src/main/java/co/fallsoft/vipi/app/MamboDemoPage.kt").readText()
        assertFalse(
            "MamboDemoPage must not display voice_download_needed unconditionally on first load",
            mamboDemoKt.contains("voice_download_needed"),
        )
        assertTrue(mamboDemoKt.contains("showSpeechHelpOnlyAfterTap = true"))
    }

    @Test
    fun onboardingPage1RestoresFluencyWithFriendsTaglineWithoutVagueFiller() {
        val stringsXml = File(androidAppRoot(), "src/main/res/values/strings.xml").readText()
        assertTrue(
            stringsXml.contains(
                """<string name="mambo_welcome_subtitle" formatted="false">Fluency with friends.</string>"""
            )
        )
        assertTrue(
            stringsXml.contains(
                """<string name="mambo_meaning" formatted="false">Swahili for “What’s up?”</string>"""
            )
        )
        assertFalse(stringsXml.contains("Private chats that help you learn a language."))
        val onboardingKt =
            File(androidAppRoot(), "src/main/java/co/fallsoft/vipi/app/MamboOnboarding.kt")
                .readText()
        assertTrue(onboardingKt.contains("R.string.mambo_welcome_subtitle"))
        assertTrue(onboardingKt.contains("R.string.mambo_meaning"))
    }

    @Test
    fun directTimelineBottomPaddingClearsFloatingChatActionRail() {
        val base = co.fallsoft.vipi.chat.BASE_TIMELINE_BOTTOM_PADDING_DP
        val offset = co.fallsoft.vipi.chat.FLOATING_CHAT_RAIL_BOTTOM_OFFSET_DP
        val buttonSize = co.fallsoft.vipi.chat.FLOATING_CHAT_RAIL_BUTTON_SIZE_DP
        val gap = co.fallsoft.vipi.chat.FLOATING_CHAT_RAIL_BUTTON_GAP_DP
        assertEquals(
            base,
            co.fallsoft.vipi.chat.floatingChatRailBottomClearanceDp(
                actionVisible = false,
                voicePillVisible = false,
            ),
        )
        val oneButton =
            co.fallsoft.vipi.chat.floatingChatRailBottomClearanceDp(
                actionVisible = false,
                voicePillVisible = true,
            )
        assertEquals(
            oneButton,
            co.fallsoft.vipi.chat.floatingChatRailBottomClearanceDp(true, false),
        )
        assertTrue(
            "Single floating button clearance ($oneButton dp) must exceed bottom offset + button height (${offset + buttonSize} dp)",
            oneButton >= offset + buttonSize + 8,
        )
        val twoButtons =
            co.fallsoft.vipi.chat.floatingChatRailBottomClearanceDp(
                actionVisible = true,
                voicePillVisible = true,
            )
        assertTrue(
            "Two stacked floating buttons clearance ($twoButtons dp) must exceed stack top (${offset + buttonSize * 2 + gap} dp)",
            twoButtons >= offset + buttonSize * 2 + gap + 8,
        )

        val hostSlots =
            File(
                    androidAppRoot(),
                    "src/main/java/co/fallsoft/vipi/chat/FriendConversationHostSlots.kt",
                )
                .readText()
        assertTrue(hostSlots.contains("floatingChatRailBottomClearanceDp("))
        assertTrue(hostSlots.contains("bottomPadding = timelineBottomPadding"))
        val chrome =
            File(
                    androidAppRoot(),
                    "src/main/java/co/fallsoft/vipi/chat/FriendConversationChrome.kt",
                )
                .readText()
        assertTrue(chrome.contains("bottom = bottomPadding"))
    }
}
