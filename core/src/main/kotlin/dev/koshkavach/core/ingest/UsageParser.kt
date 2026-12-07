package dev.koshkavach.core.ingest

import dev.koshkavach.core.ledger.Ledger
import dev.koshkavach.core.ledger.LedgerAccumulator
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.Usd
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.io.StringReader
import java.time.LocalDate
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVRecord

@Serializable
private data class JsonUsageLine(
    val ts: String? = null,
    val project: String? = null,
    val service: String? = null,
    val cost_usd: Double? = null
)

data class CsvColumnLayout(
    val tsCol: Int = 0,
    val projectCol: Int = 1,
    val serviceCol: Int = 2,
    val costCol: Int = 3
) {
    val minCols: Int = maxOf(tsCol, projectCol, serviceCol, costCol) + 1

    companion object {
        val DEFAULT = CsvColumnLayout()

        fun fromHeader(line: String): CsvColumnLayout? {
            val row = runCatching {
                CSVFormat.RFC4180.parse(StringReader(line)).records.firstOrNull()
            }.getOrNull() ?: return null
            if (row.size() < 4) return null

            var ts = -1
            var project = -1
            var service = -1
            var cost = -1
            for (i in 0 until row.size()) {
                when (row.get(i).trim().lowercase()) {
                    "ts", "timestamp", "date", "day", "usage_date" -> if (ts < 0) ts = i
                    "project", "project_id", "team" -> if (project < 0) project = i
                    "service", "service_name", "product" -> if (service < 0) service = i
                    "cost_usd", "cost", "amount", "spend_usd" -> if (cost < 0) cost = i
                }
            }
            if (ts < 0 || project < 0 || service < 0 || cost < 0) return null
            return CsvColumnLayout(ts, project, service, cost)
        }
    }
}

class UsageInterner {
    private var lastDatePrefix = ""
    private var lastDate: LocalDate? = null
    private val dates = HashMap<String, LocalDate>(64)
    private val projects = HashMap<String, ProjectId>(64)
    private val services = HashMap<String, ServiceName>(64)

    fun date(ts: String): LocalDate? {
        if (ts.length < 10) return null
        if (lastDate != null && ts.regionMatches(0, lastDatePrefix, 0, 10)) {
            return lastDate
        }
        val prefix = ts.substring(0, 10)
        val parsed = dates[prefix] ?: runCatching { LocalDate.parse(prefix) }.getOrNull()?.also {
            if (dates.size < MAX_ENTRIES) dates[prefix] = it
        } ?: return null
        lastDatePrefix = prefix
        lastDate = parsed
        return parsed
    }

    fun project(raw: String): ProjectId? {
        projects[raw]?.let { return it }
        if (!ProjectId.isValid(raw)) return null
        return ProjectId(raw).also {
            if (projects.size < MAX_ENTRIES) projects[raw] = it
        }
    }

    fun service(raw: String): ServiceName? {
        if (raw.isBlank()) return null
        return services[raw] ?: ServiceName(raw).also {
            if (services.size < MAX_ENTRIES) services[raw] = it
        }
    }

    private companion object {
        const val MAX_ENTRIES = 4_096
    }
}

data class StreamIngestResult(val records: Long, val skipped: Long)

object UsageParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val csvFormat = CSVFormat.RFC4180.builder().setTrim(true).get()

    fun parseJsonLine(line: String, interner: UsageInterner = UsageInterner()): UsageRecord? {
        val raw = runCatching { json.decodeFromString(JsonUsageLine.serializer(), line) }.getOrNull() ?: return null
        return buildRecord(raw.ts, raw.project, raw.service, raw.cost_usd, interner)
    }

    fun parseCsvLine(
        line: String,
        layout: CsvColumnLayout = CsvColumnLayout.DEFAULT,
        interner: UsageInterner = UsageInterner()
    ): UsageRecord? {
        val row = runCatching { csvFormat.parse(StringReader(line)).records.firstOrNull() }.getOrNull() ?: return null
        return extractCsvRecord(row, layout, interner)
    }

    fun ingestStream(
        input: InputStream,
        onRecord: (UsageRecord) -> Unit,
        onSkip: () -> Unit = {}
    ) {
        val interner = UsageInterner()
        readChunks(input, DEFAULT_CHUNK_SIZE) { chunk, format ->
            forEachParsed(chunk, format, interner, onRecord, onSkip)
        }
    }

    fun ingestIntoLedger(
        input: InputStream,
        ledger: Ledger,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        executor: Executor? = null,
        onProgress: (records: Long, skipped: Long) -> Unit = { _, _ -> }
    ): StreamIngestResult {
        require(chunkSize > 0) { "chunkSize must be positive" }
        val maxInFlight = if (executor == null) 1 else Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
        val cancelled = AtomicBoolean(false)
        val pending = ArrayDeque<CompletableFuture<Pair<LedgerAccumulator, Long>>>(maxInFlight)
        var accepted = 0L
        var skipped = 0L

        fun mergeResult(result: Pair<LedgerAccumulator, Long>) {
            val (batch, chunkSkipped) = result
            accepted += batch.count
            skipped += chunkSkipped
            ledger.merge(batch)
            onProgress(accepted, skipped)
        }

        fun mergeNext() {
            val result = pending.first().get()
            pending.removeFirst()
            mergeResult(result)
        }

        try {
            readChunks(input, chunkSize) { chunk, format ->
                if (executor == null || chunk.size < chunkSize && pending.isEmpty()) {
                    mergeResult(parseChunk(chunk, format, cancelled))
                } else {
                    pending.addLast(CompletableFuture.supplyAsync({ parseChunk(chunk, format, cancelled) }, executor))
                    if (pending.size >= maxInFlight) mergeNext()
                }
            }
            while (pending.isNotEmpty()) mergeNext()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw e
        } finally {
            cancelled.set(true)
            pending.forEach { it.cancel(true) }
        }
        return StreamIngestResult(accepted, skipped)
    }

    private inline fun readChunks(
        input: InputStream,
        chunkSize: Int,
        onChunk: (lines: List<String>, format: StreamFormat) -> Unit
    ) {
        val format = StreamFormat()
        BufferedReader(InputStreamReader(input, Charsets.UTF_8), BUFFER_BYTES).use { reader ->
            var lines = ArrayList<String>(chunkSize)
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                if (format.consumeHeaderIfNeeded(line)) continue
                lines.add(line)
                if (lines.size >= chunkSize) {
                    onChunk(lines, format.snapshot())
                    lines = ArrayList(chunkSize)
                }
            }
            if (lines.isNotEmpty()) {
                onChunk(lines, format.snapshot())
            }
        }
    }

    private fun parseChunk(lines: List<String>, format: StreamFormat, cancelled: AtomicBoolean): Pair<LedgerAccumulator, Long> {
        val interner = UsageInterner()
        if (format.isCsv) {
            val batch = LedgerAccumulator()
            var skipped = 0L
            var rows = 0
            val parsedAll = runCatching {
                csvFormat.parse(LinesReader(lines)).use { parser ->
                    for (row in parser) {
                        if (cancelled.get()) throw CancellationException("ingest cancelled")
                        val record = extractCsvRecord(row, format.csvLayout, interner)
                        if (record == null) skipped++ else batch.add(record)
                        rows++
                    }
                }
                rows == lines.size
            }.getOrElse { if (it is CancellationException || it is Error) throw it else false }
            if (parsedAll) return batch to skipped
            // Discard the tentative batch before recovery; no row can be counted twice.
            val recovered = LedgerAccumulator()
            skipped = 0L
            for (line in lines) {
                if (cancelled.get()) throw CancellationException("ingest cancelled")
                val trimmed = line.trimStart()
                val record = if (trimmed.startsWith('{')) parseJsonLine(trimmed, interner)
                    else parseCsvLine(line, format.csvLayout, interner)
                if (record == null) skipped++ else recovered.add(record)
            }
            return recovered to skipped
        }
        val batch = LedgerAccumulator()
        var skipped = 0L
        forEachParsed(lines, format, interner, {
            if (cancelled.get()) throw CancellationException("ingest cancelled")
            batch.add(it)
        }, {
            if (cancelled.get()) throw CancellationException("ingest cancelled")
            skipped++
        })
        return batch to skipped
    }

    /** Presents buffered physical lines without concatenating another chunk-sized string. */
    private class LinesReader(private val lines: List<String>) : Reader() {
        private var lineIndex = 0
        private var column = 0

        override fun read(buffer: CharArray, offset: Int, length: Int): Int {
            java.util.Objects.checkFromIndexSize(offset, length, buffer.size)
            if (length == 0) return 0
            if (lineIndex >= lines.size) return -1
            var written = 0
            while (written < length && lineIndex < lines.size) {
                val line = lines[lineIndex]
                val amount = minOf(length - written, line.length - column)
                line.toCharArray(buffer, offset + written, column, column + amount)
                column += amount
                written += amount
                if (column == line.length && written < length) {
                    buffer[offset + written++] = '\n'
                    lineIndex++
                    column = 0
                }
            }
            return written
        }

        override fun close() = Unit
    }

    private inline fun forEachParsed(
        lines: List<String>,
        format: StreamFormat,
        interner: UsageInterner,
        onRecord: (UsageRecord) -> Unit,
        onSkip: () -> Unit
    ) {
        if (!format.isCsv) {
            for (i in lines.indices) {
                val record = parseJsonLine(lines[i].trimStart(), interner)
                if (record == null) onSkip() else onRecord(record)
            }
            return
        }

        val buffered = ArrayList<UsageRecord?>(lines.size)
        val parsedAll = runCatching {
            csvFormat.parse(LinesReader(lines)).use { parser ->
                for (row in parser) {
                    buffered.add(extractCsvRecord(row, format.csvLayout, interner))
                }
                buffered.size == lines.size
            }
        }.getOrDefault(false)

        if (parsedAll) {
            for (i in buffered.indices) {
                val record = buffered[i]
                if (record == null) onSkip() else onRecord(record)
            }
            return
        }

        // Malformed quotes inside a CSV chunk abort the batch parser; fall back line-by-line to skip only bad lines.
        for (i in lines.indices) {
            val line = lines[i]
            val trimmed = line.trimStart()
            val record = if (trimmed.startsWith('{')) {
                parseJsonLine(trimmed, interner)
            } else {
                parseCsvLine(line, format.csvLayout, interner)
            }
            if (record == null) onSkip() else onRecord(record)
        }
    }

    private fun extractCsvRecord(
        row: CSVRecord,
        layout: CsvColumnLayout,
        interner: UsageInterner
    ): UsageRecord? {
        if (row.size() < layout.minCols) return null
        return buildRecord(
            ts = row.get(layout.tsCol),
            project = row.get(layout.projectCol),
            service = row.get(layout.serviceCol),
            cost = row.get(layout.costCol).toDoubleOrNull(),
            interner = interner
        )
    }

    private fun buildRecord(
        ts: String?,
        project: String?,
        service: String?,
        cost: Double?,
        interner: UsageInterner
    ): UsageRecord? {
        if (ts == null || project.isNullOrBlank() || service.isNullOrBlank()) return null
        if (cost == null || !cost.isFinite() || cost < 0.0) return null
        val day = interner.date(ts) ?: return null
        val projectId = interner.project(project) ?: return null
        val serviceName = interner.service(service) ?: return null
        return UsageRecord(day, projectId, serviceName, Usd.of(cost))
    }

    private class StreamFormat(
        var decided: Boolean = false,
        var isCsv: Boolean = false,
        var csvLayout: CsvColumnLayout = CsvColumnLayout.DEFAULT
    ) {
        fun consumeHeaderIfNeeded(line: String): Boolean {
            if (decided) return false
            decided = true
            if (line.trimStart().startsWith('{')) return false
            isCsv = true
            val header = CsvColumnLayout.fromHeader(line) ?: return false
            csvLayout = header
            return true
        }

        fun snapshot(): StreamFormat = StreamFormat(decided, isCsv, csvLayout)
    }

    private const val BUFFER_BYTES = 1 shl 16
    private const val DEFAULT_CHUNK_SIZE = 16_384
}
