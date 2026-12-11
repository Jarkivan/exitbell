package com.seeker_app

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class DataMode { PROXY_LIVE, KEYLESS_PRICE, BUNDLED_SNAPSHOT }

data class Pool(
    val mint: String,
    val poolName: String,
    val symbol: String,
    val poolAddress: String,
    val dexId: String,
    val priceUsd: Double,
    val reserveInUsd: Double,
    val volumeH24: Double?,
    val changeH24Pct: Double?,
    val poolCreatedAt: String?,
    val buysH24: Long?,
    val sellsH24: Long?,
    val mode: DataMode,
    val asOf: String,
)

data class Snapshot(val capturedAt: String, val pools: List<Pool>)

object SnapshotLoader {
    fun load(context: Context): Snapshot {
        val text = context.assets.open("fallback_snapshot.json").bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        val captured = root.optString("capturedAt")
        val arr = root.getJSONArray("tokens")
        val pools = (0 until arr.length()).map { i ->
            val t = arr.getJSONObject(i)
            val tx = t.optJSONObject("transactionsH24")
            Pool(
                mint = t.getString("mint"),
                poolName = t.optString("poolName"),
                symbol = t.optString("symbolHint", "?"),
                poolAddress = t.optString("poolAddress"),
                dexId = t.optString("dexId"),
                priceUsd = t.optString("priceUsd").toDoubleOrNull() ?: 0.0,
                reserveInUsd = t.optString("reserveInUsd").toDoubleOrNull() ?: 0.0,
                volumeH24 = t.optString("volumeUsdH24").toDoubleOrNull(),
                changeH24Pct = t.optString("priceChangeH24Pct").toDoubleOrNull(),
                poolCreatedAt = t.optString("poolCreatedAt").ifBlank { null },
                buysH24 = tx?.optLong("buys"),
                sellsH24 = tx?.optLong("sells"),
                mode = DataMode.BUNDLED_SNAPSHOT,
                asOf = captured,
            )
        }
        return Snapshot(captured, pools)
    }
}

class NetException(val code: Int, message: String) : Exception(message)

object Net {
    private fun request(url: String, method: String = "GET", body: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 8_000
        c.readTimeout = 10_000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "ExitBell/1.0 Android")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw NetException(code, "HTTP $code")
        return text
    }

    /**
     * Keyless CoinGecko simple price for ONE mint (verified 2026-12-11:
     * 1 contract address/call without a key; no key exists in this app).
     * Price only — pool reserves need the configured proxy.
     */
    fun keylessPrice(mint: String): Double {
        val q = URLEncoder.encode(mint, "UTF-8")
        val text = request(
            "https://api.coingecko.com/api/v3/simple/token_price/solana" +
                "?contract_addresses=$q&vs_currencies=usd"
        )
        val obj = JSONObject(text).optJSONObject(mint)
            ?: throw NetException(404, "CoinGecko has no price for this mint")
        return obj.getDouble("usd")
    }

    /** Live pools via the user's own allowlisted proxy (see proxy/ in repo). */
    fun proxyPools(proxyBase: String, mint: String, asOf: String): List<Pool> {
        val base = proxyBase.trim().trimEnd('/')
        val text = request(
            "$base/onchain/networks/solana/tokens/$mint/pools?include=base_token,quote_token,dex"
        )
        val data = JSONObject(text).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val p = data.getJSONObject(i)
            val a = p.optJSONObject("attributes") ?: return@mapNotNull null
            val rel = p.optJSONObject("relationships")
            val dex = rel?.optJSONObject("dex")?.optJSONObject("data")?.optString("id") ?: "unknown"
            val reserve = a.optString("reserve_in_usd").toDoubleOrNull() ?: 0.0
            if (reserve <= 0.0) return@mapNotNull null
            val name = a.optString("name", "Pool")
            Pool(
                mint = mint,
                poolName = name,
                symbol = name.substringBefore(" /").trim().ifBlank { "?" },
                poolAddress = a.optString("address"),
                dexId = dex,
                priceUsd = a.optString("base_token_price_usd").toDoubleOrNull() ?: 0.0,
                reserveInUsd = reserve,
                volumeH24 = a.optJSONObject("volume_usd")?.optString("h24")?.toDoubleOrNull(),
                changeH24Pct = a.optJSONObject("price_change_percentage")?.optString("h24")?.toDoubleOrNull(),
                poolCreatedAt = a.optString("pool_created_at").ifBlank { null },
                buysH24 = a.optJSONObject("transactions")?.optJSONObject("h24")?.optLong("buys"),
                sellsH24 = a.optJSONObject("transactions")?.optJSONObject("h24")?.optLong("sells"),
                mode = DataMode.PROXY_LIVE,
                asOf = asOf,
            )
        }.sortedByDescending { it.reserveInUsd }
    }

    data class Holding(val mint: String, val uiAmount: String, val decimals: Int)

    /** Read-only Solana JSON-RPC. Public RPC is rate-limited; URL is configurable. */
    fun holdings(rpcUrl: String, wallet: String): List<Holding> {
        val programs = listOf(
            "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA", // SPL Token
            "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb", // Token-2022
        )
        val out = mutableListOf<Holding>()
        for (program in programs) {
            val body = """{"jsonrpc":"2.0","id":1,"method":"getTokenAccountsByOwner","params":["$wallet",{"programId":"$program"},{"encoding":"jsonParsed","commitment":"confirmed"}]}"""
            val root = JSONObject(request(rpcUrl.trim(), "POST", body))
            val values = root.optJSONObject("result")?.optJSONArray("value") ?: continue
            for (i in 0 until values.length()) {
                val info = values.getJSONObject(i)
                    .optJSONObject("account")?.optJSONObject("data")
                    ?.optJSONObject("parsed")?.optJSONObject("info") ?: continue
                val amt = info.optJSONObject("tokenAmount") ?: continue
                val ui = amt.optString("uiAmountString", "0")
                if ((ui.toDoubleOrNull() ?: 0.0) > 0.0) {
                    out += Holding(info.optString("mint"), ui, amt.optInt("decimals"))
                }
            }
        }
        return out
    }
}

/** Local persistence: watchlist, settings, alert threshold. No accounts, no tracking. */
class Store(context: Context) {
    private val p = context.getSharedPreferences("exitbell", Context.MODE_PRIVATE)
    var watchlist: List<String>
        get() = p.getString("watchlist", "")!!.split(",").filter { it.isNotBlank() }
        set(v) = p.edit().putString("watchlist", v.distinct().joinToString(",")).apply()
    var proxyUrl: String
        get() = p.getString("proxyUrl", "")!!
        set(v) = p.edit().putString("proxyUrl", v.trim()).apply()
    var rpcUrl: String
        get() = p.getString("rpcUrl", "https://api.mainnet-beta.solana.com")!!
        set(v) = p.edit().putString("rpcUrl", v.trim()).apply()
    var alertHaircutPct: Float
        get() = p.getFloat("alertHaircut", 25f)
        set(v) = p.edit().putFloat("alertHaircut", v).apply()
    var alertsOn: Boolean
        get() = p.getBoolean("alertsOn", false)
        set(v) = p.edit().putBoolean("alertsOn", v).apply()
    var positionUsd: Float
        get() = p.getFloat("position", 500f)
        set(v) = p.edit().putFloat("position", v).apply()
}
