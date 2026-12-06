package dev.koshkavach.core

import dev.koshkavach.core.dsl.budgets
import dev.koshkavach.core.engine.CostWatchEngine
import dev.koshkavach.core.engine.Verdict
import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.memory.InMemoryAlertStore
import dev.koshkavach.core.memory.InMemoryAuditStore
import dev.koshkavach.core.memory.InMemoryBudgetRepository
import dev.koshkavach.core.memory.InMemoryDeadLetterStore
import dev.koshkavach.core.model.Alert
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.Severity
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.usd
import dev.koshkavach.core.port.AlertSink
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EngineTest {
    private val dec = YearMonth.of(2026, 12)
    private val delivered = mutableListOf<Alert>()
    private val repo = InMemoryBudgetRepository().apply {
        budgets {
            project("lab") { limit = 1000.usd }
            project("idle") { limit = 100.usd }
        }.forEach { save(it) }
    }
    private val store = InMemoryAlertStore()
    private val engine = CostWatchEngine(
        repo, store, { delivered += it },
        clock = Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC)
    )

    private fun spend(ledger: Ledger, project: String, day: Int, cost: Int) =
        ledger.add(UsageRecord(LocalDate.of(2026, 12, day), ProjectId(project), ServiceName("ec2"), cost.usd))

    @Test
    fun reportsEveryBudgetedProjectEvenWithoutUsage() {
        val result = engine.evaluate(Ledger().snapshot(), dec)
        assertEquals(listOf("idle", "lab"), result.reports.map { it.project.value })
        assertTrue(result.reports.all { it.verdict == Verdict.Healthy })
    }

    @Test
    fun spendingWithoutBudgetIsUnbudgeted() {
        val ledger = Ledger().also { spend(it, "ghost", 1, 5) }
        val report = engine.evaluate(ledger.snapshot(), dec).reports.first { it.project.value == "ghost" }
        assertEquals(Verdict.Unbudgeted, report.verdict)
    }

    @Test
    fun warnThenCriticalEscalatesOncePerLevel() {
        val ledger = Ledger()
        spend(ledger, "lab", 10, 850)
        val first = engine.dispatch(engine.evaluate(ledger.snapshot(), dec))
        assertEquals(listOf(Severity.WARN), first.map { it.key.severity })

        val repeated = engine.dispatch(engine.evaluate(ledger.snapshot(), dec))
        assertTrue(repeated.isEmpty())

        spend(ledger, "lab", 11, 300)
        val escalated = engine.dispatch(engine.evaluate(ledger.snapshot(), dec))
        assertEquals(listOf(Severity.CRITICAL), escalated.map { it.key.severity })
        assertEquals(2, delivered.size)
        assertEquals(2, store.recent(10).size)
    }

    @Test
    fun newMonthRaisesFreshAlerts() {
        val ledger = Ledger()
        spend(ledger, "lab", 10, 900)
        ledger.add(UsageRecord(LocalDate.of(2027, 1, 5), ProjectId("lab"), ServiceName("ec2"), 900.usd))
        engine.dispatch(engine.evaluate(ledger.snapshot(), dec))
        val january = engine.dispatch(engine.evaluate(ledger.snapshot(), YearMonth.of(2027, 1)))
        assertEquals(1, january.size)
    }

    @Test
    fun forecastProjectsSpendToMonthEnd() {
        val ledger = Ledger()
        spend(ledger, "lab", 10, 310)
        val report = engine.evaluate(ledger.snapshot(), dec).reports.first { it.project.value == "lab" }
        assertEquals(961.usd, report.forecast)
    }

    @Test
    fun alertMessageSurvivesPercentSignsInNames() {
        val repo2 = InMemoryBudgetRepository()
        repo2.save(budgets { project("100%-club") { limit = 10.usd } }.single())
        val sent = mutableListOf<Alert>()
        val engine2 = CostWatchEngine(repo2, InMemoryAlertStore(), { sent += it })
        val ledger = Ledger()
        spend(ledger, "100%-club", 2, 20)
        engine2.dispatch(engine2.evaluate(ledger.snapshot(), dec))
        assertEquals(1, sent.size)
        assertTrue(sent.single().message.contains("100%-club"))
    }

    @Test
    fun worstProjectsComeFirst() {
        val ledger = Ledger()
        spend(ledger, "lab", 3, 1500)
        spend(ledger, "idle", 3, 10)
        val ordered = engine.evaluate(ledger.snapshot(), dec).worstFirst()
        assertEquals("lab", ordered.first().project.value)
        assertIs<Verdict.Breach>(ordered.first().verdict)
    }

    @Test
    fun failedDeliveriesLandInDlqAndReplayCleanly() {
        var shouldFail = true
        val sent = mutableListOf<Alert>()
        val dlq = InMemoryDeadLetterStore()
        val audit = InMemoryAuditStore()
        val alertStore = InMemoryAlertStore()
        val sink = AlertSink { alert ->
            if (shouldFail) throw IllegalStateException("sns down")
            sent += alert
        }
        val dlqEngine = CostWatchEngine(repo, alertStore, sink, dlq, audit)
        val ledger = Ledger().also { spend(it, "lab", 5, 900) }

        val dispatched = dlqEngine.dispatch(dlqEngine.evaluate(ledger.snapshot(), dec))
        assertTrue(dispatched.isEmpty())
        assertEquals(1, dlq.all().size)
        assertEquals(1, dlq.all().single().attempts)
        assertTrue(alertStore.recent(10).isEmpty())

        shouldFail = false
        val replay = dlqEngine.replayDeadLetters("admin")
        assertEquals(1, replay.replayed)
        assertEquals(0, replay.failed)
        assertTrue(dlq.all().isEmpty())
        assertEquals(1, sent.size)
        assertEquals(1, alertStore.recent(10).size)
        assertEquals("ALERT_REPLAYED", audit.recent(10).first().action)
    }
}
