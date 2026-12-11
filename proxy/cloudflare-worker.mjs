// ExitBell CoinGecko proxy — Cloudflare Worker version. NOT DEPLOYED by research.
// Secrets (set in the deploy platform, never in git/APK): COINGECKO_API_KEY
// Optional vars: COINGECKO_PLAN=demo|pro   (default demo)
// The APK only knows this proxy's base URL; it never sees the key.

const BASE58 = "[1-9A-HJ-NP-Za-km-z]{32,44}";
// Allowlist: exact CoinGecko paths ExitBell needs. Nothing else is proxied.
const ROUTES = [
  { re: new RegExp(`^/onchain/networks/solana/tokens/(${BASE58})$`), ttl: 60 },
  { re: new RegExp(`^/onchain/networks/solana/tokens/(${BASE58})/pools$`), ttl: 60 },
  { re: /^\/onchain\/networks\/solana\/(new_pools|trending_pools)$/, ttl: 120 },
  { re: /^\/simple\/token_price\/solana$/, ttl: 30 },
  { re: /^\/simple\/price$/, ttl: 30 },
];
// Query params we forward; everything else (incl. any client-supplied key) is dropped.
const PARAMS = new Set([
  "include", "include_composition", "page", "contract_addresses", "ids",
  "vs_currencies", "include_24hr_change", "include_24hr_vol", "include_last_updated_at",
]);

export default {
  async fetch(request, env, ctx) {
    if (request.method !== "GET") return json({ error: "GET only" }, 405);
    const url = new URL(request.url);
    const route = ROUTES.find((r) => r.re.test(url.pathname));
    if (!route) return json({ error: "path not allowlisted" }, 404);
    if (!env.COINGECKO_API_KEY) return json({ error: "proxy not configured" }, 503);

    const pro = (env.COINGECKO_PLAN || "demo").toLowerCase() === "pro";
    const upstream = new URL(
      (pro ? "https://pro-api.coingecko.com/api/v3" : "https://api.coingecko.com/api/v3") + url.pathname
    );
    for (const [k, v] of url.searchParams) if (PARAMS.has(k)) upstream.searchParams.set(k, v);

    // Edge cache keyed on the sanitised upstream URL (no key in the URL, ever).
    const cache = caches.default;
    const cacheKey = new Request(upstream.toString(), { method: "GET" });
    const hit = await cache.match(cacheKey);
    if (hit) return hit;

    const headers = { accept: "application/json", "user-agent": "ExitBell-proxy/1.0" };
    headers[pro ? "x-cg-pro-api-key" : "x-cg-demo-api-key"] = env.COINGECKO_API_KEY;
    const res = await fetch(upstream, { headers });
    const body = await res.text();
    const out = new Response(body, {
      status: res.status,
      headers: {
        "content-type": "application/json",
        "cache-control": res.ok ? `public, max-age=${route.ttl}` : "no-store",
        "x-exitbell-attribution": "Data by CoinGecko API",
      },
    });
    // Only cache success. 401/429/5xx pass through honestly so the app can fall back.
    if (res.ok) ctx.waitUntil(cache.put(cacheKey, out.clone()));
    return out;
  },
};

function json(obj, status) {
  return new Response(JSON.stringify(obj), {
    status, headers: { "content-type": "application/json", "cache-control": "no-store" },
  });
}
// Notes: add platform rate-limiting (e.g. Cloudflare rate-limit rule per IP) before
// public use; a Worker alone is an open relay to your quota, hence the tight allowlist.
// Do not log request headers. Do not add CORS unless a web client needs it.
