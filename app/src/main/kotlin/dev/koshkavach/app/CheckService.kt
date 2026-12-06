package dev.koshkavach.app

import dev.koshkavach.core.engine.EvaluationResult
import dev.koshkavach.core.engine.ReplayResult
import io.quarkus.scheduler.Scheduled
import jakarta.inject.Singleton
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

@Singleton
class CheckService(
    private val store: CostWatchStore,
    @ConfigProperty(name = "kavach.check-every-seconds", defaultValue = "15")
    private val checkEverySeconds: Long
) {
    private val lock = ReentrantLock()
    private val resultsByMonth = AtomicReference<Map<YearMonth, EvaluationResult>>(emptyMap())
    private val latestResult = AtomicReference<EvaluationResult?>(null)
    private val evalVersion = AtomicLong(0L)
    private val nextCheckAtMs = AtomicLong(System.currentTimeMillis() + checkEverySeconds.coerceAtLeast(1L) * 1000L)
    @Volatile
    private var lastLedgerVersion = -1L

    val latest: EvaluationResult? get() = latestResult.get()
    val version: Long get() = evalVersion.get()

    fun resultFor(month: YearMonth?): EvaluationResult? =
        if (month == null) latestResult.get() else resultsByMonth.get()[month]

    @Scheduled(every = "{kavach.check-every}", delayed = "{kavach.check-every}")
    fun scheduledCheck() {
        nextCheckAtMs.set(System.currentTimeMillis() + checkEverySeconds.coerceAtLeast(1L) * 1000L)
        if (store.liveSimulation && store.ledger.recordCount > 0L) {
            runCheck(includeLivePulse = true)
            return
        }
        if (latestResult.get() != null && store.ledger.version == lastLedgerVersion && store.dlq.all().isEmpty()) {
            return
        }
        runCheck()
    }

    fun runCheck(includeLivePulse: Boolean = false): EvaluationResult = lock.withLock {
        if (includeLivePulse) {
            store.appendLivePulse()
        }
        val ledgerVersion = store.ledger.version
        val snapshot = store.ledger.snapshot()
        val months = snapshot.months()
        val targetMonths = months.ifEmpty { listOf(YearMonth.now()) }
        val evaluated = LinkedHashMap<YearMonth, EvaluationResult>(targetMonths.size * 2)
        for (month in targetMonths) {
            val result = store.engine.evaluate(snapshot, month)
            store.engine.dispatch(result)
            evaluated[month] = result
        }
        resultsByMonth.set(evaluated)
        val active = evaluated[targetMonths.last()]!!
        latestResult.set(active)
        lastLedgerVersion = ledgerVersion
        evalVersion.incrementAndGet()
        active
    }

    fun replayDeadLetters(actor: String): ReplayResult = lock.withLock {
        val result = store.engine.replayDeadLetters(actor)
        evalVersion.incrementAndGet()
        result
    }

    fun clear() {
        resultsByMonth.set(emptyMap())
        latestResult.set(null)
        lastLedgerVersion = -1L
        evalVersion.incrementAndGet()
    }

    fun secondsToNext(): Long =
        ((nextCheckAtMs.get() - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
}
