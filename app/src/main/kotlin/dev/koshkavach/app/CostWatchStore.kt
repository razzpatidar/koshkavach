package dev.koshkavach.app

import dev.koshkavach.app.aws.BackendStores
import dev.koshkavach.core.demo.DemoStory
import dev.koshkavach.core.engine.CostWatchEngine
import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.ledger.LedgerAccumulator
import dev.koshkavach.core.ledger.MonthSnapshot
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.Usd
import dev.koshkavach.core.port.AlertSink
import jakarta.enterprise.inject.Produces
import jakarta.inject.Singleton
import jakarta.inject.Inject
import java.io.InputStream
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.serialization.json.Json
import org.jboss.logging.Logger

@Singleton
class CostWatchStore @Inject constructor(private val backend: BackendStores) {
    constructor() : this(BackendStores.memory())
    private val alertLog = Logger.getLogger("dev.koshkavach.alerts")
    private val simulateOutage = AtomicBoolean(false)
    private val liveStream = AtomicBoolean(false)
    private val stateMutationVersion = AtomicLong(0L)
    private val pulseCounter = AtomicLong(0L)

    val budgets = backend.budgets
    val alerts = backend.alerts
    val dlq = backend.dlq
    val audit = backend.audit
    val ledger = Ledger()

    val sink = AlertSink { alert ->
        if (simulateOutage.get()) {
            throw IllegalStateException("simulated SNS outage")
        }
        backend.sink.deliver(alert)
        alertLog.warnf("[%s] %s", alert.key.severity, alert.message)
    }

    val engine = CostWatchEngine(budgets, alerts, sink, dlq, audit)

    var simulateFailure: Boolean
        get() = simulateOutage.get()
        set(value) {
            simulateOutage.set(value)
            bumpVersion()
        }

    var liveSimulation: Boolean
        get() = liveStream.get()
        set(value) {
            liveStream.set(value)
            bumpVersion()
        }

    fun appendLivePulse() {
        val latest = ledger.latestMonthView()
        val month = latest?.first ?: YearMonth.now()
        val monthView = latest?.second ?: MonthSnapshot.EMPTY
        val latestDom = monthView.projects.values
            .mapNotNull { if (it.daily.isEmpty()) null else it.daily.lastKey().dayOfMonth }
            .maxOrNull() ?: 0
        val targetDom = (latestDom + 1).coerceIn(1, month.lengthOfMonth())
        val seq = pulseCounter.incrementAndGet()

        val batch = LedgerAccumulator()
        val hasDemoProject = DemoStory.personas.any { monthView.projects.containsKey(it.id) }
        if (hasDemoProject || monthView.projects.isEmpty()) {
            DemoStory.forEachDay(
                month = month,
                fromDay = targetDom,
                toDay = targetDom,
                recordsPerDay = LIVE_PULSE_RECORDS,
                seed = 42L + if (latestDom >= month.lengthOfMonth()) seq else 0L
            ) { day, project, service, costNanos ->
                batch.add(day, project, service, costNanos)
            }
        } else {
            val rnd = Random(seq * 7919L)
            val targetDate = month.atDay(targetDom)
            val defaultService = ServiceName("AmazonEC2")
            for ((project, pm) in monthView.projects) {
                val topService = pm.services.firstOrNull()?.service ?: defaultService
                val dailyAvg = if (pm.daily.isEmpty()) 25.0 else (pm.total.toDollars() / pm.daily.size)
                val pulseDollars = (dailyAvg * rnd.nextDouble(0.4, 1.35)).coerceAtLeast(1.0)
                batch.add(targetDate, project, topService, Usd.of(pulseDollars).nanos)
            }
        }
        ledger.merge(batch)
    }

    val supportsS3: Boolean get() = backend.usage != null

    fun openUsage(key: String): InputStream = requireNotNull(backend.usage) { "S3 backend is not configured" }(key)

    fun bumpVersion(): Long = stateMutationVersion.incrementAndGet()

    val mutationVersion: Long get() = stateMutationVersion.get()

    @Produces
    @Singleton
    fun json(): Json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private companion object {
        const val LIVE_PULSE_RECORDS = 2_500
    }
}
