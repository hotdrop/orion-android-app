package jp.hotdrop.orion.ui.incoming

import jp.hotdrop.orion.ui.incoming.report.inlineText
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportInlineTest {
    @Test
    fun formatsTextWithoutLoadingImagesOrActivatingUnsafeLinks() {
        val source = "**見出し** *引用* `val x` [記事](https://example.com) ![図](https://example.com/a) [不正](file:///x)"
        val text = inlineText(source) { error("表示だけでリンクを開かない") }
        assertEquals("見出し 引用 val x 記事 図 [不正](file:///x)", text.text)
        assertEquals(1, text.getLinkAnnotations(0, text.length).size)
    }
}
