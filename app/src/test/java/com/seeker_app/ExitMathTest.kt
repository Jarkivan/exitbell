package com.seeker_app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vectors: exit_math_test_vectors.json (research, 2026-12-11). */
class ExitMathTest {
    @Test fun zeroPosition() = assertNull(ExitMath.estimate(0.0, 100000.0))
    @Test fun zeroReserve() = assertNull(ExitMath.estimate(1000.0, 0.0))

    @Test fun tinyVsPool() {
        val e = ExitMath.estimate(100.0, 100000.0)!!
        assertEquals(99.800399, e.estimatedProceedsUsd, 0.001)
        assertEquals(0.199601, e.haircutPct, 0.001)
        assertEquals(0.99601197, e.postTradeMarginalPriceRatio, 0.000001)
    }

    @Test fun positionEqualsBaseSide() {
        val e = ExitMath.estimate(50000.0, 100000.0)!!
        assertEquals(25000.0, e.estimatedProceedsUsd, 0.001)
        assertEquals(50.0, e.haircutPct, 0.001)
        assertEquals(0.25, e.postTradeMarginalPriceRatio, 0.000001)
    }

    @Test fun positionEqualsTotalReserve() {
        val e = ExitMath.estimate(100000.0, 100000.0)!!
        assertEquals(33333.333333, e.estimatedProceedsUsd, 0.001)
        assertEquals(66.666667, e.haircutPct, 0.001)
        assertEquals(0.11111111, e.postTradeMarginalPriceRatio, 0.000001)
    }

    @Test fun withOnePctFee() {
        val e = ExitMath.estimate(10000.0, 100000.0, 0.01)!!
        assertEquals(8263.772955, e.estimatedProceedsUsd, 0.01)
        assertEquals(17.36227, e.haircutPct, 0.001)
    }

    @Test fun capacities() {
        assertEquals(5555.555556, ExitMath.capacityUsd(100000.0, 10.0)!!, 0.001)
        assertEquals(16666.666667, ExitMath.capacityUsd(100000.0, 25.0)!!, 0.001)
    }

    @Test fun realSnapshotContrast() {
        // Same $500: CLAUDIA pumpswap reserve vs HANS pump-fun reserve (2026-12-10 capture)
        val deep = ExitMath.estimate(500.0, 513562.8276)!!
        val thin = ExitMath.estimate(500.0, 1036.2816385377)!!
        assertEquals(499.03, deep.estimatedProceedsUsd, 0.05)
        assertEquals(254.45, thin.estimatedProceedsUsd, 0.05)
        assertTrue(ExitMath.isRough("pump-fun"))
        assertTrue(ExitMath.isRough("orca"))
        assertTrue(!ExitMath.isRough("pumpswap"))
    }

    @Test fun base58() {
        assertTrue(Base58Check.isValidAddress("7jHGjfwer6d7eMjvPuHJdxpRxsQk7TDZ7BxVyHEFpump"))
        assertTrue(!Base58Check.isValidAddress("0OIl-not-base58"))
        assertEquals(
            "7jHGjfwer6d7eMjvPuHJdxpRxsQk7TDZ7BxVyHEFpump",
            Base58Check.extract("solana:7jHGjfwer6d7eMjvPuHJdxpRxsQk7TDZ7BxVyHEFpump?amount=1")
        )
    }
}
