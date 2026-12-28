package dz.hrez.app

import dz.hrez.app.ui.ReportEvidence
import dz.hrez.app.ui.buildDeclarationHtml
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeclarationReportTest {
    @Test fun escapesTextAndOmitsBlankRows() {
        val html = buildDeclarationHtml(
            rtl = true,
            title = "Report <X>",
            rows = listOf("Owner" to "<b>Ali</b>", "Empty" to "   "),
            body = "Statement",
            signedLine = "2026-12-25",
            signatureLabel = "Sig",
            note = "Note",
        )
        assertTrue(html.contains("""dir="rtl""""))
        assertTrue(html.contains("Report &lt;X&gt;"))
        assertTrue(html.contains("&lt;b&gt;Ali&lt;/b&gt;"))
        assertFalse(html.contains("Empty"))
        assertFalse(html.contains("<div class=\"ev\">"))
    }

    @Test fun embedsOnlySafeImageAndMapUrls() {
        val html = buildDeclarationHtml(
            rtl = false,
            title = "Report",
            rows = listOf("Owner" to "Ali"),
            body = "Statement",
            signedLine = "2026-12-25",
            signatureLabel = "Sig",
            note = "Note",
            evidenceTitle = "Attached evidence",
            evidence = listOf(
                ReportEvidence("Front camera", "2026-12-25 10:00", "36.75, 3.05", "https://maps.google.com/?q=36.75,3.05", "data:image/jpeg;base64,/9j/AA=="),
                ReportEvidence("Bad", "2026-12-25 10:01", "", "javascript:alert(1)", "javascript:alert(2)"),
            ),
        )
        assertTrue(html.contains("Attached evidence"))
        assertTrue(html.contains("data:image/jpeg;base64,/9j/AA=="))
        assertTrue(html.contains("https://maps.google.com/?q=36.75,3.05"))
        assertFalse(html.contains("javascript:"))
    }
}
