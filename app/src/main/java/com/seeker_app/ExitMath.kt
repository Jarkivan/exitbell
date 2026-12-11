package com.seeker_app

import kotlin.math.abs

/**
 * Exit-capacity math. Constant-product approximation, balanced pool
 * (base side USD = quote side USD = reserve/2). Fee defaults to 0 because
 * CoinGecko's observed pool payload has no fee field — results are labelled
 * "before pool fees, routing and MEV" in the UI. Estimates only: no safety,
 * scam, or sell-recommendation claims anywhere in this app.
 */
data class ExitEstimate(
    val paperUsd: Double,
    val reserveUsd: Double,
    val estimatedProceedsUsd: Double,
    val haircutPct: Double,
    val postTradeMarginalPriceRatio: Double,
    val band: String,
)

object ExitMath {
    /** Null for zero/negative position or reserve ("no measurable liquidity"). */
    fun estimate(paperUsd: Double, reserveUsd: Double, feeFraction: Double = 0.0): ExitEstimate? {
        if (paperUsd <= 0.0 || reserveUsd <= 0.0 || feeFraction < 0.0 || feeFraction >= 1.0) return null
        val side = reserveUsd / 2.0
        val effective = paperUsd * (1.0 - feeFraction)
        val proceeds = side * effective / (side + effective)
        val haircut = (1.0 - proceeds / paperUsd) * 100.0
        val ratio = side / (side + effective)
        return ExitEstimate(paperUsd, reserveUsd, proceeds, haircut, ratio * ratio, band(haircut))
    }

    /** Largest paper position whose haircut stays at [maxHaircutPct] (fee = 0). */
    fun capacityUsd(reserveUsd: Double, maxHaircutPct: Double): Double? {
        if (reserveUsd <= 0.0 || maxHaircutPct <= 0.0 || maxHaircutPct >= 100.0) return null
        val h = maxHaircutPct / 100.0
        return (reserveUsd / 2.0) * h / (1.0 - h)
    }

    fun band(haircutPct: Double): String = when {
        haircutPct < 2.0 -> "You can leave quietly"
        haircutPct < 10.0 -> "Leaving costs real money"
        haircutPct < 25.0 -> "Thin door"
        haircutPct < 50.0 -> "You are a large part of this pool"
        else -> "Paper value, mostly"
    }

    /**
     * PumpSwap-style CPMM is where the simple curve is reasonable. Bonding
     * curves (pump-fun), concentrated liquidity (Orca/Raydium CLMM) and
     * unknown dexes get the rough-estimate label.
     */
    fun isRough(dexId: String): Boolean = dexId.lowercase() !in setOf("pumpswap")

    fun roughReason(dexId: String): String? = when (dexId.lowercase()) {
        "pump-fun" -> "Rough estimate — bonding curve, not a simple constant-product pool"
        "orca" -> "Rough estimate — concentrated liquidity; reserve may sit out of range"
        else -> if (isRough(dexId)) "Rough estimate — this pool type doesn't follow the simple curve" else null
    }
}

object Base58Check {
    private val alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz".toSet()
    fun isValidAddress(s: String): Boolean {
        val t = s.trim()
        return t.length in 32..44 && t.all { it in alphabet }
    }
    /** Accept a bare mint, a solana: URI, or text containing one. */
    fun extract(input: String): String? {
        val cleaned = input.trim().removePrefix("solana:").substringBefore('?').substringBefore('/')
        if (isValidAddress(cleaned)) return cleaned
        return Regex("[1-9A-HJ-NP-Za-km-z]{32,44}").find(input)?.value?.takeIf { isValidAddress(it) }
    }
}

fun fmtUsd(v: Double): String = when {
    abs(v) >= 1_000_000 -> "$%.2fM".format(v / 1_000_000)
    abs(v) >= 10_000 -> "$%,.0f".format(v)
    abs(v) >= 100 -> "$%,.0f".format(v)
    abs(v) >= 1 -> "$%.2f".format(v)
    else -> "$%.4f".format(v)
}

fun fmtPrice(v: Double): String = when {
    v >= 1 -> "$%.4f".format(v)
    v >= 0.001 -> "$%.6f".format(v)
    else -> "$%.8f".format(v)
}
