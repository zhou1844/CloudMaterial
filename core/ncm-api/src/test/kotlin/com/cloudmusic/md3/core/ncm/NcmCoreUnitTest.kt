package com.cloudmusic.md3.core.ncm

import com.cloudmusic.md3.core.ncm.api.LyricParser
import com.cloudmusic.md3.core.ncm.crypto.NcmCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NcmCoreUnitTest {

    @Test
    fun eapiEncryptProducesValidUpperHex() {
        val hex = NcmCrypto.encryptEapi("/api/test/path", """{"id":123}""")
        assertTrue(hex.isNotEmpty())
        assertTrue(hex.length % 32 == 0) // AES-128 block = 16 bytes = 32 hex chars
        assertTrue(hex.all { it in '0'..'9' || it in 'A'..'F' })
    }

    @Test
    fun lyricParserMergesTimestampsAndTranslations() {
        val lrc = """
            [00:01.20]Hello world
            [00:05.500]Second line
        """.trimIndent()
        val trans = """
            [00:01.20]你好世界
            [00:05.55]第二行
        """.trimIndent()

        val doc = LyricParser.parse(trackId = 1L, lrcRaw = lrc, translatedRaw = trans)
        assertEquals(2, doc.lines.size)
        assertTrue(doc.hasTranslation)
        assertEquals(1200L, doc.lines[0].timeMs)
        assertEquals("你好世界", doc.lines[0].translatedText)
        assertEquals(5500L, doc.lines[1].timeMs)
        assertEquals("第二行", doc.lines[1].translatedText)
        assertEquals(0, doc.activeIndexAt(3000L))
        assertEquals(1, doc.activeIndexAt(6000L))
    }
}
