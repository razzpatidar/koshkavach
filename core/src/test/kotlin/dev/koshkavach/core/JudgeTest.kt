package dev.koshkavach.core

import dev.koshkavach.core.engine.Verdict
import dev.koshkavach.core.engine.judge
import dev.koshkavach.core.model.Budget
import dev.koshkavach.core.model.ProjectId
import dev.koshkavach.core.model.Severity
import dev.koshkavach.core.model.Thresholds
import dev.koshkavach.core.model.usd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class JudgeTest {
    private val budget = Budget(ProjectId("p"), 1000.usd)

    @Test
    fun belowWarnIsHealthy() {
        assertEquals(Verdict.Healthy, judge(799.99.usd, budget))
    }

    @Test
    fun exactlyWarnIsWarning() {
        val verdict = judge(800.usd, budget)
        assertIs<Verdict.Warning>(verdict)
        assertEquals(80.0, verdict.percentUsed)
    }

    @Test
    fun exactlyLimitIsBreachWithZeroOverage() {
        val verdict = judge(1000.usd, budget)
        assertIs<Verdict.Breach>(verdict)
        assertEquals(0.usd, verdict.overage)
        assertEquals(Severity.CRITICAL, verdict.severity)
    }

    @Test
    fun overLimitReportsOverage() {
        val verdict = judge(1200.usd, budget)
        assertIs<Verdict.Breach>(verdict)
        assertEquals(200.usd, verdict.overage)
    }

    @Test
    fun missingBudgetIsUnbudgeted() {
        assertEquals(Verdict.Unbudgeted, judge(5.usd, null))
    }

    @Test
    fun customThresholdsAreHonoured() {
        val strict = Budget(ProjectId("p"), 100.usd, Thresholds(50, 90))
        assertIs<Verdict.Warning>(judge(60.usd, strict))
        assertIs<Verdict.Breach>(judge(95.usd, strict))
    }

    @Test
    fun invalidInputsAreRejected() {
        assertFailsWith<IllegalArgumentException> { Thresholds(90, 80) }
        assertFailsWith<IllegalArgumentException> { Budget(ProjectId("p"), 0.usd) }
        assertFailsWith<IllegalArgumentException> { ProjectId("  ") }
    }
}
