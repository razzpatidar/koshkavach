package dev.koshkavach.core.dsl

import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.Thresholds
import dev.koshkavach.core.model.Usd

@DslMarker
annotation class BudgetDsl

@BudgetDsl
class BudgetSpec(private val project: ProjectId) {
    var limit: Usd = Usd.ZERO
    var warnAt: Int = 80
    var criticalAt: Int = 100

    internal fun build(): Budget = Budget(project, limit, Thresholds(warnAt, criticalAt))
}

@BudgetDsl
class BudgetBook {
    private val items = mutableListOf<Budget>()

    fun project(name: String, block: BudgetSpec.() -> Unit) {
        items += BudgetSpec(ProjectId(name)).apply(block).build()
    }

    internal fun build(): List<Budget> = items.toList()
}

fun budgets(block: BudgetBook.() -> Unit): List<Budget> = BudgetBook().apply(block).build()
