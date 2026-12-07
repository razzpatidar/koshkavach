package dev.koshkavach.core.port

import dev.koshkavach.core.model.Alert
import dev.koshkavach.core.model.AlertKey
import dev.koshkavach.core.model.AuditEvent
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.DeadLetterAlert
import dev.koshkavach.core.model.ProjectId

interface BudgetRepository {
    fun all(): List<Budget>
    fun find(project: ProjectId): Budget?
    fun save(budget: Budget)
    fun delete(project: ProjectId): Boolean
}

interface AlertStore {
    fun contains(key: AlertKey): Boolean
    fun tryRecord(alert: Alert): Boolean
    fun recent(limit: Int): List<Alert>
    fun clear()
}

interface DeadLetterStore {
    fun enqueue(alert: Alert, reason: String): DeadLetterAlert
    fun all(): List<DeadLetterAlert>
    fun isEmpty(): Boolean = all().isEmpty()
    fun remove(key: AlertKey): Boolean
    fun clear()
}

interface AuditStore {
    fun record(action: String, actor: String, detail: String): AuditEvent
    fun recent(limit: Int): List<AuditEvent>
    fun clear()
}

fun interface AlertSink {
    fun deliver(alert: Alert)
}
