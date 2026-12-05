package co.fallsoft.vipi

import co.fallsoft.vipi.readings.ChineseReadings
import co.fallsoft.vipi.readings.FullReadingLimits
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseReadingsTest {
    private val reader by lazy {
        val path =
            listOf(
                    File("../../data/readings/chinese-ordinary.json"),
                    File("../data/readings/chinese-ordinary.json"),
                    File("data/readings/chinese-ordinary.json"),
                )
                .first { it.isFile }
        ChineseReadings(path.readBytes())
    }

    @Test
    fun markedContextualReadingsPreserveTonesPolyphonesAndProtectedSpans() {
        val cases =
            listOf(
                "音乐" to "yīnyuè",
                "音樂" to "yīnyuè",
                "银行" to "yínháng",
                "重庆" to "Chóngqìng",
                "银行行长" to "yínháng hángzhǎng",
                "重复" to "chóngfù",
                "睡觉" to "shuìjiào",
                "妈妈" to "māma",
                "孩子" to "háizi",
                "什么" to "shénme",
                "女儿" to "nǚ'ér",
                "绿色" to "lǜsè",
                "旅游" to "lǚyóu",
                "牛奶" to "niúnǎi",
                "音乐，银行！重庆？" to "yīnyuè，yínháng！Chóngqìng？",
                "José 银行 café" to "José yínháng café",
                "https://例子.cn/银行 音乐" to "https://例子.cn/银行 yīnyuè",
                "`银行` 音乐" to "`银行` yīnyuè",
                "了" to "liǎo",
                "々" to "tóng",
            )
        for ((source, expected) in cases) {
            val result = reader.resolve(source)
            assertEquals(source, expected, result.reading)
            assertEquals(source, result.pieces.joinToString("") { it.source })
            assertTrue(
                result.pieces
                    .filter { it.protected }
                    .all { it.source == it.reading && !it.converted }
            )
        }
    }

    @Test
    fun declinesUnresolvedScriptsAndEnforcesInputLimit() {
        assertNull(reader.resolve("音乐𠮷").reading)
        assertNull(reader.resolve("مرحبا").reading)
        assertTrue(
            runCatching { reader.resolve("银".repeat(FullReadingLimits.MAX_TEXT_UTF16 + 1)) }
                .exceptionOrNull() is IllegalArgumentException
        )
    }
}
