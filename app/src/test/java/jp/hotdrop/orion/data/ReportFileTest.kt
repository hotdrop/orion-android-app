package jp.hotdrop.orion.data

import jp.hotdrop.orion.model.reportTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReportFileTest {
    @Test
    fun removesBomAndPreservesMarkdownWhitespace() {
        val source = "# 週報\r\n本文  \r\n\r\n"
        val result = decodeReport("\uFEFF$source".byteInputStream())
        assertEquals(source, result)
        assertEquals("週報", reportTitle(result))
    }

    @Test
    fun rejectsBlankBinaryAndMalformedUtf8() {
        for (input in listOf("", "\uFEFF \n", "a\u0000b")) {
            assertThrows(InvalidReportFile::class.java) {
                decodeReport(input.byteInputStream())
            }
        }
        assertThrows(InvalidReportFile::class.java) {
            decodeReport(byteArrayOf(0x41, 0xC2.toByte()).inputStream())
        }
    }

    @Test
    fun rejectsOversizeInsteadOfTruncating() {
        val source = "a".repeat(256 * 1024)
        assertEquals(source, decodeReport(source.byteInputStream()))
        assertThrows(InvalidReportFile::class.java) {
            decodeReport((source + "b").byteInputStream())
        }
    }
}
