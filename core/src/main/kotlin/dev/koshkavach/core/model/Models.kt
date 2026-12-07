package dev.koshkavach.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToLong

@JvmInline
value class ProjectId(val value: String) : Comparable<ProjectId> {
    init {
        require(isValid(value)) { "project id must be nonblank, valid Unicode and at most $MAX_UTF8_BYTES UTF-8 bytes" }
    }

    companion object {
        const val MAX_UTF8_BYTES = 4_096

        fun isValid(raw: String): Boolean {
            if (raw.isBlank() || raw.length > MAX_UTF8_BYTES) return false
            var bytes = 0
            var i = 0
            while (i < raw.length) {
                val ch = raw[i]
                bytes += when {
                    ch.code <= 0x7f -> 1
                    ch.code <= 0x7ff -> 2
                    Character.isHighSurrogate(ch) -> {
                        if (i + 1 >= raw.length || !Character.isLowSurrogate(raw[i + 1])) return false
                        i++
                        4
                    }
                    Character.isLowSurrogate(ch) -> return false
                    else -> 3
                }
                if (bytes > MAX_UTF8_BYTES) return false
                i++
            }
            return true
        }
    }

    override fun compareTo(other: ProjectId): Int = value.compareTo(other.value)

    override fun toString(): String = value
}

@JvmInline
value class ServiceName(val value: String) : Comparable<ServiceName> {
    init {
        require(value.isNotBlank()) { "service name must not be blank" }
    }

    override fun compareTo(other: ServiceName): Int = value.compareTo(other.value)

    override fun toString(): String = value
}

@JvmInline
value class Usd(val nanos: Long) : Comparable<Usd> {

    operator fun plus(other: Usd): Usd = Usd(nanos + other.nanos)

    operator fun minus(other: Usd): Usd = Usd(nanos - other.nanos)

    operator fun times(factor: Double): Usd {
        require(factor.isFinite()) { "scale factor must be finite" }
        return Usd((nanos * factor).roundToLong())
    }

    operator fun div(divisor: Int): Usd = Usd(nanos / divisor)

    override fun compareTo(other: Usd): Int = nanos.compareTo(other.nanos)

    fun toDollars(): Double = nanos / NANOS_PER_DOLLAR

    fun percentOf(limit: Usd): Double =
        if (limit.nanos == 0L) Double.POSITIVE_INFINITY else nanos * 100.0 / limit.nanos

    override fun toString(): String = "$" + String.format(Locale.US, "%,.2f", toDollars())

    companion object {
        internal const val NANOS_PER_DOLLAR = 1_000_000_000.0
        internal const val NANOS_PER_DOLLAR_LONG = 1_000_000_000L

        val ZERO = Usd(0L)

        fun of(dollars: Double): Usd {
            require(dollars.isFinite()) { "dollar amount must be finite" }
            return Usd((dollars * NANOS_PER_DOLLAR).roundToLong())
        }
    }
}

val Int.usd: Usd get() = Usd(this.toLong() * Usd.NANOS_PER_DOLLAR_LONG)

val Double.usd: Usd get() = Usd.of(this)

fun Iterable<Usd>.total(): Usd = fold(Usd.ZERO) { acc, value -> acc + value }

data class Thresholds(val warnPercent: Int = 80, val criticalPercent: Int = 100) {
    init {
        require(criticalPercent in 1..1000) { "critical threshold must be between 1 and 1000 percent" }
        require(warnPercent in 1..criticalPercent) { "warn threshold must be between 1 and the critical threshold" }
    }
}

data class Budget(
    val project: ProjectId,
    val monthlyLimit: Usd,
    val thresholds: Thresholds = Thresholds()
) {
    init {
        require(monthlyLimit > Usd.ZERO) { "monthly limit must be positive" }
    }
}

enum class Severity {
    OK,
    WARN,
    CRITICAL
}

data class UsageRecord(
    val day: LocalDate,
    val project: ProjectId,
    val service: ServiceName,
    val cost: Usd
) {
    val month: YearMonth get() = YearMonth.from(day)
}

data class AlertKey(val project: ProjectId, val month: YearMonth, val severity: Severity)

data class Alert(
    val key: AlertKey,
    val message: String,
    val spend: Usd,
    val limit: Usd,
    val raisedAt: Instant
) {
    val id: String get() = "${key.project}#${key.month}#${key.severity}"
}

data class DeadLetterAlert(
    val alert: Alert,
    val reason: String,
    val attempts: Int,
    val lastFailedAt: Instant
)

data class AuditEvent(
    val id: Long,
    val action: String,
    val actor: String,
    val detail: String,
    val at: Instant
)
