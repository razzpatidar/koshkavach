package dev.koshkavach.app

import dev.koshkavach.core.engine.EvaluationResult
import dev.koshkavach.core.engine.ReplayResult
import dev.koshkavach.core.ledger.LedgerSnapshot
import dev.koshkavach.core.model.Budget
import io.quarkus.scheduler.Scheduled
import jakarta.inject.Singleton
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.eclipse.microprofile.config.inject.ConfigProperty

data class CheckSnapshot(
    val results: Map<YearMonth, EvaluationResult> = emptyMap(),
    val latest: EvaluationResult? = null,
    val version: Long = 0L,
    val reportVersion: Long = 0L
) {
    fun resultFor(month: YearMonth?): EvaluationResult? = if (month == null) latest else results[month]
}

@Singleton
class CheckService(
    private val store: CostWatchStore,
    @ConfigProperty(name = "kavach.check-every-seconds", defaultValue = "15")
    private val checkEverySeconds: Long
) {
    private val lock = ReentrantLock()
    private val published = AtomicReference(CheckSnapshot())
    private var previousSnapshot: LedgerSnapshot? = null
    private var previousBudgets: List<Budget>? = null
    private val nextCheckAtMs = AtomicLong(System.currentTimeMillis() + checkEverySeconds.coerceAtLeast(1L) * 1000L)
    @Volatile
    private var lastLedgerVersion = -1L

    val latest: EvaluationResult? get() = published.get().latest
    val version: Long get() = published.get().version
    val reportVersion: Long get() = published.get().reportVersion
    fun snapshot(): CheckSnapshot = published.get()

    fun resultFor(month: YearMonth?): EvaluationResult? =
        published.get().resultFor(month)

    @Scheduled(every = "{kavach.check-every}", delayed = "{kavach.check-every}")
    fun scheduledCheck() {
        nextCheckAtMs.set(System.currentTimeMillis() + checkEverySeconds.coerceAtLeast(1L) * 1000L)
        if (store.liveSimulation && store.ledger.recordCount > 0L) {
            runCheck(includeLivePulse = true)
            return
        }
        val unchanged = lock.withLock {
            latest != null && store.ledger.version == lastLedgerVersion && store.dlq.isEmpty() &&
                store.budgets.all() == previousBudgets
        }
        if (unchanged) return
        runCheck()
    }

    fun runCheck(includeLivePulse: Boolean = false): EvaluationResult = lock.withLock {
        if (includeLivePulse) {
            store.appendLivePulse()
        }
        val ledgerVersion = store.ledger.version
        val snapshot = store.ledger.snapshot()
        val budgets = store.budgets.all()
        val budgetByProject = budgets.associateBy { it.project }
        val budgetsChanged = previousBudgets != budgets
        val previousState = published.get()
        val oldResults = previousState.results
        var reportsChanged = false
        val retryKeys = if (store.dlq.isEmpty()) emptySet() else store.dlq.all().map { it.alert.key }.toSet()
        if (retryKeys.isNotEmpty()) store.engine.replayDeadLetters("evaluator")
        val months = snapshot.months()
        val targetMonths = months.ifEmpty { listOf(YearMonth.now()) }
        val evaluated = LinkedHashMap<YearMonth, EvaluationResult>(targetMonths.size * 2)
        for (month in targetMonths) {
            val previous = oldResults[month]
            val unchanged = !budgetsChanged && previous != null &&
                previousSnapshot?.monthView(month) === snapshot.monthView(month)
            if (unchanged) {
                evaluated[month] = requireNotNull(previous).copy(recordCount = snapshot.recordCount)
            } else {
                val result = store.engine.evaluate(snapshot, month, budgetByProject)
                store.engine.dispatch(result, retryKeys)
                evaluated[month] = result
                reportsChanged = true
            }
        }
        previousSnapshot = snapshot
        previousBudgets = budgets
        val active = evaluated.getValue(targetMonths.last())
        published.set(CheckSnapshot(java.util.Collections.unmodifiableMap(evaluated), active,
            previousState.version + 1L, previousState.reportVersion + if (reportsChanged) 1L else 0L))
        lastLedgerVersion = ledgerVersion
        active
    }

    fun replayDeadLetters(actor: String): ReplayResult = lock.withLock {
        val result = store.engine.replayDeadLetters(actor)
        published.updateAndGet { it.copy(version = it.version + 1L) }
        result
    }

    fun clear() = lock.withLock {
        previousSnapshot = null
        previousBudgets = null
        published.updateAndGet { CheckSnapshot(version = it.version + 1L, reportVersion = it.reportVersion + 1L) }
        lastLedgerVersion = -1L
    }

    fun secondsToNext(): Long =
        ((nextCheckAtMs.get() - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
}
