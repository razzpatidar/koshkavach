package dev.koshkavach.app

import dev.koshkavach.core.ingest.UsageParser
import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.usd
import java.io.ByteArrayInputStream
import java.time.YearMonth
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals

class FlowsTest {

    @Test
    fun streamIngestHandlesJsonlInParallelChunksAndCountsSkips() {
        val payload = """
            {"ts":"2026-12-03T10:00:00Z","project":"a","service":"s","cost_usd":1.5}
            garbage
            {"ts":"2026-12-04T10:00:00Z","project":"b","service":"s","cost_usd":2}
            {"ts":"2026-12-04T11:00:00Z","project":"a","service":"s","cost_usd":0.5}

        """.trimIndent().toByteArray(Charsets.UTF_8)

        val ledger = Ledger()
        val executor = Executors.newVirtualThreadPerTaskExecutor()
        try {
            val counts = UsageParser.ingestIntoLedger(ByteArrayInputStream(payload), ledger, chunkSize = 2, executor = executor)
            assertEquals(3L, counts.records)
            assertEquals(1L, counts.skipped)
            assertEquals(3L, ledger.recordCount)

            val spend = ledger.snapshot().spendByProject(YearMonth.of(2026, 12))
            assertEquals(2.0.usd, spend.getValue(ProjectId("a")))
            assertEquals(2.0.usd, spend.getValue(ProjectId("b")))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun streamIngestHandlesCsvWithHeaderAndCountsSkips() {
        val payload = """
            ts,project,service,region,cost_usd
            2026-12-03T10:00:00Z,ml-lab,AmazonEC2,ap-south-1,4.25
            bad,row
            2026-12-04T10:00:00Z,ml-lab,AmazonS3,ap-south-1,0.75
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val ledger = Ledger()
        val counts = UsageParser.ingestIntoLedger(ByteArrayInputStream(payload), ledger, chunkSize = 1)

        assertEquals(2L, counts.records)
        assertEquals(1L, counts.skipped)
        assertEquals(5.0.usd, ledger.snapshot().spendByProject(YearMonth.of(2026, 12)).getValue(ProjectId("ml-lab")))
    }
}
