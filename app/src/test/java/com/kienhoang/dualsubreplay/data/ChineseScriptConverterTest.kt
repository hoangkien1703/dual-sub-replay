package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ChineseScriptConverterTest {
    @Test
    fun convertsBundledSimplifiedPhrasesAndTaiwanVariantsToTraditional() {
        assertEquals("頭髮", ChineseScriptConverter.toTraditionalTaiwan("头发"))
        assertEquals("以後", ChineseScriptConverter.toTraditionalTaiwan("以后"))
        assertEquals("乾杯", ChineseScriptConverter.toTraditionalTaiwan("干杯"))
        assertEquals("軟體", ChineseScriptConverter.toTraditionalTaiwan("软件"))
        assertEquals("資訊", ChineseScriptConverter.toTraditionalTaiwan("信息"))
        assertEquals("視訊", ChineseScriptConverter.toTraditionalTaiwan("视频"))
        assertEquals("Hello 123 繁體中文!", ChineseScriptConverter.toTraditionalTaiwan("Hello 123 繁体中文!"))
        assertEquals("", ChineseScriptConverter.toTraditionalTaiwan(""))
    }

    @Test
    fun reloadsCleanlyAfterBackgroundMemoryRelease() {
        assertEquals("歡迎回到頻道！", ChineseScriptConverter.toTraditionalTaiwan("欢迎回到频道！"))
        BackgroundMemory.releaseAll()
        assertEquals("歡迎回到頻道！", ChineseScriptConverter.toTraditionalTaiwan("欢迎回到频道！"))
    }

    @Test
    fun prefersLongestMatchOverSingleCharacterFallback() {
        val table =
            PhraseScriptTable.load(
                s2t = "发=發\n头发=頭髮\n软件=軟件\n".byteInputStream(),
                t2tw = "軟件=軟體\n".byteInputStream(),
            )
        assertEquals("我的頭髮和出發，軟體好用", table.convert("我的头发和出发，软件好用"))
    }
}
