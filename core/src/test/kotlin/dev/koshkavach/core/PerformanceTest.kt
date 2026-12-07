package dev.koshkavach.core

import dev.koshkavach.core.ingest.UsageParser
import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.ledger.LedgerAccumulator
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import java.io.ByteArrayInputStream
import java.time.LocalDate
import kotlin.system.measureNanoTime
import kotlin.test.Test
import kotlin.test.assertEquals

/** Reproducible local workload; timings are observations rather than portable SLOs. */
class PerformanceTest {
    // traces: REQ-PERF-001
    @Test
    fun representativeWorkloads() {
        val ledger = Ledger()
        val batch = LedgerAccumulator()
        repeat(3_000) { p ->
            repeat(3) { s ->
                batch.add(LocalDate.of(2026, 12, 1), ProjectId("p$p"), ServiceName("s${(p + s) % 1_000}"), 1_000_000_000L)
            }
        }
        ledger.merge(batch)
        repeat(5) { ledger.snapshot() }
        val snapshots = List(7) {
            measureNanoTime { repeat(20) { assertEquals(9_000L, ledger.snapshot().recordCount) } } / 1_000_000.0
        }
        val csv = buildString {
            append("ts,project,service,cost_usd\n")
            repeat(100_000) { append("2026-12-01,p${it % 100},s${it % 10},1.25\n") }
        }.toByteArray()
        repeat(2) { UsageParser.ingestIntoLedger(ByteArrayInputStream(csv), Ledger()) }
        val imports = List(5) {
            measureNanoTime {
                val counts = UsageParser.ingestIntoLedger(ByteArrayInputStream(csv), Ledger())
                assertEquals(100_000L, counts.records)
                assertEquals(0L, counts.skipped)
            } / 1_000_000.0
        }
        println("PERF snapshots_20_ms=$snapshots csv_100k_ms=$imports")
    }
}
