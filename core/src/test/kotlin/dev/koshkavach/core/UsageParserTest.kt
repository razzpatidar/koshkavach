package dev.koshkavach.core

import dev.koshkavach.core.ingest.CsvColumnLayout
import dev.koshkavach.core.ingest.UsageInterner
import dev.koshkavach.core.ingest.UsageParser
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.usd
import java.io.ByteArrayInputStream
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class UsageParserTest {

    @Test
    fun parsesJsonLineAndScientificNotation() {
        val line = """{"ts":"2026-12-03T10:15:00Z","project":"ml-lab","service":"AmazonEC2","region":"ap-south-1","usage_qty":0.0286,"unit":"Hrs","cost_usd":0.00285755}"""
        val record = assertNotNull(UsageParser.parseJsonLine(line))
        assertEquals(LocalDate.of(2026, 12, 3), record.day)
        assertEquals("ml-lab", record.project.value)
        assertEquals("AmazonEC2", record.service.value)
        assertEquals(2_857_550L, record.cost.nanos)

        val sci = """{"ts":"2026-12-03T00:00:00Z","project":"p","service":"s","cost_usd":1e-05}"""
        assertEquals(10_000L, assertNotNull(UsageParser.parseJsonLine(sci)).cost.nanos)
    }

    @Test
    fun parsesCsvWithHeadersAndQuotedFields() {
        val layout = assertNotNull(CsvColumnLayout.fromHeader("region,cost_usd,service,project,ts"))
        val line = "ap-south-1, 0.5 , AmazonEC2 , ml-lab , 2026-12-03T10:15:00Z"
        val record = assertNotNull(UsageParser.parseCsvLine(line, layout))
        assertEquals(LocalDate.of(2026, 12, 3), record.day)
        assertEquals("ml-lab", record.project.value)
        assertEquals("AmazonEC2", record.service.value)
        assertEquals(0.5.usd, record.cost)

        val quoted = "2026-12-03T10:00:00Z,\"team, \"\"alpha\"\"\",AmazonS3,1.25"
        val quotedRecord = assertNotNull(UsageParser.parseCsvLine(quoted))
        assertEquals("team, \"alpha\"", quotedRecord.project.value)
    }

    @Test
    fun internerReusesIdsAndDates() {
        val interner = UsageInterner()
        val a = assertNotNull(UsageParser.parseJsonLine("""{"ts":"2026-12-03T00:00:00Z","project":"ml-lab","service":"AmazonEC2","cost_usd":1}""", interner))
        val b = assertNotNull(UsageParser.parseJsonLine("""{"ts":"2026-12-03T01:00:00Z","project":"ml-lab","service":"AmazonEC2","cost_usd":2}""", interner))
        assertSame(a.project.value, b.project.value)
        assertSame(a.service.value, b.service.value)
        assertSame(a.day, b.day)
    }

    @Test
    fun rejectsInvalidJsonAndCsvRows() {
        assertNull(UsageParser.parseJsonLine(""))
        assertNull(UsageParser.parseJsonLine("not json"))
        assertNull(UsageParser.parseJsonLine("""{"ts":"bad","project":"p","service":"s","cost_usd":1}"""))
        assertNull(UsageParser.parseJsonLine("""{"ts":"2026-12-03T00:00:00Z","project":"","service":"s","cost_usd":1}"""))
        assertNull(UsageParser.parseJsonLine("""{"ts":"2026-12-03T00:00:00Z","project":"p","service":"s","cost_usd":-4}"""))
        assertNull(UsageParser.parseJsonLine("""{"ts":"2026-02-30T00:00:00Z","project":"p","service":"s","cost_usd":1}"""))

        assertNull(UsageParser.parseCsvLine("2026-12-03,p,s"))
        assertNull(UsageParser.parseCsvLine("bad-date,p,s,1.0"))
        assertNull(UsageParser.parseCsvLine("2026-12-03,,s,1.0"))
        assertNull(UsageParser.parseCsvLine("2026-12-03,p,s,-2.0"))
        assertNull(UsageParser.parseCsvLine("""2026-12-03,"unclosed,s,1.0"""))
    }

    @Test
    fun ingestStreamAutoDetectsCsvHeaderAndCountsSkips() {
        val csv = """
            ts,project,service,cost_usd
            2026-12-01T00:00:00Z,ml-lab,AmazonEC2,10.0
            broken
            2026-12-02T00:00:00Z,ml-lab,AmazonS3,5.0
        """.trimIndent().toByteArray()

        val records = mutableListOf<UsageRecord>()
        var skipped = 0
        UsageParser.ingestStream(ByteArrayInputStream(csv), { records += it }, { skipped++ })
        assertEquals(2, records.size)
        assertEquals(1, skipped)
    }
}
