# ExitBell proxy — status: code only, NOT deployed

Research found **no already-controlled serverless/backend deploy route** in this
workspace: only `custom.github` exists, and GitHub Pages (used for the Analytics
demo) is static hosting — it cannot hold a secret or proxy requests. No account
was created and nothing was deployed for this research.

Two equivalent implementations, same allowlist:

- `cloudflare-worker.mjs` — Worker; secret via platform secret store, edge cache.
- `node-server.mjs` — zero-dependency Node 18+; env key, in-memory cache, 60 req/min/IP.

Both: GET-only, exact-path allowlist (Solana token, token pools, new/trending
pools, simple price), query-param allowlist (client-supplied keys dropped),
key only in a server-side header (`x-cg-demo-api-key` / `x-cg-pro-api-key`),
success-only caching (30–120 s), upstream 401/429 passed through, no header logging.

## Honest APK strategy (in priority order)

1. **Configured proxy base URL** (Settings field + build-time default, may be empty).
   If the entrant deploys one of these before submitting, live onchain data works
   and no key is in the APK.
2. **Keyless public fallback, NO key**: `GET /simple/token_price/solana` for ONE
   mint at a time (verified 200 on 2026-12-11; >1 address = HTTP 400, error 10012)
   and `/simple/price?ids=solana`. This refreshes *price only* — reserves cannot be
   fetched keyless reliably (onchain mostly 401), so the UI must say
   "live price, pool reserve from snapshot/proxy required" and must not blend a
   live price with a stale reserve into a single confident number without labelling both timestamps.
3. **Bundled snapshot** (`fallback_snapshot.json`, real CoinGecko capture,
   timestamped) so the app is never blank in airplane mode / judge install.

## README wording that does not overclaim

> No CoinGecko API key is included in the APK, repo, or build config. Live
> onchain data is fetched through a small allowlisted proxy (source in `proxy/`,
> Cloudflare Worker and Node versions) that holds the key server-side; the proxy
> base URL is configurable in Settings. [IF DEPLOYED: The demo build points at
> our deployed instance.] [IF NOT DEPLOYED: We did not deploy a public instance
> for judging, so the installed APK runs on (a) keyless CoinGecko simple-price
> calls with no key, and (b) a bundled, timestamped CoinGecko snapshot, clearly
> labelled offline. Point Settings → Proxy URL at your own deployment of
> `proxy/` to enable live pool reserves.] Data by CoinGecko API.

Do **not** write "our backend serves…" unless it is actually deployed and tested.
Judges installing the APK will find out in one tap; an honest labelled snapshot
scores better than a dead live screen.

## Judge-risk note

The listing asks for CoinGecko through "a small proxy/backend you control".
Shipping un-deployed proxy code + keyless + snapshot is compliant on "no leaked
key" but weaker on that sentence. Cheapest fix before 15 Dec: the entrant
themselves deploys the Worker (their account, their CoinGecko key as a secret),
we test the URL, bake only the URL in. That is a user-only step — flag it early.
