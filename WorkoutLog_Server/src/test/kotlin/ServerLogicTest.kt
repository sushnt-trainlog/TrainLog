package org.example

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Checks for the rules that guard what users can send and how often.
 *  Run with `./gradlew test` - no database or Firebase needed. */
class ServerLogicTest {

    @Test
    fun `a normal set is valid`() {
        assertTrue(validSet(setNumber = 1, reps = 8, weightKg = 60.0, loggedAtSeconds = 120))
        assertTrue(validSet(setNumber = 3, reps = 12, weightKg = null, loggedAtSeconds = null))
    }

    @Test
    fun `impossible sets are refused`() {
        assertFalse(validSet(0, 8, 60.0, null), "set number starts at 1")
        assertFalse(validSet(1, -1, 60.0, null), "negative reps")
        assertFalse(validSet(1, 10_001, 60.0, null), "too many reps")
        assertFalse(validSet(1, 8, -5.0, null), "negative weight")
        assertFalse(validSet(1, 8, 2_500.0, null), "over 2000 kg")
        assertFalse(validSet(1, 8, Double.NaN, null), "NaN weight")
        assertFalse(validSet(1, 8, Double.POSITIVE_INFINITY, null), "infinite weight")
        assertFalse(validSet(1, 8, 60.0, 8 * 24 * 3600), "logged more than a week in")
    }

    @Test
    fun `text is trimmed and length-checked`() {
        assertEquals("Push day", cleanText("  Push day  ", 100))
        assertNull(cleanText("   ", 100))
        assertNull(cleanText("x".repeat(101), 100))
    }

    @Test
    fun `duplicate-key errors are told apart from other database errors`() {
        val duplicate = java.sql.SQLException("duplicate key", "23505")
        assertTrue(RuntimeException("wrapped", duplicate).isUniqueViolation())
        assertFalse(java.sql.SQLException("connection lost", "08006").isUniqueViolation())
        assertFalse(IllegalStateException("boom").isUniqueViolation())
    }

    @Test
    fun `rate limiter allows a minute's budget, then refuses, then resets`() {
        val uid = "test-${System.nanoTime()}"
        val start = 1_000_000_000L
        repeat(90) { assertTrue(allowRequest(uid, isWrite = true, nowMs = start)) }
        assertFalse(allowRequest(uid, isWrite = true, nowMs = start), "91st write in a minute")
        assertTrue(allowRequest(uid, isWrite = false, nowMs = start), "reads still allowed")
        assertTrue(allowRequest(uid, isWrite = true, nowMs = start + 60_000), "new minute")
    }

    @Test
    fun `survey answers out of range are refused`() {
        assertNull(SurveyAnswers(easeLogging = 6).cleaned())
        assertNull(SurveyAnswers(recommend = 11).cleaned())
        val ok = SurveyAnswers(trainFrequency = "  3 to 4 times a week ", changeOrAdd = "   ").cleaned()
        assertEquals("3 to 4 times a week", ok?.trainFrequency)
        assertNull(ok?.changeOrAdd)
    }

    @Test
    fun `survey spreadsheet is a valid xlsx with one row per response`() {
        val row = SurveyRow(
            updatedAt = java.time.LocalDateTime.of(2026, 12, 9, 20, 0),
            finished = true,
            answers = SurveyAnswers(recommend = 9, featuresUsed = listOf("Heatmap", "PRs"), changeOrAdd = "=1+1 <b>& rest timer"),
            email = null, appVersion = "1.0 (1)", device = "Pixel 7"
        )
        val bytes = buildSurveyXlsx(listOf(row, row.copy(finished = false)))
        val names = mutableListOf<String>()
        var sheet = ""
        java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                names += e.name
                val text = zip.readBytes().toString(Charsets.UTF_8)
                if (e.name == "xl/worksheets/sheet1.xml") sheet = text
            }
        }
        assertTrue("[Content_Types].xml" in names && "xl/workbook.xml" in names)
        assertEquals(3, Regex("<row ").findAll(sheet).count())
        assertTrue("=1+1 &lt;b&gt;&amp; rest timer" in sheet, "typed text stays plain text")
        assertTrue("Closed partway" in sheet)
    }
}
