package dev.koshkavach.core

import dev.koshkavach.core.dsl.budgets
import dev.koshkavach.core.model.usd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BudgetDslTest {

    @Test
    fun buildsBudgetsWithDefaults() {
        val list = budgets {
            project("a") { limit = 500.usd }
            project("b") {
                limit = 80.usd
                warnAt = 60
                criticalAt = 90
            }
        }
        assertEquals(2, list.size)
        assertEquals(80, list[0].thresholds.warnPercent)
        assertEquals(60, list[1].thresholds.warnPercent)
        assertEquals(90, list[1].thresholds.criticalPercent)
    }

    @Test
    fun rejectsMissingLimit() {
        assertFailsWith<IllegalArgumentException> { budgets { project("x") { } } }
    }
}
