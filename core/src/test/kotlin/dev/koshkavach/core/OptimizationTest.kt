package dev.koshkavach.core

import dev.koshkavach.core.ingest.UsageParser
import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.ledger.LedgerAccumulator
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.Usd
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.*

class OptimizationTest {
    private val month = YearMonth.of(2026, 12)
    private val project = ProjectId("p")
    private fun record(m: YearMonth = month) = UsageRecord(m.atDay(1), project, ServiceName("s"), Usd(100))

    // traces: REQ-LEDGER-001
    @Test
    fun snapshotsAreCachedImmutableAndInvalidateOnlyChangedMonths() {
        val ledger = Ledger()
        ledger.add(record())
        ledger.add(record(month.minusMonths(1)))
        val first = ledger.snapshot()
        assertSame(first, ledger.snapshot())
        val pm = first.monthView(month).projects.getValue(project)
        assertFailsWith<UnsupportedOperationException> { pm.daily.clear() }
        assertFailsWith<UnsupportedOperationException> { (pm.services as MutableList).clear() }
        assertFailsWith<UnsupportedOperationException> { (first.monthView(month).projects as MutableMap).clear() }
        ledger.add(record())
        val second = ledger.snapshot()
        assertNotSame(first, second)
        assertSame(first.monthView(month.minusMonths(1)), second.monthView(month.minusMonths(1)))
        assertEquals(Usd(100), first.spendByProject(month).getValue(project))
        assertEquals(Usd(200), second.spendByProject(month).getValue(project))
        ledger.clear()
        assertEquals(0L, ledger.snapshot().recordCount)
        assertEquals(emptyList(), ledger.snapshot().months())
        ledger.add(record())
        assertEquals(Usd(100), ledger.snapshot().spendByProject(month).getValue(project))
    }

    // traces: REQ-LEDGER-001 REQ-LEDGER-002
    @Test
    fun concurrentReadersAndMergesObserveCompleteBatches() {
        val ledger = Ledger()
        val start = CountDownLatch(1)
        Executors.newFixedThreadPool(4).use { executor ->
            val tasks = (0..3).map { worker -> executor.submit {
                start.await()
                repeat(100) {
                    if (worker < 2) {
                        val batch = LedgerAccumulator()
                        repeat(10) { batch.add(record()) }
                        ledger.merge(batch)
                    } else {
                        val snapshot = ledger.snapshot()
                        val total = snapshot.spendByProject(month)[project]?.nanos ?: 0L
                        assertEquals(snapshot.recordCount * 100L, total)
                    }
                }
            } }
            start.countDown()
            tasks.forEach { it.get(10, TimeUnit.SECONDS) }
        }
        assertEquals(2_000L, ledger.recordCount)
    }

    // traces: REQ-LEDGER-002
    @Test
    fun sparseServicesRemapAcrossRandomizedBatches() {
        val ledger = Ledger()
        val expected = HashMap<Pair<ProjectId, ServiceName>, Long>()
        val random = Random(5317)
        repeat(20) {
            val batch = LedgerAccumulator()
            repeat(200) {
                val p = ProjectId("p${random.nextInt(100)}")
                val s = ServiceName("s${random.nextInt(2_000)}")
                val nanos = random.nextLong(0, 10_000)
                batch.add(month.atDay(1), p, s, nanos)
                expected.merge(p to s, nanos, Long::plus)
            }
            ledger.merge(batch)
        }
        for ((p, services) in expected.entries.groupBy { it.key.first }) {
            val actual = ledger.snapshot().serviceBreakdown(p, month).associate { it.service to it.spend.nanos }
            assertEquals(services.filter { it.value != 0L }.associate { it.key.second to it.value }, actual)
        }
        assertEquals(expected.values.sum(), ledger.snapshot().spendByProject(month).values.sumOf { it.nanos })
    }

    // traces: REQ-INGEST-001
    @Test
    fun malformedCsvRecoveryDoesNotDoubleCountTentativeRows() {
        val payload = "ts,project,service,cost_usd\n2026-12-01,p,s,1\n2026-12-01,\"unclosed,s,9\n2026-12-02,p,s,2\n".toByteArray()
        for (chunkSize in listOf(1, 2, 3, 25_000)) {
            val ledger = Ledger()
            val result = UsageParser.ingestIntoLedger(ByteArrayInputStream(payload), ledger, chunkSize)
            assertEquals(2L, result.records)
            assertEquals(1L, result.skipped)
            assertEquals(3_000_000_000L, ledger.snapshot().spendByProject(month).getValue(project).nanos)
        }
    }

    // traces: REQ-INGEST-001
    @Test
    fun chunkingAndParallelismPreserveGeneratedCsvResults() {
        val csv = buildString {
            append("ts,project,service,cost_usd\n")
            repeat(400) { i ->
                if (i % 13 == 0) append("broken\n")
                else append("2026-12-01,\"p,${i % 7}\",s${i % 9},${i % 4}.25\n")
            }
        }.toByteArray()
        val reference = Ledger()
        val expected = UsageParser.ingestIntoLedger(ByteArrayInputStream(csv), reference, 1)
        Executors.newFixedThreadPool(3).use { executor ->
            for (size in listOf(2, 7, 100, 25_000)) {
                val ledger = Ledger()
                assertEquals(expected, UsageParser.ingestIntoLedger(ByteArrayInputStream(csv), ledger, size, executor))
                assertEquals(reference.snapshot().spendByProject(month), ledger.snapshot().spendByProject(month))
            }
        }
        assertFailsWith<IllegalArgumentException> {
            UsageParser.ingestIntoLedger(ByteArrayInputStream(csv), Ledger(), 0)
        }
    }
    // traces: REQ-INGEST-001
    @Test
    fun interruptedOrRejectedParsingCannotMergeAfterReturn() {
        val payload = "2026-12-01,p,s,1\n".repeat(20).toByteArray()
        val ledger = Ledger()
        assertFailsWith<java.util.concurrent.RejectedExecutionException> {
            UsageParser.ingestIntoLedger(ByteArrayInputStream(payload), ledger, 1,
                java.util.concurrent.Executor { throw java.util.concurrent.RejectedExecutionException("closed") })
        }
        val queued = java.util.concurrent.LinkedBlockingQueue<Runnable>()
        val finished = CountDownLatch(1)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val thread = Thread {
            try {
                UsageParser.ingestIntoLedger(ByteArrayInputStream(payload), ledger, 1,
                    java.util.concurrent.Executor { queued.add(it) })
            } catch (e: Throwable) {
                failure.set(e)
            } finally {
                finished.countDown()
            }
        }
        thread.start()
        assertNotNull(queued.poll(5, TimeUnit.SECONDS))
        thread.interrupt()
        assertTrue(finished.await(5, TimeUnit.SECONDS))
        assertIs<InterruptedException>(failure.get())
        queued.forEach { it.run() }
        assertEquals(0L, ledger.recordCount)
    }

}
