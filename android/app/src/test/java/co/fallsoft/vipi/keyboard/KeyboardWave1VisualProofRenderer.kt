package co.fallsoft.vipi.keyboard

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import co.fallsoft.vipi.immersion.LiveComposerLensPreview
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.font.TextAttribute
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.text.AttributedString
import javax.imageio.ImageIO

data class VisualProofSummary(
    val widthPx: Int,
    val heightPx: Int,
    val panelLanguages: List<String>,
)

/**
 * High-DPI (`2640×1980` @ 2x Retina) Java2D visual proof renderer executing the REAL `:core` +
 * `:app` Wave 1 keyboard controllers (`VipiKeyboardController`, `Wave1KeyboardLayouts`,
 * `Wave1KeyboardEngine`, `HangulJamoAutomaton`, `LiveComposerLensState`) in Vipi's warm Guava & Ink
 * parchment craft.
 *
 * Strictly zero AI-isms:
 * - Zero nested cards-in-cards, zero ALL-CAPS micro-eyebrows, zero sparkle icons, zero
 *   "AI"/"Smart"/"Magic" copy.
 * - Single unified `LiveComposerLens` strip directly above the 4 tactile parchment key rows.
 */
object KeyboardWave1VisualProofRenderer {
    const val WIDTH_PX = 2640
    const val HEIGHT_PX = 1980

    // Canonical Guava & Ink light-mode roles (`design/palette.json`)
    private val CANVAS = Color(0xFF, 0xF8, 0xEF)
    private val SURFACE = Color(0xFF, 0xFD, 0xF8)
    private val INCOMING_DECK = Color(0xEB, 0xDD, 0xD2)
    private val OUTGOING_BUBBLE = Color(0xF4, 0xBA, 0xAA)
    private val SUBDUED = Color(0xEE, 0xDF, 0xD9)
    private val INK = Color(0x35, 0x22, 0x33)
    private val SECONDARY = Color(0x6D, 0x52, 0x63)
    private val ACTION = Color(0x87, 0x38, 0x52)
    private val ON_ACTION = Color(0xFF, 0xF4, 0xE9)
    private val OUTLINE = Color(0x98, 0x7B, 0x81)
    private val KEY_LIP = Color(0xBC, 0xA6, 0x9C)
    private val SEPARATOR = Color(0xE3, 0xD4, 0xC9)
    private val PRACTICE_FILL = Color(0xF6, 0xDB, 0x8D)
    private val PRACTICE_WASH = Color(0xF6, 0xDB, 0x8D, 74)
    private val PRACTICE_STRIP_WASH = Color(0xF6, 0xDB, 0x8D, 52)
    private val PRACTICE_INK = Color(0x56, 0x38, 0x0C)
    private val POPUP_SHADOW = Color(0x35, 0x22, 0x33, 36)

    private val availableFamilies: Set<String> by lazy {
        GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
    }

    private fun pickFont(preferred: List<String>, style: Int, size: Int): Font {
        val family = preferred.firstOrNull { it in availableFamilies } ?: Font.SANS_SERIF
        return Font(family, style, size)
    }

    private fun uiFont(style: Int, size: Int): Font =
        pickFont(listOf("Noto Sans", "DejaVu Sans", Font.SANS_SERIF), style, size)

    private fun scriptFont(languageCode: String, style: Int, size: Int): Font =
        when (languageCode) {
            "ko" ->
                pickFont(listOf("Noto Sans CJK KR", "Noto Sans CJK JP", "DejaVu Sans"), style, size)
            "ar" ->
                pickFont(
                    listOf("Noto Sans Arabic", "Noto Naskh Arabic", "DejaVu Sans"),
                    style,
                    size,
                )
            "he" -> pickFont(listOf("Noto Sans Hebrew", "DejaVu Sans"), style, size)
            else -> pickFont(listOf("DejaVu Sans", "Noto Sans", Font.SANS_SERIF), style, size)
        }

    private fun fontForChar(ch: Char, primary: Font, fallbackChain: List<Font>): Font {
        if (primary.canDisplay(ch)) return primary
        return fallbackChain.firstOrNull { it.canDisplay(ch) } ?: fallbackChain.last()
    }

    private fun fallbackChainFor(style: Int, size: Int): List<Font> =
        listOf(
            pickFont(listOf("DejaVu Sans"), style, size),
            pickFont(listOf("Noto Sans CJK KR"), style, size),
            pickFont(listOf("Noto Sans Arabic"), style, size),
            Font(Font.SANS_SERIF, style, size),
        )

    private fun measureMixedWidth(g: Graphics2D, text: String, primary: Font): Int {
        if (text.isEmpty()) return 0
        val fallbacks = fallbackChainFor(primary.style, primary.size)
        var total = 0
        var runStart = 0
        var runFont = fontForChar(text[0], primary, fallbacks)
        for (i in 1 until text.length) {
            val f = fontForChar(text[i], primary, fallbacks)
            if (f != runFont) {
                total += g.getFontMetrics(runFont).stringWidth(text.substring(runStart, i))
                runStart = i
                runFont = f
            }
        }
        total += g.getFontMetrics(runFont).stringWidth(text.substring(runStart))
        return total
    }

    private fun drawMixedString(g: Graphics2D, text: String, x: Int, y: Int, primary: Font) {
        if (text.isEmpty()) return
        val fallbacks = fallbackChainFor(primary.style, primary.size)
        val attr = AttributedString(text)
        var runStart = 0
        var runFont = fontForChar(text[0], primary, fallbacks)
        for (i in 1 until text.length) {
            val f = fontForChar(text[i], primary, fallbacks)
            if (f != runFont) {
                attr.addAttribute(TextAttribute.FONT, runFont, runStart, i)
                runStart = i
                runFont = f
            }
        }
        attr.addAttribute(TextAttribute.FONT, runFont, runStart, text.length)
        g.drawString(attr.iterator, x, y)
    }

    private fun drawSendUpArrowIcon(g: Graphics2D, cx: Float, cy: Float) {
        val prev = g.stroke
        g.stroke = BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Line2D.Float(cx, cy + 12f, cx, cy - 12f))
        val head =
            Path2D.Float().apply {
                moveTo(cx - 9.5f, cy - 3f)
                lineTo(cx, cy - 12.5f)
                lineTo(cx + 9.5f, cy - 3f)
            }
        g.draw(head)
        g.stroke = prev
    }

    private fun drawShiftIcon(g: Graphics2D, cx: Float, cy: Float) {
        val prev = g.stroke
        g.stroke = BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val p =
            Path2D.Float().apply {
                moveTo(cx, cy - 12f)
                lineTo(cx + 12f, cy + 1f)
                lineTo(cx + 5.5f, cy + 1f)
                lineTo(cx + 5.5f, cy + 11f)
                lineTo(cx - 5.5f, cy + 11f)
                lineTo(cx - 5.5f, cy + 1f)
                lineTo(cx - 12f, cy + 1f)
                closePath()
            }
        g.draw(p)
        g.stroke = prev
    }

    private fun drawBackspaceIcon(g: Graphics2D, cx: Float, cy: Float) {
        val prev = g.stroke
        g.stroke = BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val p =
            Path2D.Float().apply {
                moveTo(cx - 14f, cy)
                lineTo(cx - 6f, cy - 10f)
                lineTo(cx + 13f, cy - 10f)
                lineTo(cx + 13f, cy + 10f)
                lineTo(cx - 6f, cy + 10f)
                closePath()
            }
        g.draw(p)
        g.draw(Line2D.Float(cx + 0f, cy - 4.5f, cx + 7.5f, cy + 4.5f))
        g.draw(Line2D.Float(cx + 7.5f, cy - 4.5f, cx + 0f, cy + 4.5f))
        g.stroke = prev
    }

    private fun drawEmojiSmileIcon(g: Graphics2D, cx: Float, cy: Float) {
        val prev = g.stroke
        g.stroke = BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Ellipse2D.Float(cx - 12.5f, cy - 12.5f, 25f, 25f))
        g.fill(Ellipse2D.Float(cx - 6.2f, cy - 4.8f, 3.4f, 3.4f))
        g.fill(Ellipse2D.Float(cx + 2.8f, cy - 4.8f, 3.4f, 3.4f))
        g.draw(Arc2D.Float(cx - 6.8f, cy - 4f, 13.6f, 11.5f, 200f, 140f, Arc2D.OPEN))
        g.stroke = prev
    }

    fun renderProofPng(outputFile: File): VisualProofSummary {
        outputFile.parentFile?.mkdirs()

        // (a) Korean Hangul composed via REAL HangulJamoAutomaton + LiveComposerLens preview
        val koCtrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ko")
        val koKeys = koCtrl.activeLayoutSpec.letterRows.flatten().associateBy { it.primary }
        listOf("ㅇ", "ㅏ", "ㄴ", "ㄴ", "ㅕ", "ㅇ", "ㅎ", "ㅏ", "ㅅ", "ㅔ", "ㅇ", "ㅛ").forEachIndexed { i, j ->
            koCtrl.tapKey(koKeys.getValue(j), nowMs = (i + 1) * 15L)
        }
        val koSpace = koCtrl.activeRows.flatten().first { it.role == Wave1KeyRole.SPACE }
        koCtrl.tapKey(koSpace, nowMs = 300L)
        listOf(
                "ㅇ",
                "ㅗ",
                "ㄴ",
                "ㅡ",
                "ㄹ",
                " ",
                "ㅋ",
                "ㅓ",
                "ㅍ",
                "ㅣ",
                " ",
                "ㅁ",
                "ㅏ",
                "ㅅ",
                "ㅣ",
                "ㄹ",
                "ㄲ",
                "ㅏ",
                "ㅇ",
                "ㅛ",
            )
            .forEachIndexed { i, j ->
                if (j == " ") {
                    koCtrl.tapKey(koSpace, nowMs = 350L + i * 15L)
                } else if (j == "ㄲ") {
                    val shift = koCtrl.activeRows.flatten().first { it.role == Wave1KeyRole.SHIFT }
                    koCtrl.tapKey(shift, nowMs = 350L + i * 15L)
                    koCtrl.tapKey(koKeys.getValue("ㄱ"), nowMs = 355L + i * 15L)
                } else {
                    koCtrl.tapKey(koKeys.getValue(j), nowMs = 350L + i * 15L)
                }
            }
        koCtrl.syncExternalTextFieldValue(
            TextFieldValue(
                text = koCtrl.textFieldValue.text,
                selection = TextRange(koCtrl.textFieldValue.text.length),
            )
        )
        koCtrl.onDraftIdlePreviewResolved(
            LiveComposerLensPreview(
                sourceText = koCtrl.textFieldValue.text,
                displayText = "Hello, shall we grab coffee today?",
                spokenText = koCtrl.textFieldValue.text,
                spokenLanguage = "ko",
            )
        )

        // (b) Arabic RTL with phonetic hints + unified LiveComposerLens preview
        val arCtrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ar")
        val arDraft = "صباح الخير، نلتقي في المقهى"
        arCtrl.syncExternalTextFieldValue(
            TextFieldValue(text = arDraft, selection = TextRange(arDraft.length))
        )
        arCtrl.onDraftIdlePreviewResolved(
            LiveComposerLensPreview(
                sourceText = arDraft,
                displayText = "Good morning, let's meet at the café",
                spokenText = arDraft,
                spokenLanguage = "ar",
            )
        )

        // (c) Russian Cyrillic with phonetic hints + active inline candidates in unified strip
        val ruCtrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ru")
        val ruDraft = "Привет, увидимся завтра"
        ruCtrl.syncExternalTextFieldValue(
            TextFieldValue(text = ruDraft, selection = TextRange(ruDraft.length))
        )

        // (d) Spanish Latin with long-press diacritics popover active on 'a' ("á à ä â ã")
        val esCtrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "es")
        val esDraft = "Nos vemos en el café mañan"
        esCtrl.syncExternalTextFieldValue(
            TextFieldValue(text = esDraft, selection = TextRange(esDraft.length))
        )

        val image = BufferedImage(WIDTH_PX, HEIGHT_PX, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_ON,
        )
        g.setRenderingHint(
            RenderingHints.KEY_FRACTIONALMETRICS,
            RenderingHints.VALUE_FRACTIONALMETRICS_ON,
        )

        g.color = CANVAS
        g.fillRect(0, 0, WIDTH_PX, HEIGHT_PX)

        // Quiet editorial page header on warm parchment (zero ALL-CAPS eyebrows, zero AI-isms)
        g.color = INK
        g.font = uiFont(Font.BOLD, 44)
        g.drawString("Vipi Built-In Multilingual Keyboard — Wave 1", 84, 86)
        g.color = SECONDARY
        g.font = uiFont(Font.PLAIN, 24)
        g.drawString(
            "Guava & Ink tactile keycaps · Phonetic hints on by default for non-Latin scripts · Single unified LiveComposerLens strip",
            84,
            128,
        )

        val panelW = 1200
        val panelH = 840
        val col0X = 84
        val col1X = 1356
        val row0Y = 172
        val row1Y = 1072

        drawPhoneKeyboardPanel(
            g = g,
            x = col0X,
            y = row0Y,
            w = panelW,
            h = panelH,
            title = "Korean Hangul · 한국어",
            subtitle = "2-Bulsik jamo composition + phonetic hints + LiveComposerLens",
            peerMessage = "오늘 오후에 시간 괜찮아요?",
            controller = koCtrl,
            longPressAnchorChar = null,
            longPressSelectedIdx = 0,
        )

        drawPhoneKeyboardPanel(
            g = g,
            x = col1X,
            y = row0Y,
            w = panelW,
            h = panelH,
            title = "Arabic · العربية",
            subtitle = "Right-to-left script direction + phonetic hints + LiveComposerLens",
            peerMessage = "أهلاً! متى نلتقي اليوم؟",
            controller = arCtrl,
            longPressAnchorChar = null,
            longPressSelectedIdx = 0,
        )

        drawPhoneKeyboardPanel(
            g = g,
            x = col0X,
            y = row1Y,
            w = panelW,
            h = panelH,
            title = "Russian Cyrillic · Русский",
            subtitle = "ЙЦУКЕН layout with Romanized phonetic hints + inline candidates",
            peerMessage = "Как дела сегодня?",
            controller = ruCtrl,
            longPressAnchorChar = null,
            longPressSelectedIdx = 0,
        )

        drawPhoneKeyboardPanel(
            g = g,
            x = col1X,
            y = row1Y,
            w = panelW,
            h = panelH,
            title = "Spanish · Español",
            subtitle = "Dedicated ñ key + slide-to-select long-press diacritic popover",
            peerMessage = "¿Nos vemos mañana por la tarde?",
            controller = esCtrl,
            longPressAnchorChar = "a",
            longPressSelectedIdx = 0,
        )

        g.dispose()
        ImageIO.write(image, "PNG", outputFile)
        return VisualProofSummary(
            widthPx = WIDTH_PX,
            heightPx = HEIGHT_PX,
            panelLanguages = listOf("ko", "ar", "ru", "es"),
        )
    }

    private fun drawPhoneKeyboardPanel(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        title: String,
        subtitle: String,
        peerMessage: String,
        controller: VipiKeyboardController,
        longPressAnchorChar: String?,
        longPressSelectedIdx: Int,
    ) {
        val lang = controller.activeLanguageCode
        val isRtl = controller.isRtlLayout

        // Quiet editorial caption above the viewport frame
        val titleFont = scriptFont(lang, Font.BOLD, 28)
        g.color = INK
        drawMixedString(g, title, x + 6, y + 30, titleFont)
        g.color = SECONDARY
        drawMixedString(g, subtitle, x + 6, y + 58, uiFont(Font.PLAIN, 20))

        val vpY = y + 76
        val vpH = h - 76
        val frameShape =
            RoundRectangle2D.Float(x.toFloat(), vpY.toFloat(), w.toFloat(), vpH.toFloat(), 36f, 36f)
        g.color = CANVAS
        g.fill(frameShape)

        // Incoming peer chat bubble + composer bar above the unified strip
        val chatAreaH = 224
        val bubbleFont = scriptFont(lang, Font.PLAIN, 24)
        val peerTextW = measureMixedWidth(g, peerMessage, bubbleFont)
        val peerW = (peerTextW + 48).coerceAtMost(w - 140)
        val peerX = if (isRtl) (x + w - 36 - peerW) else (x + 36)
        val peerY = vpY + 26
        val peerRect =
            RoundRectangle2D.Float(peerX.toFloat(), peerY.toFloat(), peerW.toFloat(), 62f, 28f, 28f)
        g.color = INCOMING_DECK
        g.fill(peerRect)
        g.color = KEY_LIP
        g.stroke = BasicStroke(1.5f)
        g.draw(peerRect)
        g.color = INK
        val peerTextX = if (isRtl) (peerX + peerW - 24 - peerTextW) else (peerX + 24)
        drawMixedString(g, peerMessage, peerTextX, peerY + 39, bubbleFont)

        // Composer input capsule
        val compX = x + 32
        val compY = vpY + 114
        val compW = w - 134
        val compH = 78
        val compRect =
            RoundRectangle2D.Float(
                compX.toFloat(),
                compY.toFloat(),
                compW.toFloat(),
                compH.toFloat(),
                38f,
                38f,
            )
        g.color = SURFACE
        g.fill(compRect)
        g.color = ACTION
        g.stroke = BasicStroke(2.2f)
        g.draw(compRect)

        val draft = controller.textFieldValue.text
        val draftFont = scriptFont(lang, Font.PLAIN, 25)
        val draftFm = g.getFontMetrics(draftFont)
        val draftW = measureMixedWidth(g, draft, draftFont)
        g.color = INK
        val draftTextY = compY + (compH - draftFm.height) / 2 + draftFm.ascent
        if (isRtl) {
            val dx = (compX + compW - 28 - draftW).coerceAtLeast(compX + 24)
            drawMixedString(g, draft, dx, draftTextY, draftFont)
            g.color = ACTION
            g.fillRect(dx - 4, compY + 20, 3, compH - 40)
        } else {
            val dx = compX + 28
            drawMixedString(g, draft, dx, draftTextY, draftFont)
            val caretX = (dx + draftW + 3).coerceAtMost(compX + compW - 24)
            g.color = ACTION
            g.fillRect(caretX, compY + 20, 3, compH - 40)
        }

        // Send circle button beside composer
        val sendX = compX + compW + 16
        val sendY = compY + 6
        g.color = ACTION
        g.fillOval(sendX, sendY, 66, 66)
        g.color = ON_ACTION
        drawSendUpArrowIcon(g, sendX + 33f, sendY + 33f)

        // Single unified LiveComposerLens strip (76px @ 2x = 38dp)
        val stripY = vpY + chatAreaH
        val stripH = 76
        drawUnifiedStrip(g, x, stripY, w, stripH, controller)

        // 4-row tactile Guava & Ink keycap deck (464px @ 2x)
        val deckY = stripY + stripH
        val deckH = vpY + vpH - deckY
        drawKeyDeck(
            g = g,
            x = x,
            y = deckY,
            w = w,
            h = deckH,
            controller = controller,
            longPressAnchorChar = longPressAnchorChar,
            longPressSelectedIdx = longPressSelectedIdx,
        )

        // Outer viewport border clipped cleanly
        g.color = SEPARATOR
        g.stroke = BasicStroke(2f)
        g.draw(frameShape)
    }

    private fun drawUnifiedStrip(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        controller: VipiKeyboardController,
    ) {
        val strip = controller.unifiedStripState
        val lang = controller.activeLanguageCode
        g.color = SURFACE
        g.fillRect(x, y, w, h)
        g.color = SEPARATOR
        g.fillRect(x, y, w, 2)
        g.fillRect(x, y + h - 2, w, 2)

        var cursorX = x + 18

        // Language mode pill
        val pillFont = scriptFont(lang, Font.BOLD, 21)
        val pillFm = g.getFontMetrics(pillFont)
        val pillText = strip.languagePillLabel
        val pillW = measureMixedWidth(g, pillText, pillFont) + 34
        val pillH = 48
        val pillY = y + (h - pillH) / 2
        val pillRect =
            RoundRectangle2D.Float(
                cursorX.toFloat(),
                pillY.toFloat(),
                pillW.toFloat(),
                pillH.toFloat(),
                22f,
                22f,
            )
        g.color = if (strip.isPracticeActive) PRACTICE_WASH else SUBDUED
        g.fill(pillRect)
        g.color = SEPARATOR
        g.stroke = BasicStroke(1.5f)
        g.draw(pillRect)
        g.color = if (strip.isPracticeActive) PRACTICE_INK else INK
        drawMixedString(
            g,
            pillText,
            cursorX + 17,
            pillY + (pillH - pillFm.height) / 2 + pillFm.ascent,
            pillFont,
        )
        cursorX += pillW + 12

        // Phonetic hint toggle pill ("ab") for non-Latin layouts
        if (strip.showPhoneticHintToggle) {
            val abW = 58
            val abRect =
                RoundRectangle2D.Float(
                    cursorX.toFloat(),
                    pillY.toFloat(),
                    abW.toFloat(),
                    pillH.toFloat(),
                    18f,
                    18f,
                )
            g.color = if (strip.phoneticHintsEnabled) SUBDUED else CANVAS
            g.fill(abRect)
            g.color = SEPARATOR
            g.draw(abRect)
            g.color = INK
            g.font = uiFont(Font.BOLD, 19)
            val abFm = g.fontMetrics
            g.drawString(
                "ab",
                cursorX + (abW - abFm.stringWidth("ab")) / 2,
                pillY + (pillH - abFm.height) / 2 + abFm.ascent,
            )
            cursorX += abW + 14
        }

        val contentW = (x + w - 18) - cursorX
        val activeLens = strip.lensPreview
        if (strip.mode == UnifiedStripMode.LIVE_LENS_PREVIEW && activeLens != null) {
            val lensRect =
                RoundRectangle2D.Float(
                    cursorX.toFloat(),
                    (y + 11).toFloat(),
                    contentW.toFloat(),
                    (h - 22).toFloat(),
                    20f,
                    20f,
                )
            g.color = PRACTICE_STRIP_WASH
            g.fill(lensRect)
            g.color = PRACTICE_INK
            g.font = uiFont(Font.PLAIN, 22)
            val lFm = g.fontMetrics
            val text = activeLens.displayText
            g.drawString(text, cursorX + 20, y + (h - lFm.height) / 2 + lFm.ascent)
        } else {
            val cands = strip.candidates.take(3)
            if (cands.isNotEmpty()) {
                val slotW = contentW / cands.size
                cands.forEachIndexed { idx, cand ->
                    val slotX = cursorX + idx * slotW
                    if (idx > 0) {
                        g.color = SEPARATOR
                        g.fillRect(slotX, y + 18, 2, h - 36)
                    }
                    g.font = scriptFont(lang, if (idx == 0) Font.BOLD else Font.PLAIN, 23)
                    val cFm = g.fontMetrics
                    g.color = if (idx == 0) INK else SECONDARY
                    val tx = slotX + (slotW - cFm.stringWidth(cand)) / 2
                    val ty = y + (h - cFm.height) / 2 + cFm.ascent
                    g.drawString(cand, tx, ty)
                }
            }
        }
    }

    private fun drawKeyDeck(
        g: Graphics2D,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        controller: VipiKeyboardController,
        longPressAnchorChar: String?,
        longPressSelectedIdx: Int,
    ) {
        val lang = controller.activeLanguageCode
        g.color = INCOMING_DECK
        g.fillRoundRect(x, y - 16, w, h + 16, 36, 36)
        g.fillRect(x, y, w, h - 24)

        val rows = controller.activeRows
        val vPad = 14f
        val rowGap = 14f
        val hPad = 14f
        val keyGap = 10f
        val usableH = (h - vPad * 2f - rowGap * (rows.size - 1)).coerceAtLeast(1f)
        val rowH = usableH / rows.size

        val rects =
            Wave1KeyboardEngine.layoutDeckRects(
                rows = rows,
                deckWidthPx = w.toFloat(),
                deckTopPx = y + vPad,
                rowHeightPx = rowH,
                rowGapPx = rowGap,
                horizontalPadPx = hPad,
                keyGapPx = keyGap,
            )

        val showHints = controller.phoneticHintsEnabled
        var anchorHit: Wave1KeyHitRect? = null

        for (raw in rects) {
            val rect =
                raw.copy(
                    left = raw.left + x,
                    right = raw.right + x,
                )
            val key = rect.key
            val isHeld = longPressAnchorChar != null && key.primary == longPressAnchorChar
            if (isHeld) anchorHit = rect

            // Tactile bottom lip
            val lipShape =
                RoundRectangle2D.Float(rect.left, rect.top + 3f, rect.width, rect.height, 18f, 18f)
            g.color = KEY_LIP
            g.fill(lipShape)

            val capShape =
                RoundRectangle2D.Float(rect.left, rect.top, rect.width, rect.height, 18f, 18f)
            g.color =
                when {
                    key.role == Wave1KeyRole.RETURN -> ACTION
                    isHeld -> PRACTICE_FILL
                    key.role == Wave1KeyRole.CHAR ||
                        key.role == Wave1KeyRole.SPACE ||
                        key.role == Wave1KeyRole.PUNCTUATION -> SURFACE
                    else -> SUBDUED
                }
            g.fill(capShape)

            val label = key.activeLabel(controller.shiftState)
            g.color =
                when {
                    key.role == Wave1KeyRole.RETURN -> ON_ACTION
                    isHeld -> PRACTICE_INK
                    else -> INK
                }
            when (key.role) {
                Wave1KeyRole.SHIFT -> drawShiftIcon(g, rect.centerX, rect.centerY)
                Wave1KeyRole.BACKSPACE -> drawBackspaceIcon(g, rect.centerX, rect.centerY)
                Wave1KeyRole.LAYER_EMOJI -> drawEmojiSmileIcon(g, rect.centerX, rect.centerY)
                else -> {
                    val keyFont =
                        when (key.role) {
                            Wave1KeyRole.CHAR -> scriptFont(lang, Font.PLAIN, 36)
                            Wave1KeyRole.SPACE,
                            Wave1KeyRole.RETURN -> scriptFont(lang, Font.BOLD, 24)
                            else -> uiFont(Font.BOLD, 23)
                        }
                    val fm = g.getFontMetrics(keyFont)
                    val yShift = if (showHints && !key.phoneticHint.isNullOrEmpty()) 6 else 0
                    val tw = measureMixedWidth(g, label, keyFont)
                    val tx = (rect.centerX - tw * 0.5f).toInt()
                    val ty =
                        (rect.top + (rect.height - fm.height) * 0.5f + fm.ascent + yShift).toInt()
                    drawMixedString(g, label, tx, ty, keyFont)
                }
            }

            val hint = key.phoneticHint
            if (showHints && !hint.isNullOrEmpty() && key.role == Wave1KeyRole.CHAR) {
                g.color = SECONDARY
                g.font = uiFont(Font.PLAIN, 17)
                val hFm = g.fontMetrics
                val hx = (rect.right - hFm.stringWidth(hint) - 8f).toInt()
                val hy = (rect.top + 20f).toInt()
                g.drawString(hint, hx, hy)
            }
        }

        if (anchorHit != null && anchorHit.key.longPressVariants.isNotEmpty()) {
            drawLongPressPopover(g, x, w, anchorHit, longPressSelectedIdx, lang)
        }
    }

    private fun drawLongPressPopover(
        g: Graphics2D,
        panelX: Int,
        panelW: Int,
        anchor: Wave1KeyHitRect,
        selectedIdx: Int,
        lang: String,
    ) {
        val variants = anchor.key.longPressVariants
        val cellW = 78f
        val cellH = 82f
        val stripW = variants.size * cellW + 12f
        val minLeft = panelX + 16f
        val maxLeft = panelX + panelW - stripW - 16f
        val left = (anchor.centerX - stripW * 0.5f).coerceIn(minLeft, maxLeft)
        val top = anchor.top - cellH - 14f

        val shadowRect = RoundRectangle2D.Float(left, top + 5f, stripW, cellH, 24f, 24f)
        g.color = POPUP_SHADOW
        g.fill(shadowRect)

        val popRect = RoundRectangle2D.Float(left, top, stripW, cellH, 24f, 24f)
        g.color = SURFACE
        g.fill(popRect)
        g.color = OUTLINE
        g.stroke = BasicStroke(2f)
        g.draw(popRect)

        g.font = scriptFont(lang, Font.BOLD, 34)
        val fm = g.fontMetrics
        variants.forEachIndexed { idx, v ->
            val cx = left + 6f + idx * cellW
            if (idx == selectedIdx) {
                val selRect =
                    RoundRectangle2D.Float(cx + 4f, top + 6f, cellW - 8f, cellH - 12f, 16f, 16f)
                g.color = ACTION
                g.fill(selRect)
                g.color = ON_ACTION
            } else {
                g.color = INK
            }
            val tx = (cx + (cellW - fm.stringWidth(v)) * 0.5f).toInt()
            val ty = (top + (cellH - fm.height) * 0.5f + fm.ascent).toInt()
            g.drawString(v, tx, ty)
        }
    }
}
