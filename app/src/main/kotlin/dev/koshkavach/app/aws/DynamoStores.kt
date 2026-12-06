package dev.koshkavach.app.aws

import dev.koshkavach.core.model.*
import dev.koshkavach.core.port.*
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import java.time.YearMonth
import java.util.PriorityQueue
import java.time.format.DateTimeFormatterBuilder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import software.amazon.awssdk.services.dynamodb.DynamoDbClient
import software.amazon.awssdk.services.dynamodb.model.*
import software.amazon.awssdk.services.sns.SnsClient

private fun text(value: String): AttributeValue = AttributeValue.builder().s(value).build()
private fun number(value: Long): AttributeValue = AttributeValue.builder().n(value.toString()).build()
private fun Map<String, AttributeValue>.string(name: String) = getValue(name).s()
private fun Map<String, AttributeValue>.long(name: String) = getValue(name).n().toLong()

// Fixed-size keys prevent a valid project name from overflowing alert index/DLQ key limits.
private fun storageKey(value: String): String = HexFormat.of().formatHex(
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)))

class DynamoTable(val client: DynamoDbClient, val name: String, private val pageSize: Int = 100) {
    init { require(pageSize > 0) }
    fun key(partition: String, sort: String) = mapOf("pk" to text(partition), "sk" to text(sort))
    fun get(partition: String, sort: String): Map<String, AttributeValue> =
        client.getItem { it.tableName(name).key(key(partition, sort)).consistentRead(true) }.item()

    fun entries(partition: String, descending: Boolean = false, pageLimit: Int = pageSize): Sequence<Map<String, AttributeValue>> {
        val request = QueryRequest.builder().tableName(name).keyConditionExpression("pk = :pk")
            .expressionAttributeValues(mapOf(":pk" to text(partition))).consistentRead(true)
            .scanIndexForward(!descending).limit(minOf(pageLimit, pageSize)).build()
        return client.queryPaginator(request).asSequence().flatMap { it.items().asSequence() }
    }

    fun records(partition: String, limit: Int = Int.MAX_VALUE, descending: Boolean = false): List<Map<String, AttributeValue>> =
        if (limit <= 0) emptyList() else entries(partition, descending, limit).take(limit).toList()

    fun remove(partition: String, sort: String): Boolean = client.deleteItem {
        it.tableName(name).key(key(partition, sort)).returnValues(ReturnValue.ALL_OLD)
    }.hasAttributes()

    fun clear(partition: String) {
        // Read the keys first; deleting never changes pagination while pages are being collected.
        records(partition).forEach { remove(partition, it.string("sk")) }
    }
}

@Serializable
internal data class StoredAlert(
    val project: String, val month: String, val severity: String, val message: String,
    val spendNanos: Long, val limitNanos: Long, val raisedAt: String
) {
    fun domain() = Alert(AlertKey(ProjectId(project), YearMonth.parse(month), Severity.valueOf(severity)),
        message, Usd(spendNanos), Usd(limitNanos), Instant.parse(raisedAt))
    companion object {
        fun from(alert: Alert) = StoredAlert(alert.key.project.value, alert.key.month.toString(), alert.key.severity.name,
            alert.message, alert.spend.nanos, alert.limit.nanos, alert.raisedAt.toString())
    }
}

object AlertCodec {
    private val json = Json
    fun encode(alert: Alert): String {
        val payload = json.encodeToString(StoredAlert.serializer(), StoredAlert.from(alert))
        require(payload.toByteArray(Charsets.UTF_8).size <= 262_144) { "Alert exceeds the configured SNS topic's default payload limit" }
        return payload
    }
    fun decode(payload: String): Alert = json.decodeFromString(StoredAlert.serializer(), payload).domain()
}

class DynamoBudgets(private val table: DynamoTable) : BudgetRepository {
    private fun budget(item: Map<String, AttributeValue>) = Budget(ProjectId(item.string("project")),
        Usd(item.long("limitNanos")), Thresholds(item.long("warn").toInt(), item.long("critical").toInt()))
    override fun all(): List<Budget> = table.records("BUDGET").map(::budget).sortedBy { it.project }
    override fun find(project: ProjectId): Budget? = table.get("BUDGET", storageKey(project.value)).takeIf { it.isNotEmpty() }?.let(::budget)
    override fun save(budget: Budget) {
        val item = table.key("BUDGET", storageKey(budget.project.value)) + mapOf(
            "project" to text(budget.project.value),
            "limitNanos" to number(budget.monthlyLimit.nanos), "warn" to number(budget.thresholds.warnPercent.toLong()),
            "critical" to number(budget.thresholds.criticalPercent.toLong()))
        table.client.putItem { it.tableName(table.name).item(item) }
    }
    override fun delete(project: ProjectId): Boolean = table.remove("BUDGET", storageKey(project.value))
}

class DynamoAlerts(private val table: DynamoTable) : AlertStore {
    private val timestamp = DateTimeFormatterBuilder().appendInstant(9).toFormatter()
    private fun id(key: AlertKey) = storageKey("${key.project}#${key.month}#${key.severity}")
    override fun contains(key: AlertKey): Boolean = table.get("ALERTKEY", id(key)).isNotEmpty()
    override fun tryRecord(alert: Alert): Boolean {
        val payload = mapOf("payload" to text(AlertCodec.encode(alert)))
        val marker = Put.builder().tableName(table.name).item(table.key("ALERTKEY", storageKey(alert.id)) + payload)
            .conditionExpression("attribute_not_exists(pk)").build()
        val recent = Put.builder().tableName(table.name)
            .item(table.key("ALERT", "${timestamp.format(alert.raisedAt)}#${storageKey(alert.id)}") + payload).build()
        return try {
            table.client.transactWriteItems { it.transactItems(
                TransactWriteItem.builder().put(marker).build(), TransactWriteItem.builder().put(recent).build()) }
            true
        } catch (e: TransactionCanceledException) {
            if (e.cancellationReasons().any { it.code() == "ConditionalCheckFailed" }) false else throw e
        }
    }
    override fun recent(limit: Int): List<Alert> {
        if (limit <= 0) return emptyList()
        val order = compareByDescending<Alert> { it.raisedAt }.thenBy { it.id }
        val result = PriorityQueue(minOf(limit, 64), order.reversed())
        // Read the boundary's entire timestamp group so ties retain the port's ascending-ID order.
        for (item in table.entries("ALERT", true, minOf(limit, 100))) {
            val alert = AlertCodec.decode(item.string("payload"))
            if (result.size >= limit && alert.raisedAt < result.peek().raisedAt) break
            if (result.size < limit) result.add(alert)
            else if (order.compare(alert, result.peek()) < 0) {
                result.poll()
                result.add(alert)
            }
        }
        return result.sortedWith(order)
    }

    override fun clear() {
        table.clear("ALERT")
        table.clear("ALERTKEY")
    }
}

class DynamoDeadLetters(private val table: DynamoTable) : DeadLetterStore {
    private fun id(key: AlertKey) = storageKey("${key.project}#${key.month}#${key.severity}")
    private fun entry(item: Map<String, AttributeValue>) = DeadLetterAlert(AlertCodec.decode(item.string("payload")),
        item.string("reason"), item.long("attempts").toInt(), Instant.parse(item.string("failedAt")))
    override fun enqueue(alert: Alert, reason: String): DeadLetterAlert {
        val result = table.client.updateItem {
            it.tableName(table.name).key(table.key("DLQ", storageKey(alert.id)))
                .updateExpression("SET #payload = :payload, #reason = :reason, #failed = :at ADD #attempts :one")
                .expressionAttributeNames(mapOf("#payload" to "payload", "#reason" to "reason", "#failed" to "failedAt", "#attempts" to "attempts"))
                .expressionAttributeValues(mapOf(":payload" to text(AlertCodec.encode(alert)), ":reason" to text(reason),
                    ":at" to text(Instant.now().toString()), ":one" to number(1)))
                .returnValues(ReturnValue.ALL_NEW)
        }
        return entry(result.attributes())
    }
    override fun all(): List<DeadLetterAlert> = table.records("DLQ").map(::entry)
        .sortedWith(compareByDescending<DeadLetterAlert> { it.lastFailedAt }.thenBy { it.alert.id })
    override fun isEmpty(): Boolean = table.records("DLQ", 1).isEmpty()
    override fun remove(key: AlertKey): Boolean = table.remove("DLQ", id(key))
    override fun clear() = table.clear("DLQ")
}

class DynamoAudit(private val table: DynamoTable) : AuditStore {
    override fun record(action: String, actor: String, detail: String): AuditEvent {
        val sequence = table.client.updateItem {
            it.tableName(table.name).key(table.key("COUNTER", "AUDIT")).updateExpression("ADD #seq :one")
                .expressionAttributeNames(mapOf("#seq" to "seq"))
                .expressionAttributeValues(mapOf(":one" to number(1))).returnValues(ReturnValue.UPDATED_NEW)
        }.attributes().long("seq")
        val event = AuditEvent(sequence, action, actor, detail, Instant.now())
        table.client.putItem {
            it.tableName(table.name).item(table.key("AUDIT", sequence.toString().padStart(20, '0')) + mapOf(
                "id" to number(sequence), "action" to text(action), "actor" to text(actor), "detail" to text(detail),
                "at" to text(event.at.toString())))
        }
        return event
    }
    override fun recent(limit: Int): List<AuditEvent> = table.records("AUDIT", limit, true).map {
        AuditEvent(it.long("id"), it.string("action"), it.string("actor"), it.string("detail"), Instant.parse(it.string("at")))
    }
    override fun clear() = table.clear("AUDIT")
}

class SnsAlertSink(private val client: SnsClient, private val topicArn: String) : AlertSink {
    override fun deliver(alert: Alert) {
        val payload = AlertCodec.encode(alert)
        client.publish { it.topicArn(topicArn).message(payload) }
    }
}
