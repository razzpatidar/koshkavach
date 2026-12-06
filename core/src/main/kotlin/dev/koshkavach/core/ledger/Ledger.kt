package dev.koshkavach.core.ledger

import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.Usd
import java.time.LocalDate
import java.time.YearMonth
import java.util.Collections
import java.util.NavigableMap
import java.util.TreeMap

data class ServiceShare(val service: ServiceName, val spend: Usd, val sharePercent: Double)

data class ProjectMonthSnapshot(
    val total: Usd,
    val daily: NavigableMap<LocalDate, Usd>,
    val services: List<ServiceShare>
)

class MonthSnapshot(val projects: Map<ProjectId, ProjectMonthSnapshot>) {
    companion object {
        val EMPTY = MonthSnapshot(emptyMap())
    }
}

internal class SymbolIndex<T> {
    private val toIndex = HashMap<T, Int>()
    private val toValue = ArrayList<T>()

    val size: Int get() = toValue.size

    fun indexOf(value: T): Int = toIndex.getOrPut(value) {
        val idx = toValue.size
        toValue.add(value)
        idx
    }

    fun valueAt(index: Int): T = toValue[index]

    fun clear() {
        toIndex.clear()
        toValue.clear()
    }
}

private class ProjectMonthTotals {
    var totalNanos: Long = 0L
    val dailyNanos = LongArray(32)
    private val serviceNanos = HashMap<Int, Long>()

    fun add(dayOfMonth: Int, serviceIdx: Int, costNanos: Long) {
        totalNanos += costNanos
        dailyNanos[dayOfMonth] += costNanos
        serviceNanos.merge(serviceIdx, costNanos, Long::plus)
    }

    fun mergeFrom(other: ProjectMonthTotals, serviceRemap: IntArray) {
        totalNanos += other.totalNanos
        val srcDaily = other.dailyNanos
        for (d in 1 until 32) {
            dailyNanos[d] += srcDaily[d]
        }
        for ((sourceIdx, nanos) in other.serviceNanos) {
            serviceNanos.merge(serviceRemap[sourceIdx], nanos, Long::plus)
        }
    }

    fun freeze(month: YearMonth, services: SymbolIndex<ServiceName>): ProjectMonthSnapshot {
        val frozenDaily = TreeMap<LocalDate, Usd>()
        val maxDay = month.lengthOfMonth()
        for (d in 1..maxDay) {
            val nanos = dailyNanos[d]
            if (nanos != 0L) {
                frozenDaily[month.atDay(d)] = Usd(nanos)
            }
        }
        val total = Usd(totalNanos)
        val shares = ArrayList<ServiceShare>(serviceNanos.size)
        for ((s, nanos) in serviceNanos) {
            if (nanos != 0L) {
                val spend = Usd(nanos)
                val pct = if (totalNanos == 0L) 0.0 else spend.percentOf(total)
                shares.add(ServiceShare(services.valueAt(s), spend, pct))
            }
        }
        shares.sortByDescending { it.spend }
        return ProjectMonthSnapshot(total, Collections.unmodifiableNavigableMap(frozenDaily), Collections.unmodifiableList(shares))
    }
}

class LedgerAccumulator {
    private val projectIndex = SymbolIndex<ProjectId>()
    private val serviceIndex = SymbolIndex<ServiceName>()
    private val months = HashMap<YearMonth, ArrayList<ProjectMonthTotals?>>()
    private val frozenMonths = HashMap<YearMonth, MonthSnapshot>()
    private var cachedSnapshot: LedgerSnapshot? = null
    var count: Long = 0L
        private set

    private var cachedDay: LocalDate? = null
    private var cachedMonth: YearMonth? = null
    private var cachedDom: Int = 0
    private var cachedMonthBuckets: ArrayList<ProjectMonthTotals?>? = null
    private var lastProject: ProjectId? = null
    private var lastProjectIdx: Int = -1
    private var lastService: ServiceName? = null
    private var lastServiceIdx: Int = -1

    fun add(day: LocalDate, project: ProjectId, service: ServiceName, costNanos: Long) {
        cachedSnapshot = null
        val month = if (day == cachedDay) requireNotNull(cachedMonth) else YearMonth.from(day)
        frozenMonths.remove(month)
        val buckets: ArrayList<ProjectMonthTotals?>
        val dom: Int
        if (day == cachedDay) {
            buckets = requireNotNull(cachedMonthBuckets)
            dom = cachedDom
        } else {
            buckets = months.getOrPut(month) { ArrayList() }
            dom = day.dayOfMonth
            cachedDay = day
            cachedMonth = month
            cachedDom = dom
            cachedMonthBuckets = buckets
        }

        val pIdx = if (project == lastProject) {
            lastProjectIdx
        } else {
            projectIndex.indexOf(project).also {
                lastProject = project
                lastProjectIdx = it
            }
        }

        val sIdx = if (service == lastService) {
            lastServiceIdx
        } else {
            serviceIndex.indexOf(service).also {
                lastService = service
                lastServiceIdx = it
            }
        }

        while (buckets.size <= pIdx) buckets.add(null)
        val bucket = buckets[pIdx] ?: ProjectMonthTotals().also { buckets[pIdx] = it }
        bucket.add(dom, sIdx, costNanos)
        count++
    }

    fun add(record: UsageRecord) {
        add(record.day, record.project, record.service, record.cost.nanos)
    }

    fun isEmpty(): Boolean = count == 0L

    fun clear() {
        projectIndex.clear()
        serviceIndex.clear()
        months.clear()
        frozenMonths.clear()
        cachedSnapshot = null
        count = 0L
        cachedDay = null
        cachedMonth = null
        cachedMonthBuckets = null
        lastProject = null
        lastProjectIdx = -1
        lastService = null
        lastServiceIdx = -1
    }

    internal fun mergeFrom(batch: LedgerAccumulator) {
        cachedSnapshot = null
        val pCount = batch.projectIndex.size
        val projectRemap = IntArray(pCount) { idx -> projectIndex.indexOf(batch.projectIndex.valueAt(idx)) }
        val sCount = batch.serviceIndex.size
        val serviceRemap = IntArray(sCount) { idx -> serviceIndex.indexOf(batch.serviceIndex.valueAt(idx)) }

        for ((month, srcBuckets) in batch.months) {
            frozenMonths.remove(month)
            val targetBuckets = months.getOrPut(month) { ArrayList(projectIndex.size) }
            for (srcPIdx in srcBuckets.indices) {
                val srcBucket = srcBuckets[srcPIdx] ?: continue
                val targetPIdx = projectRemap[srcPIdx]
                while (targetBuckets.size <= targetPIdx) targetBuckets.add(null)
                val targetBucket = targetBuckets[targetPIdx]
                    ?: ProjectMonthTotals().also { targetBuckets[targetPIdx] = it }
                targetBucket.mergeFrom(srcBucket, serviceRemap)
            }
        }
        count += batch.count
    }

    internal fun monthKeys(): List<YearMonth> = months.keys.sorted()

    internal fun freezeMonth(month: YearMonth): MonthSnapshot = frozenMonths.getOrPut(month) {
        val buckets = months[month] ?: return MonthSnapshot.EMPTY
        val projects = HashMap<ProjectId, ProjectMonthSnapshot>(buckets.size)
        for (pIdx in buckets.indices) {
            val bucket = buckets[pIdx] ?: continue
            projects[projectIndex.valueAt(pIdx)] = bucket.freeze(month, serviceIndex)
        }
        MonthSnapshot(Collections.unmodifiableMap(projects))
    }

    internal fun freeze(): LedgerSnapshot = cachedSnapshot ?: run {
        val snapshot = HashMap<YearMonth, MonthSnapshot>(months.size)
        for (month in months.keys) snapshot[month] = freezeMonth(month)
        LedgerSnapshot(Collections.unmodifiableMap(snapshot), count).also { cachedSnapshot = it }
    }
}

class Ledger {
    private val lock = Any()
    private val data = LedgerAccumulator()
    private var stateVersion = 0L

    fun add(record: UsageRecord) {
        synchronized(lock) {
            data.add(record)
            stateVersion++
        }
    }

    fun addAll(records: Iterable<UsageRecord>) {
        synchronized(lock) {
            val before = data.count
            for (record in records) {
                data.add(record)
            }
            if (data.count > before) {
                stateVersion++
            }
        }
    }

    fun merge(batch: LedgerAccumulator) {
        if (batch.isEmpty()) return
        synchronized(lock) {
            data.mergeFrom(batch)
            stateVersion++
        }
    }

    fun clear() {
        synchronized(lock) {
            data.clear()
            stateVersion++
        }
    }

    val recordCount: Long get() = synchronized(lock) { data.count }

    val version: Long get() = synchronized(lock) { stateVersion }

    fun months(): List<YearMonth> = synchronized(lock) { data.monthKeys() }

    fun snapshot(): LedgerSnapshot = synchronized(lock) { data.freeze() }

    fun latestMonthView(): Pair<YearMonth, MonthSnapshot>? = synchronized(lock) {
        data.monthKeys().lastOrNull()?.let { it to data.freezeMonth(it) }
    }
}

class LedgerSnapshot(
    private val byMonth: Map<YearMonth, MonthSnapshot>,
    val recordCount: Long
) {

    fun months(): List<YearMonth> = byMonth.keys.sorted()

    fun monthView(month: YearMonth): MonthSnapshot = byMonth[month] ?: MonthSnapshot.EMPTY

    fun spendByProject(month: YearMonth): Map<ProjectId, Usd> =
        monthView(month).projects.mapValues { it.value.total }

    fun serviceBreakdown(project: ProjectId, month: YearMonth): List<ServiceShare> =
        monthView(month).projects[project]?.services.orEmpty()

    fun dailyTotals(project: ProjectId, month: YearMonth): TreeMap<LocalDate, Usd> =
        monthView(month).projects[project]?.daily?.let { TreeMap(it) } ?: TreeMap()
}
