package dev.koshkavach.core

import dev.koshkavach.core.demo.DemoStory
import dev.koshkavach.core.engine.CostWatchEngine
import dev.koshkavach.core.engine.Verdict
import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.memory.InMemoryAlertStore
import dev.koshkavach.core.memory.InMemoryBudgetRepository
import dev.koshkavach.core.model.Severity
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DemoStoryTest {
    private val month = YearMonth.of(2026, 12)
    private val repo = InMemoryBudgetRepository().apply { DemoStory.budgets.forEach { save(it) } }
    private val store = InMemoryAlertStore()
    private val engine = CostWatchEngine(repo, store, { })
    private val ledger = Ledger()

    private fun load(from: Int, to: Int) =
        ledger.addAll(DemoStory.usage(month, from, to, recordsPerDay = 2_000).asIterable())

    private fun verdictOf(name: String) =
        engine.evaluate(ledger.snapshot(), month).reports.first { it.project.value == name }.verdict

    @Test
    fun sameSeedProducesSameData() {
        val one = DemoStory.usage(month, 1, 2, recordsPerDay = 50).toList()
        val two = DemoStory.usage(month, 1, 2, recordsPerDay = 50).toList()
        assertEquals(one, two)
    }

    @Test
    fun splittingDaysGivesTheSameLedgerAsOneRun() {
        val whole = Ledger().also { it.addAll(DemoStory.usage(month, 1, 10, recordsPerDay = 200).asIterable()) }
        val parts = Ledger().also {
            it.addAll(DemoStory.usage(month, 1, 4, recordsPerDay = 200).asIterable())
            it.addAll(DemoStory.usage(month, 5, 10, recordsPerDay = 200).asIterable())
        }
        assertEquals(whole.snapshot().spendByProject(month), parts.snapshot().spendByProject(month))
    }

    @Test
    fun earlyMonthOnlyHackathonInfraWarns() {
        load(1, 22)
        assertIs<Verdict.Warning>(verdictOf("hackathon-infra"))
        assertEquals(Verdict.Healthy, verdictOf("ml-lab"))
        assertEquals(Verdict.Healthy, verdictOf("club-website"))
    }

    @Test
    fun fullMonthTellsTheWholeStory() {
        load(1, 22)
        engine.dispatch(engine.evaluate(ledger.snapshot(), month))
        load(23, 31)
        val result = engine.evaluate(ledger.snapshot(), month)
        val alerts = engine.dispatch(result)

        assertIs<Verdict.Breach>(verdictOf("hackathon-infra"))
        assertIs<Verdict.Warning>(verdictOf("ml-lab"))
        assertEquals(Verdict.Healthy, verdictOf("placement-portal"))
        assertEquals(Verdict.Healthy, verdictOf("dev-sandbox"))

        assertEquals(
            setOf("hackathon-infra" to Severity.CRITICAL, "ml-lab" to Severity.WARN),
            alerts.map { it.key.project.value to it.key.severity }.toSet()
        )

        val research = result.reports.first { it.project.value == DemoStory.SPIKE_PROJECT }
        assertTrue(research.spikes.isNotEmpty(), "spike expected for ${DemoStory.SPIKE_PROJECT}")
        assertEquals(DemoStory.SPIKE_FROM_DAY, research.spikes.first().day.dayOfMonth)
        assertTrue(result.reports.filter { it.project.value != DemoStory.SPIKE_PROJECT }.all { it.spikes.isEmpty() })
    }

    @Test
    fun rejectsBadRanges() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { DemoStory.usage(month, 5, 2).toList() }
        kotlin.test.assertFailsWith<IllegalArgumentException> { DemoStory.usage(month, 1, 32).toList() }
    }
}
