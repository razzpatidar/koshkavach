package dev.koshkavach.core

import dev.koshkavach.core.memory.InMemoryAlertStore
import dev.koshkavach.core.memory.InMemoryDeadLetterStore
import dev.koshkavach.core.model.*
import java.time.Instant
import java.time.YearMonth
import kotlin.test.*

class RecentAlertsTest {
    // traces: REQ-ALERT-001
    @Test
    fun boundedRecentSelectionPreservesOrderAndLimits() {
        val store = InMemoryAlertStore()
        val alerts = (0..100).map {
            Alert(AlertKey(ProjectId("p$it"), YearMonth.of(2026, 12), Severity.WARN), "test", 1.usd, 2.usd, Instant.ofEpochSecond((it % 7).toLong()))
        }
        alerts.reversed().forEach { store.tryRecord(it) }
        val ordered = alerts.sortedWith(compareByDescending<Alert> { it.raisedAt }.thenBy { it.id })
        for (limit in listOf(-1, 0, 1, 20, 101, Int.MAX_VALUE)) {
            assertEquals(ordered.take(limit.coerceAtLeast(0)), store.recent(limit))
        }
        val dlq = InMemoryDeadLetterStore()
        assertTrue(dlq.isEmpty())
        dlq.enqueue(alerts.first(), "outage")
        assertFalse(dlq.isEmpty())
        dlq.remove(alerts.first().key)
        assertTrue(dlq.isEmpty())
    }
}
