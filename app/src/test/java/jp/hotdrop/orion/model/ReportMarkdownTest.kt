package jp.hotdrop.orion.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportMarkdownTest {
    @Test
    fun skipsFencedHeadingsAndKeepsOriginalCode() {
        val source = "intro\r\n````kt\r\n# sample\r\n```\r\n````\r\n# 本文\r\n# 次"
        assertEquals("本文", reportTitle(source))
        assertEquals(ReportBlock.Code("# sample\n```"), parseReport(source)[1])
        assertEquals("最初", reportTitle("\n 最初 \n~~~\n# ignored"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankInputIsRejected() {
        reportTitle("  \n\t")
    }

    @Test
    fun tableDoesNotConsumeFollowingParagraph() {
        val blocks = parseReport("| 項目 | 値 |\n| :--- | ---: |\n| A | 1 |\n本文")
        assertEquals(listOf("A", "1"), (blocks.first() as ReportBlock.Table).rows[1])
        assertEquals(ReportBlock.Line("本文"), blocks.last())
    }

    @Test
    fun onlyHttpsWithHostIsActionable() {
        assertTrue(isReportLink("https://example.com/記事?q=1"))
        listOf("http://example.com", "file:///tmp", "intent://app", "javascript:alert(1)", "https:///a", "https://a@b").forEach {
            assertFalse(isReportLink(it))
        }
    }
}
