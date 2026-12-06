package dev.koshkavach.core.demo

import dev.koshkavach.core.dsl.budgets
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.ServiceName
import dev.koshkavach.core.model.UsageRecord
import dev.koshkavach.core.model.Usd
import dev.koshkavach.core.model.usd
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

object DemoStory {

    data class Persona(
        val name: String,
        val weight: Double,
        val monthlySpend: Double,
        val budget: Double
    ) {
        val id: ProjectId = ProjectId(name)
    }

    val personas: List<Persona> = listOf(
        Persona("club-website", 0.10, 120.0, 300.0),
        Persona("ml-lab", 0.25, 850.0, 1000.0),
        Persona("hackathon-infra", 0.25, 1200.0, 1000.0),
        Persona("research-batch", 0.20, 500.0, 1000.0),
        Persona("dev-sandbox", 0.05, 60.0, 200.0),
        Persona("placement-portal", 0.15, 300.0, 400.0)
    )

    const val SPIKE_PROJECT = "research-batch"
    const val SPIKE_FROM_DAY = 28
    const val SPIKE_FACTOR = 3.0

    @PublishedApi
    internal val services: List<Pair<ServiceName, Double>> = listOf(
        ServiceName("AmazonEC2") to 0.35,
        ServiceName("AmazonS3") to 0.10,
        ServiceName("AWSLambda") to 0.15,
        ServiceName("AmazonDynamoDB") to 0.10,
        ServiceName("AmazonRDS") to 0.12,
        ServiceName("AmazonCloudWatch") to 0.08,
        ServiceName("AmazonVPC") to 0.10
    )

    @PublishedApi
    internal val projectCumulative = cumulative(personas.map { it.weight })
    @PublishedApi
    internal val serviceCumulative = cumulative(services.map { it.second })

    val budgets: List<Budget> = budgets {
        for (persona in personas) {
            project(persona.name) { limit = persona.budget.usd }
        }
    }

    fun usage(
        month: YearMonth,
        fromDay: Int,
        toDay: Int,
        recordsPerDay: Int = 10_000,
        seed: Long = 42L
    ): Sequence<UsageRecord> = sequence {
        forEachDay(month, fromDay, toDay, recordsPerDay, seed) { day, project, service, costNanos ->
            yield(UsageRecord(day, project, service, Usd(costNanos)))
        }
    }

    inline fun forEachDay(
        month: YearMonth,
        fromDay: Int,
        toDay: Int,
        recordsPerDay: Int = 10_000,
        seed: Long = 42L,
        onRecord: (day: LocalDate, project: ProjectId, service: ServiceName, costNanos: Long) -> Unit
    ) {
        require(recordsPerDay > 0) { "recordsPerDay must be positive" }
        require(fromDay in 1..toDay) { "fromDay must be between 1 and toDay" }
        require(toDay <= month.lengthOfMonth()) { "toDay is beyond the end of the month" }

        val daysInMonth = month.lengthOfMonth()
        val basePerPersona = DoubleArray(personas.size) { idx ->
            val p = personas[idx]
            p.monthlySpend / (recordsPerDay.toDouble() * daysInMonth * p.weight)
        }

        for (day in fromDay..toDay) {
            val random = Random(seed * 1_000_003L + day)
            val date = month.atDay(day)
            val spikeActive = day >= SPIKE_FROM_DAY
            repeat(recordsPerDay) {
                val pIdx = pick(projectCumulative, random.nextDouble())
                val persona = personas[pIdx]
                val service = services[pick(serviceCumulative, random.nextDouble())].first
                var cost = basePerPersona[pIdx] * random.nextDouble(0.5, 1.5)
                if (spikeActive && persona.name == SPIKE_PROJECT) cost *= SPIKE_FACTOR
                onRecord(date, persona.id, service, Usd.of(cost).nanos)
            }
        }
    }

    @PublishedApi
    internal fun cumulative(weights: List<Double>): DoubleArray {
        var running = 0.0
        return DoubleArray(weights.size) { idx ->
            running += weights[idx]
            running
        }
    }

    @PublishedApi
    internal fun pick(cumulative: DoubleArray, draw: Double): Int {
        val target = draw * cumulative.last()
        for (i in cumulative.indices) {
            if (target <= cumulative[i]) return i
        }
        return cumulative.lastIndex
    }
}
