package dev.koshkavach.app

import dev.koshkavach.core.demo.DemoStory
import dev.koshkavach.core.ingest.StreamIngestResult
import dev.koshkavach.core.ingest.UsageParser
import dev.koshkavach.core.ledger.LedgerAccumulator
import jakarta.annotation.PreDestroy
import jakarta.inject.Singleton
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.YearMonth
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.jboss.logging.Logger

data class IngestStatus(
    val running: Boolean = false,
    val label: String? = null,
    val records: Long = 0,
    val skipped: Long = 0,
    val error: String? = null,
    val startedAt: Instant? = null,
    val finishedAt: Instant? = null
)

@Singleton
class IngestService(
    private val store: CostWatchStore,
    private val checkService: CheckService
) {
    private val log = Logger.getLogger(IngestService::class.java)
    private val executor = Executors.newVirtualThreadPerTaskExecutor()
    private val busy = AtomicBoolean(false)
    private val statusRef = AtomicReference(IngestStatus())
    private val statusVersion = AtomicLong(0L)

    val status: IngestStatus get() = statusRef.get()
    val version: Long get() = statusVersion.get()

    fun resetTracker() {
        setStatus(IngestStatus(finishedAt = Instant.now()))
    }

    fun startFile(label: String, path: Path, reset: Boolean, actor: String): Boolean =
        startBackground(label, reset, actor) {
            Files.newInputStream(path).use { stream ->
                UsageParser.ingestIntoLedger(stream, store.ledger, executor = executor) { records, skipped ->
                    updateStatus { it.copy(records = records, skipped = skipped) }
                }
            }
        }

    fun startS3(key: String, reset: Boolean, actor: String): Boolean {
        require(store.supportsS3) { "S3 backend is not configured" }
        require(key.isNotBlank() && Charsets.UTF_8.newEncoder().canEncode(key) && key.toByteArray(Charsets.UTF_8).size <= 1024) { "S3 key must contain 1-1024 UTF-8 bytes" }
        return startBackground("S3 $key", false, actor) {
            // Open before resetting: a missing/forbidden object must not erase the current ledger.
            store.openUsage(key).use { stream ->
                if (reset) store.ledger.clear()
                UsageParser.ingestIntoLedger(stream, store.ledger, executor = executor) { records, skipped ->
                    updateStatus { it.copy(records = records, skipped = skipped) }
                }
            }
        }
    }

    fun startDemo(
        label: String,
        reset: Boolean,
        month: YearMonth,
        fromDay: Int,
        toDay: Int,
        recordsPerDay: Int,
        actor: String
    ): Boolean = startBackground(label, reset, actor) {
        val batch = LedgerAccumulator()
        var total = 0L
        DemoStory.forEachDay(month, fromDay, toDay, recordsPerDay) { day, project, service, costNanos ->
            batch.add(day, project, service, costNanos)
            total++
            if (batch.count >= DEMO_CHUNK_SIZE) {
                store.ledger.merge(batch)
                batch.clear()
                updateStatus { it.copy(records = total) }
            }
        }
        if (!batch.isEmpty()) {
            store.ledger.merge(batch)
            updateStatus { it.copy(records = total) }
        }
        StreamIngestResult(total, 0L)
    }

    fun ingestStream(label: String, reset: Boolean, input: InputStream, actor: String): StreamIngestResult? {
        if (!busy.compareAndSet(false, true)) return null
        return executeIngest(label, reset, actor) {
            UsageParser.ingestIntoLedger(input, store.ledger, executor = executor) { records, skipped ->
                updateStatus { it.copy(records = records, skipped = skipped) }
            }
        }
    }

    private fun startBackground(
        label: String,
        reset: Boolean,
        actor: String,
        work: () -> StreamIngestResult
    ): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        try {
            executor.submit<StreamIngestResult> {
                // executeIngest records failure status, audit and logs before propagating to the Future.
                executeIngest(label, reset, actor, work)
            }
        } catch (e: RuntimeException) {
            busy.set(false)
            throw e
        }
        return true
    }

    private fun executeIngest(
        label: String,
        reset: Boolean,
        actor: String,
        work: () -> StreamIngestResult
    ): StreamIngestResult {
        setStatus(IngestStatus(running = true, label = label, startedAt = Instant.now()))
        return try {
            if (reset) store.ledger.clear()
            val counts = work()
            updateStatus {
                it.copy(
                    running = false,
                    records = counts.records,
                    skipped = counts.skipped,
                    finishedAt = Instant.now()
                )
            }
            store.audit.record("INGEST_COMPLETED", actor, "$label (${counts.records} records, ${counts.skipped} skipped)")
            checkService.runCheck()
            counts
        } catch (e: Exception) {
            log.error("ingest failed", e)
            updateStatus {
                it.copy(running = false, error = e.message ?: e.javaClass.simpleName, finishedAt = Instant.now())
            }
            store.audit.record("INGEST_FAILED", actor, "$label: ${e.message}")
            throw e
        } finally {
            busy.set(false)
        }
    }

    private fun setStatus(next: IngestStatus) {
        statusRef.set(next)
        statusVersion.incrementAndGet()
    }

    private fun updateStatus(transform: (IngestStatus) -> IngestStatus) {
        statusRef.updateAndGet(transform)
        statusVersion.incrementAndGet()
    }

    @PreDestroy
    fun shutdown() {
        executor.shutdownNow()
    }

    private companion object {
        const val DEMO_CHUNK_SIZE = 25_000
    }
}
