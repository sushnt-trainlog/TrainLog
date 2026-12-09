package org.example

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// ---------------------------------------------------------------------------
// In-app feedback survey (the app asks after a user's 2nd finished workout).
// Answers are kept one row per account in survey_responses, forwarded to the
// owner like feedback, and downloadable as an Excel file from
// GET /admin/survey.xlsx?key=SURVEY_EXPORT_KEY.
// ---------------------------------------------------------------------------

/** What someone answered. Every field is optional: each question can be skipped. */
@Serializable
data class SurveyAnswers(
    val trainFrequency: String? = null,
    val trackedBefore: String? = null,
    val easeGettingStarted: Int? = null,
    val easeLogging: Int? = null,
    val easeFindingWorkouts: Int? = null,
    val easeLooks: Int? = null,
    val featuresUsed: List<String> = emptyList(),
    val recoveryMap: String? = null,
    val problems: List<String> = emptyList(),
    val problemDetails: String? = null,
    val recommend: Int? = null,
    val changeOrAdd: String? = null,
    val followUp: Boolean = false
)

/** POST /survey. [finished] is false when they closed it partway with "Send and close". */
@Serializable
data class SurveyRequest(
    val answers: SurveyAnswers,
    val finished: Boolean = true,
    val appVersion: String? = null,
    val device: String? = null
)

@Serializable
data class SurveyStatusResponse(val answered: Boolean)

internal val surveyJson = Json { ignoreUnknownKeys = true }

private fun String?.short(): String? = this?.trim()?.take(80)?.ifEmpty { null }
private fun String?.long(): String? = this?.trim()?.take(2000)?.ifEmpty { null }
private fun List<String>.chips(): List<String> = mapNotNull { it.short() }.distinct().take(20)

/** Trimmed and capped; null if a number is out of range. */
internal fun SurveyAnswers.cleaned(): SurveyAnswers? {
    val ratings = listOf(easeGettingStarted, easeLogging, easeFindingWorkouts, easeLooks)
    if (ratings.any { it != null && it !in 1..5 }) return null
    if (recommend != null && recommend !in 0..10) return null
    return copy(
        trainFrequency = trainFrequency.short(),
        trackedBefore = trackedBefore.short(),
        featuresUsed = featuresUsed.chips(),
        recoveryMap = recoveryMap.short(),
        problems = problems.chips(),
        problemDetails = problemDetails.long(),
        changeOrAdd = changeOrAdd.long()
    )
}

/** The message sent to the owner's Discord / Telegram / email for one response. */
internal fun surveySummary(a: SurveyAnswers, finished: Boolean): String = buildString {
    append(if (finished) "New TrainLog survey response" else "TrainLog survey (closed partway)")
    append("\n")
    fun line(label: String, value: Any?) {
        val text = when (value) {
            null -> return
            is List<*> -> if (value.isEmpty()) return else value.joinToString(", ")
            else -> value.toString()
        }
        append("\n$label: $text")
    }
    line("Trains", a.trainFrequency)
    line("Tracked before", a.trackedBefore)
    val ease = listOf("start" to a.easeGettingStarted, "logging" to a.easeLogging, "finding" to a.easeFindingWorkouts, "looks" to a.easeLooks)
        .filter { it.second != null }.joinToString(" · ") { "${it.first} ${it.second}/5" }
    if (ease.isNotEmpty()) line("Ease", ease)
    line("Uses", a.featuresUsed)
    line("Recovery map", a.recoveryMap)
    line("Problems", a.problems)
    line("What happened", a.problemDetails)
    line("Recommend", a.recommend?.let { "$it/10" })
    line("Change or add", a.changeOrAdd)
}

/** One response as a spreadsheet row. [email] only when they ticked follow-up. */
internal data class SurveyRow(
    val updatedAt: LocalDateTime,
    val finished: Boolean,
    val answers: SurveyAnswers,
    val email: String?,
    val appVersion: String?,
    val device: String?
)

private val surveyColumns: List<Pair<String, Int>> = listOf(
    "Submitted (UTC)" to 18, "Finished" to 10, "How often they train" to 18, "Tracked before" to 18,
    "Ease: getting started" to 10, "Ease: logging sets" to 10, "Ease: finding past workouts" to 10, "Ease: how it looks" to 10,
    "Features used" to 40, "Recovery map feels right" to 16, "Problems" to 30, "What happened" to 50,
    "Recommend (0-10)" to 10, "One thing to change or add" to 60, "Email (agreed to follow-up)" to 28,
    "App version" to 12, "Phone" to 28
)

private fun SurveyRow.cells(): List<Any?> = listOf(
    updatedAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
    if (finished) "Yes" else "Closed partway",
    answers.trainFrequency, answers.trackedBefore,
    answers.easeGettingStarted, answers.easeLogging, answers.easeFindingWorkouts, answers.easeLooks,
    answers.featuresUsed.joinToString(", ").ifEmpty { null },
    answers.recoveryMap,
    answers.problems.joinToString(", ").ifEmpty { null },
    answers.problemDetails, answers.recommend, answers.changeOrAdd,
    email, appVersion, device
)

private fun columnName(index: Int): String {
    var n = index + 1
    val sb = StringBuilder()
    while (n > 0) { val r = (n - 1) % 26; sb.insert(0, ('A' + r)); n = (n - 1) / 26 }
    return sb.toString()
}

/** XML-safe text: escapes markup and drops characters XML can't hold. */
private fun xml(text: String): String = buildString {
    for (c in text) {
        when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            c == '\t' || c == '\n' || c == '\r' -> append(c)
            c < ' ' || c == '￾' || c == '￿' -> Unit
            else -> append(c)
        }
    }
}

/**
 * A small .xlsx file (Office Open XML) with one sheet, "Responses": a bold,
 * frozen header row, then one row per response, newest first. Text is
 * written as plain strings, so nothing a user typed can run as a formula.
 */
internal fun buildSurveyXlsx(rows: List<SurveyRow>): ByteArray {
    val head = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"

    val sheet = StringBuilder()
    sheet.append(head).append("""<worksheet xmlns="$main">""")
    sheet.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
    sheet.append("<cols>")
    surveyColumns.forEachIndexed { i, (_, width) ->
        sheet.append("""<col min="${i + 1}" max="${i + 1}" width="$width" customWidth="1"/>""")
    }
    sheet.append("</cols><sheetData>")
    fun row(r: Int, values: List<Any?>, style: Int) {
        sheet.append("""<row r="$r">""")
        values.forEachIndexed { i, v ->
            val ref = columnName(i) + r
            when (v) {
                null -> Unit
                is Number -> sheet.append("""<c r="$ref" s="$style"><v>$v</v></c>""")
                else -> sheet.append("""<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">${xml(v.toString())}</t></is></c>""")
            }
        }
        sheet.append("</row>")
    }
    row(1, surveyColumns.map { it.first }, 1)
    rows.forEachIndexed { i, r -> row(i + 2, r.cells(), 2) }
    sheet.append("</sheetData></worksheet>")

    val files = linkedMapOf(
        "[Content_Types].xml" to head + """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            "</Types>",
        "_rels/.rels" to head + """<Relationships xmlns="$pkg">""" +
            """<Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
        "xl/workbook.xml" to head + """<workbook xmlns="$main" xmlns:r="$rel"><sheets><sheet name="Responses" sheetId="1" r:id="rId1"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to head + """<Relationships xmlns="$pkg">""" +
            """<Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="$rel/styles" Target="styles.xml"/></Relationships>""",
        "xl/styles.xml" to head + """<styleSheet xmlns="$main">""" +
            """<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>""" +
            """<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf></cellXfs>""" +
            """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""",
        "xl/worksheets/sheet1.xml" to sheet.toString()
    )
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        files.forEach { (name, content) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}
