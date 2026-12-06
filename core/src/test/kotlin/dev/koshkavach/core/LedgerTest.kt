package dev.koshkavach.core

import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.ledger.LedgerAccumulator
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.usd
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LedgerTest {
    private val a = ProjectId("a")
    private val b = ProjectId("b")
    private val ec2 = ServiceName("ec2")
    private val s3 = ServiceName("s3")
    private val dec = YearMonth.of(2026, 12)

    private fun rec(day: Int, p: ProjectId, s: ServiceName, cost: Int, month: Int = 12) =
        UsageRecord(LocalDate.of(2026, month, day), p, s, cost.usd)

    private fun filled() = Ledger().apply {
        addAll(
            listOf(
                rec(1, a, ec2, 10), rec(1, a, s3, 5), rec(2, a, ec2, 15),
                rec(2, b, ec2, 7), rec(1, a, ec2, 1, month = 11)
            )
        )
    }

    @Test
    fun totalsPerProjectForOneMonth() {
        val spend = filled().snapshot().spendByProject(dec)
        assertEquals(30.usd, spend.getValue(a))
        assertEquals(7.usd, spend.getValue(b))
    }

    @Test
    fun listsMonthsInOrder() {
        val ledger = filled()
        assertEquals(listOf(YearMonth.of(2026, 11), dec), ledger.months())
        assertEquals(listOf(YearMonth.of(2026, 11), dec), ledger.snapshot().months())
    }

    @Test
    fun breaksDownServicesBiggestFirst() {
        val shares = filled().snapshot().serviceBreakdown(a, dec)
        assertEquals(listOf(ec2, s3), shares.map { it.service })
        assertEquals(25.usd, shares.first().spend)
    }

    @Test
    fun buildsDailyTotals() {
        val daily = filled().snapshot().dailyTotals(a, dec)
        assertEquals(15.usd, daily.getValue(LocalDate.of(2026, 12, 1)))
        assertEquals(15.usd, daily.getValue(LocalDate.of(2026, 12, 2)))
    }

    @Test
    fun countsAndClears() {
        val ledger = filled()
        assertEquals(5L, ledger.recordCount)
        assertTrue(ledger.version > 0L)
        ledger.clear()
        assertEquals(0L, ledger.recordCount)
        assertEquals(emptyList(), ledger.months())
    }

    @Test
    fun mergesBatchAccumulatorCleanly() {
        val ledger = filled()
        val batch = LedgerAccumulator().apply {
            add(rec(3, a, s3, 20))
            add(rec(3, b, ec2, 3))
        }
        ledger.merge(batch)
        assertEquals(7L, ledger.recordCount)
        val spend = ledger.snapshot().spendByProject(dec)
        assertEquals(50.usd, spend.getValue(a))
        assertEquals(10.usd, spend.getValue(b))
    }

    @Test
    fun snapshotIsIsolatedFromLaterWrites() {
        val ledger = filled()
        val before = ledger.snapshot()
        ledger.add(rec(3, a, ec2, 100))
        assertEquals(30.usd, before.spendByProject(dec).getValue(a))
    }
}
