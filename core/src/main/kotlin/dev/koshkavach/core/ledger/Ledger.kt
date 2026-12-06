package dev.koshkavach.core.ledger

import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.Usd
import java.time.LocalDate
import java.time.YearMonth
import java.util.TreeMap

data class ServiceShare(val service: ServiceName, val spend: Usd, val sharePercent: Double)

data class ProjectMonthSnapshot(
    val total: Usd,
    val daily: TreeMap<LocalDate, Usd>,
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

private class DenseProjectMonth(serviceCapacity: Int) {
    var totalNanos: Long = 0L
    val dailyNanos = LongArray(32)
    var serviceNanos = LongArray(maxOf(8, serviceCapacity))

    fun add(dayOfMonth: Int, serviceIdx: Int, costNanos: Long) {
        totalNanos += costNanos
        dailyNanos[dayOfMonth] += costNanos
        ensureServices(serviceIdx)[serviceIdx] += costNanos
    }

    fun mergeFrom(other: DenseProjectMonth, serviceRemap: IntArray) {
        totalNanos += other.totalNanos
        val srcDaily = other.dailyNanos
        for (d in 1 until 32) {
            dailyNanos[d] += srcDaily[d]
        }
        val srcServices = other.serviceNanos
        val limit = minOf(srcServices.size, serviceRemap.size)
        for (s in 0 until limit) {
            val nanos = srcServices[s]
            if (nanos != 0L) {
                val targetIdx = serviceRemap[s]
                ensureServices(targetIdx)[targetIdx] += nanos
            }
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
        for (s in 0 until services.size) {
            if (s >= serviceNanos.size) break
            val nanos = serviceNanos[s]
            if (nanos != 0L) {
                val spend = Usd(nanos)
                val pct = if (totalNanos == 0L) 0.0 else spend.percentOf(total)
                shares.add(ServiceShare(services.valueAt(s), spend, pct))
            }
        }
        shares.sortByDescending { it.spend }
        return ProjectMonthSnapshot(total, frozenDaily, shares)
    }

    private fun ensureServices(index: Int): LongArray {
        if (index < serviceNanos.size) return serviceNanos
        val grown = serviceNanos.copyOf(maxOf(serviceNanos.size * 2, index + 4))
        serviceNanos = grown
        return grown
    }
}

class LedgerAccumulator {
    private val projectIndex = SymbolIndex<ProjectId>()
    private val serviceIndex = SymbolIndex<ServiceName>()
    private val months = HashMap<YearMonth, ArrayList<DenseProjectMonth?>>()
    var count: Long = 0L
        private set

    private var cachedDay: LocalDate? = null
    private var cachedDom: Int = 0
    private var cachedMonthBuckets: ArrayList<DenseProjectMonth?>? = null
    private var lastProject: ProjectId? = null
    private var lastProjectIdx: Int = -1
    private var lastService: ServiceName? = null
    private var lastServiceIdx: Int = -1

    fun add(day: LocalDate, project: ProjectId, service: ServiceName, costNanos: Long) {
        val buckets: ArrayList<DenseProjectMonth?>
        val dom: Int
        if (day == cachedDay) {
            buckets = cachedMonthBuckets!!
            dom = cachedDom
        } else {
            val month = YearMonth.from(day)
            buckets = months.getOrPut(month) { ArrayList() }
            dom = day.dayOfMonth
            cachedDay = day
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
        val bucket = buckets[pIdx] ?: DenseProjectMonth(serviceIndex.size).also { buckets[pIdx] = it }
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
        count = 0L
        cachedDay = null
        cachedMonthBuckets = null
        lastProject = null
        lastProjectIdx = -1
        lastService = null
        lastServiceIdx = -1
    }

    internal fun mergeFrom(batch: LedgerAccumulator) {
        val pCount = batch.projectIndex.size
        val projectRemap = IntArray(pCount) { idx -> projectIndex.indexOf(batch.projectIndex.valueAt(idx)) }
        val sCount = batch.serviceIndex.size
        val serviceRemap = IntArray(sCount) { idx -> serviceIndex.indexOf(batch.serviceIndex.valueAt(idx)) }

        for ((month, srcBuckets) in batch.months) {
            val targetBuckets = months.getOrPut(month) { ArrayList(projectIndex.size) }
            for (srcPIdx in srcBuckets.indices) {
                val srcBucket = srcBuckets[srcPIdx] ?: continue
                val targetPIdx = projectRemap[srcPIdx]
                while (targetBuckets.size <= targetPIdx) targetBuckets.add(null)
                val targetBucket = targetBuckets[targetPIdx]
                    ?: DenseProjectMonth(serviceIndex.size).also { targetBuckets[targetPIdx] = it }
                targetBucket.mergeFrom(srcBucket, serviceRemap)
            }
        }
        count += batch.count
    }

    internal fun monthKeys(): List<YearMonth> = months.keys.sorted()

    internal fun freeze(): LedgerSnapshot {
        val frozenMonths = HashMap<YearMonth, MonthSnapshot>(months.size * 2)
        for ((month, buckets) in months) {
            val frozenProjects = HashMap<ProjectId, ProjectMonthSnapshot>(buckets.size * 2)
            for (pIdx in buckets.indices) {
                val bucket = buckets[pIdx] ?: continue
                frozenProjects[projectIndex.valueAt(pIdx)] = bucket.freeze(month, serviceIndex)
            }
            frozenMonths[month] = MonthSnapshot(frozenProjects)
        }
        return LedgerSnapshot(frozenMonths, count)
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
