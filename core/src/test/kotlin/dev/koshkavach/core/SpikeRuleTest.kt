package dev.koshkavach.core

import dev.koshkavach.core.engine.SpikeRule
import dev.koshkavach.core.engine.detect
import dev.koshkavach.core.model.usd
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpikeRuleTest {
    private val rule = SpikeRule()
    private val start = LocalDate.of(2026, 12, 1)

    private fun series(vararg values: Int) =
        values.withIndex().associate { (i, v) -> start.plusDays(i.toLong()) to v.usd }

    @Test
    fun flatSeriesHasNoSpike() {
        assertTrue(rule.detect(series(100, 100, 100, 100, 100, 100, 100, 100)).isEmpty())
    }

    @Test
    fun jumpAfterEnoughHistoryIsFlagged() {
        val spikes = rule.detect(series(100, 100, 100, 100, 100, 100, 300))
        assertEquals(1, spikes.size)
        assertEquals(start.plusDays(6), spikes.single().day)
        assertEquals(3.0, spikes.single().ratio)
    }

    @Test
    fun slidingWindowDropsOldSpikesFromBaseline() {
        val spikes = rule.detect(series(500, 100, 100, 100, 100, 100, 100, 100, 300))
        assertEquals(1, spikes.size)
        assertEquals(start.plusDays(8), spikes.single().day)
        assertEquals(3.0, spikes.single().ratio)
    }

    @Test
    fun tooLittleHistoryIsIgnored() {
        assertTrue(rule.detect(series(100, 100, 500)).isEmpty())
    }

    @Test
    fun unsortedInputIsHandled() {
        val shuffled = series(100, 100, 100, 100, 100, 300).entries.shuffled().associate { it.key to it.value }
        assertEquals(1, rule.detect(shuffled).size)
    }
}
