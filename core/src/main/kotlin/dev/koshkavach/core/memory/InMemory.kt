package dev.koshkavach.core.memory

import dev.koshkavach.core.model.Alert
import dev.koshkavach.core.model.AlertKey
import dev.koshkavach.core.model.AuditEvent
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.DeadLetterAlert
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.port.AlertSink
import dev.koshkavach.core.port.AlertStore
import dev.koshkavach.core.port.AuditStore
import dev.koshkavach.core.port.BudgetRepository
import dev.koshkavach.core.port.DeadLetterStore
import java.time.Clock
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class InMemoryBudgetRepository : BudgetRepository {
    private val items = ConcurrentHashMap<ProjectId, Budget>()

    override fun all(): List<Budget> = items.values.sortedBy { it.project }

    override fun find(project: ProjectId): Budget? = items[project]

    override fun save(budget: Budget) {
        items[budget.project] = budget
    }

    override fun delete(project: ProjectId): Boolean = items.remove(project) != null
}

class InMemoryAlertStore : AlertStore {
    private val items = ConcurrentHashMap<AlertKey, Alert>()

    override fun contains(key: AlertKey): Boolean = items.containsKey(key)

    override fun tryRecord(alert: Alert): Boolean = items.putIfAbsent(alert.key, alert) == null

    override fun recent(limit: Int): List<Alert> {
        if (limit <= 0) return emptyList()
        val order = compareByDescending<Alert> { it.raisedAt }.thenBy { it.id }
        val recent = PriorityQueue(minOf(limit, 64), order.reversed())
        for (alert in items.values) {
            if (recent.size < limit) recent.add(alert)
            else if (order.compare(alert, recent.peek()) < 0) {
                recent.poll()
                recent.add(alert)
            }
        }
        return recent.sortedWith(order)
    }

    override fun clear() {
        items.clear()
    }
}

class InMemoryDeadLetterStore(private val clock: Clock = Clock.systemUTC()) : DeadLetterStore {
    private val items = ConcurrentHashMap<AlertKey, DeadLetterAlert>()

    override fun enqueue(alert: Alert, reason: String): DeadLetterAlert =
        items.compute(alert.key) { _, existing ->
            DeadLetterAlert(
                alert = alert,
                reason = reason,
                attempts = (existing?.attempts ?: 0) + 1,
                lastFailedAt = clock.instant()
            )
        }!!

    override fun isEmpty(): Boolean = items.isEmpty()

    override fun all(): List<DeadLetterAlert> =
        items.values.sortedWith(compareByDescending<DeadLetterAlert> { it.lastFailedAt }.thenBy { it.alert.id })

    override fun remove(key: AlertKey): Boolean = items.remove(key) != null

    override fun clear() {
        items.clear()
    }
}

class InMemoryAuditStore(
    private val clock: Clock = Clock.systemUTC(),
    private val maxEntries: Int = 500
) : AuditStore {
    private val lock = ReentrantLock()
    private val seq = AtomicLong(0L)
    private val entries = ArrayDeque<AuditEvent>(maxEntries)

    override fun record(action: String, actor: String, detail: String): AuditEvent {
        val event = AuditEvent(seq.incrementAndGet(), action, actor, detail, clock.instant())
        lock.withLock {
            if (entries.size >= maxEntries) {
                entries.removeLast()
            }
            entries.addFirst(event)
        }
        return event
    }

    override fun recent(limit: Int): List<AuditEvent> {
        if (limit <= 0) return emptyList()
        return lock.withLock {
            entries.take(limit)
        }
    }

    override fun clear() {
        lock.withLock {
            entries.clear()
        }
    }
}

class ConsoleAlertSink(private val out: (String) -> Unit = { println(it) }) : AlertSink {
    override fun deliver(alert: Alert) {
        out("[ALERT ${alert.key.severity}] ${alert.message}")
    }
}
