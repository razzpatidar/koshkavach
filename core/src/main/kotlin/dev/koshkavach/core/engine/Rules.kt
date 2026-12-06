package dev.koshkavach.core.engine

import dev.koshkavach.core.ledger.ServiceShare
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.Severity
import dev.koshkavach.core.model.Usd
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.SortedMap

sealed interface Verdict {
    val severity: Severity

    data object Unbudgeted : Verdict {
        override val severity: Severity = Severity.OK
    }

    data object Healthy : Verdict {
        override val severity: Severity = Severity.OK
    }

    data class Warning(val percentUsed: Double) : Verdict {
        override val severity: Severity = Severity.WARN
    }

    data class Breach(val percentUsed: Double, val overage: Usd) : Verdict {
        override val severity: Severity = Severity.CRITICAL
    }
}

fun judge(spend: Usd, budget: Budget?): Verdict {
    if (budget == null) return Verdict.Unbudgeted
    val percent = spend.percentOf(budget.monthlyLimit)
    return when {
        percent >= budget.thresholds.criticalPercent ->
            Verdict.Breach(percent, maxOf(Usd.ZERO, spend - budget.monthlyLimit))
        percent >= budget.thresholds.warnPercent -> Verdict.Warning(percent)
        else -> Verdict.Healthy
    }
}

data class SpikeRule(
    val window: Int = 7,
    val factor: Double = 2.5,
    val minHistoryDays: Int = 4
) {
    init {
        require(window >= 2) { "window must cover at least two days" }
        require(factor > 1.0) { "factor must be above 1" }
        require(minHistoryDays in 1..window) { "minHistoryDays must fit inside the window" }
    }
}

data class Spike(val day: LocalDate, val dayCost: Usd, val baseline: Usd, val ratio: Double)

fun SpikeRule.detect(daily: Map<LocalDate, Usd>): List<Spike> {
    if (daily.size <= minHistoryDays) return emptyList()
    val days = if (daily is SortedMap<LocalDate, Usd>) {
        daily.entries.toList()
    } else {
        daily.entries.sortedBy { it.key }
    }

    val spikes = mutableListOf<Spike>()
    var windowSumNanos = 0L
    for (i in days.indices) {
        if (i > window) {
            windowSumNanos -= days[i - window - 1].value.nanos
        }
        val historyCount = minOf(i, window)
        if (historyCount >= minHistoryDays) {
            val baselineNanos = windowSumNanos / historyCount
            if (baselineNanos > 0L) {
                val today = days[i]
                val ratio = today.value.nanos.toDouble() / baselineNanos.toDouble()
                if (ratio >= factor) {
                    spikes += Spike(today.key, today.value, Usd(baselineNanos), ratio)
                }
            }
        }
        windowSumNanos += days[i].value.nanos
    }
    return spikes
}

data class ProjectReport(
    val project: ProjectId,
    val spend: Usd,
    val budget: Budget?,
    val verdict: Verdict,
    val topServices: List<ServiceShare>,
    val spikes: List<Spike>,
    val forecast: Usd?,
    val daysCovered: Int,
    val daily: Map<LocalDate, Usd> = emptyMap()
) {
    val percentUsed: Double? get() = budget?.let { spend.percentOf(it.monthlyLimit) }
}

data class EvaluationResult(
    val month: YearMonth,
    val evaluatedAt: Instant,
    val reports: List<ProjectReport>,
    val recordCount: Long
) {
    fun worstFirst(): List<ProjectReport> = reports.sortedWith(
        compareByDescending<ProjectReport> { it.verdict.severity }
            .thenByDescending { it.percentUsed ?: -1.0 }
            .thenBy { it.project }
    )

    val totalSpend: Usd get() = reports.fold(Usd.ZERO) { acc, report -> acc + report.spend }
}
