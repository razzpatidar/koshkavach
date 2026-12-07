package dev.koshkavach.app

import dev.koshkavach.core.model.*
import java.time.YearMonth
import kotlin.test.*

class CheckServiceTest {
    private val month = YearMonth.of(2026, 12)
    private val project = ProjectId("p")
    private fun add(store: CostWatchStore, m: YearMonth = month) =
        store.ledger.add(UsageRecord(m.atDay(1), project, ServiceName("s"), 100.usd))

    // traces: REQ-EVAL-001
    @Test
    fun reuseUnchangedMonthsButInvalidateBudgetsAndReset() {
        val store = CostWatchStore()
        val checks = CheckService(store, 15)
        add(store)
        add(store, month.minusMonths(1))
        checks.runCheck()
        val old = assertNotNull(checks.resultFor(month.minusMonths(1)))
        val version = checks.reportVersion
        checks.runCheck()
        assertEquals(version, checks.reportVersion)
        assertSame(old.reports, checks.resultFor(month.minusMonths(1))?.reports)
        add(store)
        checks.runCheck()
        assertSame(old.reports, checks.resultFor(month.minusMonths(1))?.reports)
        assertEquals(3L, checks.resultFor(month.minusMonths(1))?.recordCount)
        store.budgets.save(Budget(project, 150.usd))
        checks.runCheck()
        assertNotSame(old.reports, checks.resultFor(month.minusMonths(1))?.reports)
        assertEquals(150.usd, checks.latest?.reports?.single()?.budget?.monthlyLimit)
        store.ledger.clear()
        checks.clear()
        checks.runCheck()
        assertEquals(0.usd, checks.latest?.reports?.single()?.spend)
    }

    // traces: REQ-EVAL-001 REQ-ALERT-001
    @Test
    fun retryFailedDeliveryWithoutReevaluatingUnchangedReports() {
        val store = CostWatchStore()
        val checks = CheckService(store, 15)
        store.budgets.save(Budget(project, 50.usd))
        store.simulateFailure = true
        add(store)
        checks.runCheck()
        assertEquals(1, store.dlq.all().single().attempts)
        val reports = checks.latest?.reports
        val version = checks.reportVersion
        checks.runCheck()
        assertSame(reports, checks.latest?.reports)
        assertEquals(2, store.dlq.all().single().attempts)
        assertEquals(version, checks.reportVersion)
        add(store)
        checks.runCheck()
        assertEquals(3, store.dlq.all().single().attempts)
        store.simulateFailure = false
        checks.runCheck()
        assertTrue(store.dlq.isEmpty())
        assertEquals(1, store.alerts.recent(20).size)
        checks.runCheck()
        assertEquals(1, store.alerts.recent(20).size)
    }
    // traces: REQ-EVAL-001
    @Test
    fun capturedEvaluationAndRevisionStayTogetherAcrossConcurrentPublication() {
        val store = CostWatchStore()
        val checks = CheckService(store, 15)
        add(store)
        checks.runCheck()
        val captured = checks.snapshot()
        val barrier = java.util.concurrent.CyclicBarrier(2)
        java.util.concurrent.Executors.newSingleThreadExecutor().use { executor ->
            val writer = executor.submit {
                barrier.await(5, java.util.concurrent.TimeUnit.SECONDS)
                add(store)
                checks.runCheck()
            }
            barrier.await(5, java.util.concurrent.TimeUnit.SECONDS)
            writer.get(5, java.util.concurrent.TimeUnit.SECONDS)
        }
        assertFailsWith<UnsupportedOperationException> { (captured.latest?.reports as MutableList).clear() }
        val current = checks.snapshot()
        assertEquals(captured.reportVersion + 1, current.reportVersion)
        assertEquals(100.usd, captured.latest?.reports?.single()?.spend)
        assertEquals(200.usd, current.latest?.reports?.single()?.spend)
        assertSame(captured.latest, captured.resultFor(month))
    }

    // traces: REQ-AWS-002 REQ-EVAL-001
    @Test
    fun scheduledCheckRepairsBudgetChangeAfterAuditFailure() {
        val budgets = dev.koshkavach.core.memory.InMemoryBudgetRepository()
        val audit = dev.koshkavach.core.memory.InMemoryAuditStore()
        var unavailable = false
        val failingAudit = object : dev.koshkavach.core.port.AuditStore by audit {
            override fun record(action: String, actor: String, detail: String): AuditEvent {
                check(!unavailable) { "temporary audit outage" }
                return audit.record(action, actor, detail)
            }
        }
        val stores = dev.koshkavach.app.aws.BackendStores.memory().copy(budgets = budgets, audit = failingAudit)
        val store = CostWatchStore(stores)
        val checks = CheckService(store, 15)
        val ingest = IngestService(store, checks)
        val resource = CostWatchResource(store, checks, ingest, java.util.Optional.empty())
        val security = object : jakarta.ws.rs.core.SecurityContext {
            override fun getUserPrincipal(): java.security.Principal = java.security.Principal { "admin" }
            override fun isUserInRole(role: String) = role == "ADMIN"
            override fun isSecure() = true
            override fun getAuthenticationScheme() = "Bearer"
        }
        try {
            budgets.save(Budget(project, 200.usd))
            add(store)
            checks.runCheck()
            unavailable = true
            assertFailsWith<IllegalStateException> { resource.saveBudget("p", BudgetBody(50.0), security) }
            assertEquals(50.usd, budgets.find(project)?.monthlyLimit)
            assertEquals(200.usd, checks.latest?.reports?.single()?.budget?.monthlyLimit)
            unavailable = false
            checks.scheduledCheck()
            assertEquals(50.usd, checks.latest?.reports?.single()?.budget?.monthlyLimit)
            assertEquals(Severity.CRITICAL, checks.latest?.reports?.single()?.verdict?.severity)
        } finally {
            ingest.shutdown()
        }
    }

}
