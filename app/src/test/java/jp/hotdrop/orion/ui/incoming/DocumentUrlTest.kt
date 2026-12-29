package jp.hotdrop.orion.ui.incoming

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentUrlTest {
    @Test
    fun acceptsDriveAndDocsLinks() {
        assertTrue(isAllowedDocumentUrl("https://docs.google.com/document/d/123/edit?usp=sharing#heading"))
        assertTrue(isAllowedDocumentUrl("https://drive.google.com/file/d/123/view"))
        assertTrue(isAllowedDocumentUrl("https://drive.google.com/open?id=123"))
    }

    @Test
    fun rejectsMalformedOrUntrustedLinks() {
        listOf(
            "",
            "https://drive.google.com/%",
            "http://drive.google.com/open",
            "intent://docs.google.com/document",
            "content://drive.google.com/file",
            "https://docs.google.com.example.org/",
            "https://drive.google.com@example.org/",
            "https://example.org@drive.google.com/",
            "https://docs.google.com:8080/",
            "https://docs.google.com%2F.example.org/",
        ).forEach { url ->
            assertFalse(url, isAllowedDocumentUrl(url))
        }
    }
}
