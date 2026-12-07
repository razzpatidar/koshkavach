package dev.koshkavach.core.engine

import dev.koshkavach.core.ledger.LedgerSnapshot
import dev.koshkavach.core.memory.InMemoryAuditStore
import dev.koshkavach.core.memory.InMemoryDeadLetterStore
import dev.koshkavach.core.model.Alert
import dev.koshkavach.core.model.AlertKey
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.Severity
import dev.koshkavach.core.model.Usd
import dev.koshkavach.core.port.AlertSink
import dev.koshkavach.core.port.AlertStore
import dev.koshkavach.core.port.AuditStore
import dev.koshkavach.core.port.BudgetRepository
import dev.koshkavach.core.port.DeadLetterStore
import java.time.Clock
import java.time.YearMonth
import java.util.Collections
import java.util.Locale

data class ReplayResult(val replayed: Int, val failed: Int)

class CostWatchEngine(
    private val budgets: BudgetRepository,
    private val alerts: AlertStore,
    private val sink: AlertSink,
    private val dlq: DeadLetterStore = InMemoryDeadLetterStore(),
    private val audit: AuditStore = InMemoryAuditStore(),
    private val spikeRule: SpikeRule = SpikeRule(),
    private val clock: Clock = Clock.systemUTC()
) {

    fun evaluate(
        snapshot: LedgerSnapshot,
        month: YearMonth,
        budgetByProject: Map<ProjectId, Budget> = budgets.all().associateBy { it.project }
    ): EvaluationResult {
        val monthView = snapshot.monthView(month)
        val projects = (budgetByProject.keys + monthView.projects.keys).toSortedSet()

        val reports = Collections.unmodifiableList(projects.map { project ->
            val pm = monthView.projects[project]
            val spend = pm?.total ?: Usd.ZERO
            val budget = budgetByProject[project]
            val daily = pm?.daily
            val latestDay = if (daily == null || daily.isEmpty()) null else daily.lastKey()
            ProjectReport(
                project = project,
                spend = spend,
                budget = budget,
                verdict = judge(spend, budget),
                topServices = Collections.unmodifiableList(pm?.services?.take(4).orEmpty()),
                spikes = Collections.unmodifiableList(if (daily == null) emptyList() else spikeRule.detect(daily)),
                forecast = latestDay?.let { spend * (month.lengthOfMonth().toDouble() / it.dayOfMonth) },
                daysCovered = daily?.size ?: 0,
                daily = daily ?: emptyMap()
            )
        })
        return EvaluationResult(month, clock.instant(), reports, snapshot.recordCount)
    }

    fun dispatch(result: EvaluationResult, attemptedKeys: Set<AlertKey> = emptySet()): List<Alert> =
        result.reports
            .mapNotNull { report -> alertFor(result, report) }
            .filter { it.key !in attemptedKeys }
            .filter { deliverAlert(it, "evaluator", "ALERT_SENT", "ALERT_DLQ") }

    fun replayDeadLetters(actor: String = "admin"): ReplayResult {
        var replayed = 0
        var failed = 0
        for (entry in dlq.all()) {
            if (alerts.contains(entry.alert.key)) {
                dlq.remove(entry.alert.key)
            } else if (deliverAlert(entry.alert, actor, "ALERT_REPLAYED", "ALERT_REPLAY_FAILED")) {
                replayed++
            } else {
                failed++
            }
        }
        return ReplayResult(replayed, failed)
    }

    private fun deliverAlert(
        alert: Alert,
        actor: String,
        successAction: String,
        failureAction: String
    ): Boolean {
        if (alerts.contains(alert.key)) return false
        return try {
            sink.deliver(alert)
            if (!alerts.tryRecord(alert)) return false
            dlq.remove(alert.key)
            audit.record(successAction, actor, alert.message)
            true
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            dlq.enqueue(alert, reason)
            audit.record(failureAction, actor, "${alert.id}: $reason")
            false
        }
    }

    private fun alertFor(result: EvaluationResult, report: ProjectReport): Alert? {
        val budget = report.budget ?: return null
        val severity: Severity
        val message: String
        when (val verdict = report.verdict) {
            is Verdict.Warning -> {
                severity = Severity.WARN
                message = "${report.project} reached ${percent(verdict.percentUsed)} of its " +
                    "${budget.monthlyLimit} monthly budget (${report.spend} spent)"
            }
            is Verdict.Breach -> {
                severity = Severity.CRITICAL
                message = "${report.project} exceeded its ${budget.monthlyLimit} monthly budget by " +
                    "${verdict.overage} (${percent(verdict.percentUsed)} used)"
            }
            Verdict.Healthy, Verdict.Unbudgeted -> return null
        }
        return Alert(
            key = AlertKey(report.project, result.month, severity),
            message = message,
            spend = report.spend,
            limit = budget.monthlyLimit,
            raisedAt = clock.instant()
        )
    }

    private fun percent(value: Double): String = String.format(Locale.US, "%.1f%%", value)
}
