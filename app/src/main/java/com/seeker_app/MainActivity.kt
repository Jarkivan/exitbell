package com.seeker_app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.seeker_app.ui.theme.SeekerAppTheme
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

private val Bell = Color(0xFFFFC24B)
private val Mint = Color(0xFF2EE6A8)
private val Danger = Color(0xFFFF6B6B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SeekerAppTheme {
                val viewModel: MainViewModel = viewModel()
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ExitBellScreen(
                        state = state,
                        onConnect = { viewModel.connect(this) },
                        onSignMessage = { viewModel.signMessage(this, "ExitBell sign-in proof — no transaction, no transfer.") },
                        onDisconnect = { viewModel.disconnect() },
                        modifier = Modifier.padding(innerPadding),
                    )
                }
                // Template wallet flow, preserved: Seeker Connect dialogs on top.
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }
}

private fun notify(context: Context, title: String, text: String) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.createNotificationChannel(
        NotificationChannel("exitbell", "ExitBell alerts", NotificationManager.IMPORTANCE_DEFAULT)
    )
    val n = NotificationCompat.Builder(context, "exitbell")
        .setSmallIcon(android.R.drawable.ic_dialog_alert)
        .setContentTitle(title).setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setAutoCancel(true).build()
    nm.notify(42, n)
}

@Composable
fun ExitBellScreen(
    state: WalletUiState,
    onConnect: () -> Unit,
    onSignMessage: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val scope = rememberCoroutineScope()
    val store = remember { Store(context) }
    val snapshot = remember { SnapshotLoader.load(context) }
    val pools = remember { mutableStateListOf<Pool>().apply { addAll(snapshot.pools) } }
    var selectedMint by remember { mutableStateOf(snapshot.pools.firstOrNull()?.mint ?: "") }
    var position by remember { mutableStateOf(store.positionUsd) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val livePrices = remember { mutableStateMapOf<String, String>() }
    val priceCacheAt = remember { mutableStateMapOf<String, Long>() }
    var watchlist by remember { mutableStateOf(store.watchlist) }
    var mintInput by remember { mutableStateOf("") }
    var proxyUrl by remember { mutableStateOf(store.proxyUrl) }
    var rpcUrl by remember { mutableStateOf(store.rpcUrl) }
    var alertsOn by remember { mutableStateOf(store.alertsOn) }
    var alertPct by remember { mutableStateOf(store.alertHaircutPct) }
    var holdings by remember { mutableStateOf<List<Net.Holding>>(emptyList()) }
    var holdingsNote by remember { mutableStateOf<String?>(null) }
    val selected = pools.firstOrNull { it.mint == selectedMint } ?: pools.firstOrNull()

    fun checkAlert(pool: Pool?, source: String) {
        if (!alertsOn || pool == null) return
        val est = ExitMath.estimate(position.toDouble(), pool.reserveInUsd) ?: return
        if (est.haircutPct >= alertPct) {
            notify(
                context, "ExitBell: ${pool.symbol} door is thin",
                "Estimated haircut %.0f%% on %s (%s, before fees). %s."
                    .format(est.haircutPct, fmtUsd(position.toDouble()), source, est.band)
            )
            status = "Alert sent: ${pool.symbol} haircut %.0f%% ≥ %.0f%% threshold.".format(est.haircutPct, alertPct)
        }
    }

    fun refreshSelected() {
        val pool = selected ?: return
        val now = System.currentTimeMillis()
        if (proxyUrl.isBlank() && now - (priceCacheAt[pool.mint] ?: 0L) < 60_000) {
            status = "Keyless CoinGecko price cached (<60s) — not hammering the API."
            return
        }
        busy = true
        scope.launch {
            try {
                if (proxyUrl.isNotBlank()) {
                    val live = withContext(Dispatchers.IO) {
                        Net.proxyPools(proxyUrl, pool.mint, Instant.now().toString())
                    }
                    if (live.isEmpty()) status = "Proxy returned no pools for this mint. Snapshot still shown."
                    else {
                        pools.removeAll { it.mint == pool.mint }
                        pools.add(0, live.first()) // best single pool, reserves never summed
                        status = "Live pool reserve via your proxy · Data by CoinGecko API"
                        checkAlert(live.first(), "live proxy data")
                    }
                } else {
                    val price = withContext(Dispatchers.IO) { Net.keylessPrice(pool.mint) }
                    priceCacheAt[pool.mint] = now
                    livePrices[pool.mint] =
                        "Live price ${fmtPrice(price)} (keyless CoinGecko, ${Instant.now()}) · " +
                        "pool reserve below is still the ${snapshot.capturedAt} snapshot — " +
                        "configure a proxy for live reserves. Not blended into one number."
                    status = "Live price refreshed. Reserve remains labelled snapshot."
                    checkAlert(pool, "snapshot reserve, live price checked")
                }
            } catch (e: NetException) {
                status = when (e.code) {
                    429 -> "CoinGecko rate limit (429). Stopping — snapshot shown, try again later."
                    401 -> "That endpoint needs a key (401). No key is in this app; use your proxy."
                    else -> "Refresh failed (${e.message}). Offline snapshot still shown."
                }
            } catch (e: Exception) {
                status = "Offline or network error. Snapshot still shown — never blank."
            } finally { busy = false }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("🔔 ExitBell", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Bell)
            Text(
                "Paper value is not exit value. See what a Solana long-tail position " +
                    "might actually fetch if you sold it all at once into one pool.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "OFFLINE SNAPSHOT · Data by CoinGecko API · captured ${snapshot.capturedAt}",
                style = MaterialTheme.typography.labelLarge, color = Mint, fontWeight = FontWeight.Bold,
            )
            Text(
                "Long-tail pools age in hours. Snapshot numbers are real but stale; " +
                    "live price is one tap below, live reserves need your proxy.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Bell) }
        }

        item { // Wallet — template MWA / Seeker Connect flow
            SectionCard("Wallet · Seeker Connect / Mobile Wallet Adapter") {
                if (state.address == null) {
                    Text("Connect to see your address and (optionally) your real holdings. Signing is a message proof only — never a trade or transfer.")
                    SeekerConnectButton(onClick = onConnect, enabled = !state.isLoading)
                } else {
                    Text("Connected: ${state.address.take(6)}…${state.address.takeLast(6)}", fontWeight = FontWeight.Bold)
                    Text(state.address, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onSignMessage, enabled = !state.isLoading) { Text("Sign message") }
                        OutlinedButton(onClick = onDisconnect, enabled = !state.isLoading) { Text("Disconnect") }
                    }
                    OutlinedButton(onClick = {
                        busy = true
                        scope.launch {
                            try {
                                holdings = withContext(Dispatchers.IO) { Net.holdings(rpcUrl, state.address) }
                                holdingsNote = if (holdings.isEmpty())
                                    "No SPL / Token-2022 balances found for this wallet (Fake Wallet is usually empty — the slider demo below needs no holdings)."
                                else "${holdings.size} token balance(s) via Solana RPC. Tap a mint in Watchlist to inspect its pool."
                            } catch (e: Exception) {
                                holdingsNote = "Solana RPC unavailable or timed out. Demo does not depend on it; try another RPC URL in Settings."
                            } finally { busy = false }
                        }
                    }) { Text("Load my holdings (Solana RPC)") }
                    holdingsNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    holdings.take(12).forEach { h ->
                        Text(
                            "${h.mint.take(6)}…${h.mint.takeLast(4)}  ·  ${h.uiAmount}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable { mintInput = h.mint },
                        )
                    }
                }
                state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }

        item {
            SectionCard("Hypothetical position") {
                Text(fmtUsd(position.toDouble()), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Bell)
                Slider(
                    value = position,
                    onValueChange = { position = it; store.positionUsd = it },
                    valueRange = 100f..10_000f,
                )
                Text(
                    "Same dollars, different doors: compare the haircut across pools. " +
                        "Single-pool estimate, before pool fees, routing and MEV. " +
                        "A router splitting across pools could do better.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        items(pools, key = { it.poolAddress + it.mode }) { pool ->
            val est = ExitMath.estimate(position.toDouble(), pool.reserveInUsd)
            val isSel = pool.mint == selectedMint
            Card(
                modifier = Modifier.fillMaxWidth().clickable { selectedMint = pool.mint },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSel) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surface
                ),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(pool.poolName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text(pool.dexId, color = Mint, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(
                        "Reserve ${fmtUsd(pool.reserveInUsd)} · price ${fmtPrice(pool.priceUsd)}" +
                            (pool.volumeH24?.let { " · 24h vol ${fmtUsd(it)}" } ?: "") +
                            (pool.changeH24Pct?.let { " · 24h %+.1f%%".format(it) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (est == null) {
                        Text("No measurable liquidity.", color = Danger, fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            "${fmtUsd(position.toDouble())} paper → est. ${fmtUsd(est.estimatedProceedsUsd)}  (−%.1f%%)"
                                .format(est.haircutPct),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (est.haircutPct >= 25) Danger else if (est.haircutPct >= 10) Bell else Mint,
                        )
                        Text("“${est.band}” · capacity at 10% haircut: ${ExitMath.capacityUsd(pool.reserveInUsd, 10.0)?.let { fmtUsd(it) } ?: "—"}")
                        if (position > pool.reserveInUsd) {
                            Text("Your paper value is larger than the whole pool.", color = Danger, fontWeight = FontWeight.Bold)
                        }
                        if (pool.reserveInUsd < 5_000) Text("Reserve under $5k.", style = MaterialTheme.typography.bodySmall)
                        ExitMath.roughReason(pool.dexId)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = Bell)
                        }
                    }
                    Text(
                        when (pool.mode) {
                            DataMode.BUNDLED_SNAPSHOT -> "Snapshot ${pool.asOf} · Data by CoinGecko API"
                            DataMode.PROXY_LIVE -> "Live via proxy ${pool.asOf} · Data by CoinGecko API"
                            DataMode.KEYLESS_PRICE -> "Keyless price · Data by CoinGecko API"
                        } + (pool.poolCreatedAt?.let { " · pool created $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    livePrices[pool.mint]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Mint) }
                    if (isSel) {
                        Button(onClick = { refreshSelected() }, enabled = !busy) {
                            Text(if (proxyUrl.isBlank()) "Refresh live price (CoinGecko, no key)" else "Refresh live pool (proxy)")
                        }
                    }
                }
            }
        }

        item {
            SectionCard("Check any mint · watchlist") {
                Text("Paste a mint address or a solana: URI (e.g. copied from a QR scanner). Base58-validated before any call.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(mintInput, { mintInput = it }, label = { Text("Mint address") }, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    val mint = Base58Check.extract(mintInput)
                    if (mint == null) { status = "That doesn't look like a Solana mint address."; return@Button }
                    watchlist = (watchlist + mint).distinct(); store.watchlist = watchlist
                    busy = true
                    scope.launch {
                        try {
                            if (proxyUrl.isNotBlank()) {
                                val live = withContext(Dispatchers.IO) { Net.proxyPools(proxyUrl, mint, Instant.now().toString()) }
                                if (live.isNotEmpty()) {
                                    pools.removeAll { it.mint == mint }; pools.add(0, live.first())
                                    selectedMint = mint; status = "Live pool loaded via proxy · Data by CoinGecko API"
                                } else status = "Added to watchlist. Proxy found no pools for this mint."
                            } else {
                                val price = withContext(Dispatchers.IO) { Net.keylessPrice(mint) }
                                status = "Added to watchlist. Keyless CoinGecko price ${fmtPrice(price)} — pool reserve needs a proxy (Settings)."
                            }
                        } catch (e: Exception) {
                            status = "Added to watchlist. Live check failed (${e.message}); snapshot demo still works."
                        } finally { busy = false }
                    }
                }, enabled = !busy) { Text("Add + check mint") }
                watchlist.forEach { mint ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${mint.take(8)}…${mint.takeLast(6)}", Modifier.clickable { mintInput = mint })
                        Text("remove", color = Danger, modifier = Modifier.clickable {
                            watchlist = watchlist - mint; store.watchlist = watchlist
                        })
                    }
                }
            }
        }

        item {
            SectionCard("Local alert") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notify me on refresh", Modifier.weight(1f))
                    Switch(alertsOn, { on ->
                        alertsOn = on; store.alertsOn = on
                        if (on && Build.VERSION.SDK_INT >= 33 &&
                            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) activity?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
                    })
                }
                Text("When the selected pool's estimated haircut is at least %.0f%% for my position.".format(alertPct))
                Slider(alertPct, { alertPct = it; store.alertHaircutPct = it }, valueRange = 2f..75f)
                Text("Checked when you refresh — no background price hammering, no fake alerts from stale data without a label.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    if (!alertsOn) { alertsOn = true; store.alertsOn = true }
                    checkAlert(selected, "labelled data shown on screen")
                    if (status == null) status = "Checked: below threshold, no alert."
                }) { Text("Check alert now") }
            }
        }

        item {
            SectionCard("Settings · no keys in this app") {
                Text("No CoinGecko API key is in the APK or repo. Live reserves go through a small allowlisted proxy you control (source in proxy/); paste its base URL here.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(proxyUrl, { proxyUrl = it }, label = { Text("Proxy base URL (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(rpcUrl, { rpcUrl = it }, label = { Text("Solana RPC URL") }, modifier = Modifier.fillMaxWidth())
                Button(onClick = { store.proxyUrl = proxyUrl; store.rpcUrl = rpcUrl; status = "Settings saved on-device." }) { Text("Save settings") }
                Spacer(Modifier.height(8.dp))
                Text(
                    "About: ExitBell estimates single-pool exit capacity from CoinGecko pool reserves. " +
                        "It makes no safety, scam, or buy/sell claims and never moves funds. " +
                        "Data by CoinGecko API. Built from the official Solana Mobile kotlin-compose-minimal template.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
