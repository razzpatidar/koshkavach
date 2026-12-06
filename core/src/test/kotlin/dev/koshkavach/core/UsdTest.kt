package dev.koshkavach.core

import dev.koshkavach.core.model.Usd
import dev.koshkavach.core.model.total
import dev.koshkavach.core.model.usd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UsdTest {

    @Test
    fun convertsDollarsToNanosWithoutDrift() {
        assertEquals(2_857_550L, Usd.of(0.00285755).nanos)
    }

    @Test
    fun addsAndComputesPercentExactly() {
        val sum = 850.usd + 150.usd
        assertEquals(100.0, sum.percentOf(1000.usd))
    }

    @Test
    fun formatsWithThousandsSeparator() {
        assertEquals("$1,234.50", 1234.5.usd.toString())
    }

    @Test
    fun comparesAndTotals() {
        assertTrue(5.usd < 6.usd)
        assertEquals(10.usd, listOf(4.usd, 6.usd).total())
    }

    @Test
    fun scalesAndDivides() {
        assertEquals(30.usd, 10.usd * 3.0)
        assertEquals(5.usd, 10.usd / 2)
    }
}
