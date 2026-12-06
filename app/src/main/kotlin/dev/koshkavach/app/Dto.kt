package dev.koshkavach.app

import dev.koshkavach.core.engine.ProjectReport
import dev.koshkavach.core.engine.ReplayResult
import dev.koshkavach.core.engine.Verdict
import dev.koshkavach.core.model.Alert
import dev.koshkavach.core.model.AuditEvent
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.DeadLetterAlert
import dev.koshkavach.core.model.Usd
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

@Serializable
data class ServiceShareDto(val service: String, val spend: Double, val sharePercent: Double)

@Serializable
data class SpikeDto(val day: String, val cost: Double, val baseline: Double, val ratio: Double)

@Serializable
data class DailyPointDto(val day: String, val cost: Double)

@Serializable
data class ProjectDto(
    val project: String,
    val spend: Double,
    val limit: Double?,
    val percentUsed: Double?,
    val warnPercent: Int?,
    val criticalPercent: Int?,
    val severity: String,
    val overage: Double,
    val forecast: Double?,
    val daysCovered: Int,
    val topServices: List<ServiceShareDto>,
    val spikes: List<SpikeDto>,
    val daily: List<DailyPointDto>
)

@Serializable
data class AlertDto(
    val id: String,
    val project: String,
    val month: String,
    val severity: String,
    val message: String,
    val spend: Double,
    val limit: Double,
    val raisedAt: String
)

@Serializable
data class DeadLetterDto(
    val id: String,
    val project: String,
    val month: String,
    val severity: String,
    val message: String,
    val reason: String,
    val attempts: Int,
    val lastFailedAt: String
)

@Serializable
data class AuditDto(
    val id: Long,
    val action: String,
    val actor: String,
    val detail: String,
    val at: String
)

@Serializable
data class IngestDto(
    val running: Boolean,
    val label: String?,
    val records: Long,
    val skipped: Long,
    val error: String?,
    val startedAt: String?,
    val finishedAt: String?
)

@Serializable
data class TotalsDto(
    val spend: Double,
    val budget: Double,
    val projects: Int,
    val warning: Int,
    val critical: Int,
    val spikes: Int
)

@Serializable
data class StateDto(
    val month: String?,
    val months: List<String>,
    val evaluatedAt: String?,
    val ledgerRecords: Long,
    val nextCheckInSeconds: Long,
    val simulateDeliveryFailure: Boolean,
    val liveSimulation: Boolean,
    val totals: TotalsDto,
    val projects: List<ProjectDto>,
    val alerts: List<AlertDto>,
    val dlq: List<DeadLetterDto>,
    val audit: List<AuditDto>,
    val ingest: IngestDto,
    val reportVersion: Long = 0L,
    val stateVersion: Long = 0L,
    val mutationVersion: Long = 0L
)

@Serializable
data class BudgetDto(
    val project: String,
    val limit: Double,
    val warnPercent: Int = 80,
    val criticalPercent: Int = 100
)

@Serializable
data class BudgetBody(val limit: Double, val warnPercent: Int = 80, val criticalPercent: Int = 100)

@Serializable
data class DemoRequest(
    val fromDay: Int = 1,
    val toDay: Int = 22,
    val reset: Boolean = true,
    val recordsPerDay: Int = 10_000,
    val month: String? = null,
    val live: Boolean = false
)

@Serializable
data class FileIngestRequest(val path: String, val reset: Boolean = false)

@Serializable
data class SimulateFailureRequest(val fail: Boolean)

@Serializable
data class ToggleRequest(val enabled: Boolean)

@Serializable
data class ReplayDto(val replayed: Int, val failed: Int, val remaining: Int)

@Serializable
data class Ack(val ok: Boolean = true, val message: String = "")

@Serializable
data class ErrorDto(val error: String)

private fun Double.roundTo(places: Double): Double = (this * places).roundToLong() / places

fun Usd.dollars(): Double = toDollars().roundTo(100.0)

private fun Double.oneDecimal(): Double = roundTo(10.0)

fun Budget.toDto(): BudgetDto = BudgetDto(
    project = project.value,
    limit = monthlyLimit.dollars(),
    warnPercent = thresholds.warnPercent,
    criticalPercent = thresholds.criticalPercent
)

fun ProjectReport.toDto(): ProjectDto = ProjectDto(
    project = project.value,
    spend = spend.dollars(),
    limit = budget?.monthlyLimit?.dollars(),
    percentUsed = percentUsed?.oneDecimal(),
    warnPercent = budget?.thresholds?.warnPercent,
    criticalPercent = budget?.thresholds?.criticalPercent,
    severity = verdict.severity.name,
    overage = (verdict as? Verdict.Breach)?.overage?.dollars() ?: 0.0,
    forecast = forecast?.dollars(),
    daysCovered = daysCovered,
    topServices = topServices.map { ServiceShareDto(it.service.value, it.spend.dollars(), it.sharePercent.oneDecimal()) },
    spikes = spikes.map {
        SpikeDto(it.day.toString(), it.dayCost.dollars(), it.baseline.dollars(), it.ratio.roundTo(100.0))
    },
    daily = daily.entries.map { (date, cost) -> DailyPointDto(date.toString(), cost.dollars()) }
)

fun Alert.toDto(): AlertDto = AlertDto(
    id = id,
    project = key.project.value,
    month = key.month.toString(),
    severity = key.severity.name,
    message = message,
    spend = spend.dollars(),
    limit = limit.dollars(),
    raisedAt = raisedAt.toString()
)

fun DeadLetterAlert.toDto(): DeadLetterDto = DeadLetterDto(
    id = alert.id,
    project = alert.key.project.value,
    month = alert.key.month.toString(),
    severity = alert.key.severity.name,
    message = alert.message,
    reason = reason,
    attempts = attempts,
    lastFailedAt = lastFailedAt.toString()
)

fun AuditEvent.toDto(): AuditDto = AuditDto(
    id = id,
    action = action,
    actor = actor,
    detail = detail,
    at = at.toString()
)

fun ReplayResult.toDto(remaining: Int): ReplayDto = ReplayDto(replayed, failed, remaining)

@Serializable
data class IngestProgressDto(
    val ingest: IngestDto,
    val ledgerRecords: Long,
    val reportVersion: Long,
    val stateVersion: Long,
    val mutationVersion: Long
)

fun IngestStatus.toDto(): IngestDto = IngestDto(
    running = running, label = label, records = records, skipped = skipped, error = error,
    startedAt = startedAt?.toString(), finishedAt = finishedAt?.toString()
)

@Serializable
data class SessionDto(val role: String)

@Serializable
data class S3IngestRequest(val key: String, val reset: Boolean = false)
