package dev.staratlas.github.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalsCodecTest {
    @Test
    fun signalsRoundTripThroughPrimitiveStringSet() {
        val signals = mapOf(
            "category:ai" to 4.5,
            "platform:android" to 2.0,
            "category:developer-tools" to 1.5,
        )
        val encoded = encodeSignals(signals)
        assertEquals(3, encoded.size)
        assertEquals(signals, decodeSignals(encoded))
    }

    @Test
    fun zeroAndNegativeSignalsAreDropped() {
        val encoded = encodeSignals(mapOf("category:ai" to 0.0, "platform:android" to -3.0, "category:network" to 2.0))
        assertEquals(setOf("category:network=2.0"), encoded)
        assertEquals(mapOf("category:network" to 2.0), decodeSignals(encoded))
    }

    @Test
    fun malformedUnknownOrNegativeEntriesAreIgnored() {
        val decoded = decodeSignals(
            setOf(
                "category:ai=2.5",
                "not-a-tag=7.0",
                "category:network=abc",
                "platform:android=-1.0",
                "category:security=0",
                "missing-separator",
                "=5.0",
            ),
        )
        assertEquals(mapOf("category:ai" to 2.5), decoded)
        assertFalse(decoded.containsKey("category:security"))
        assertTrue(decoded.isNotEmpty())
    }
}
