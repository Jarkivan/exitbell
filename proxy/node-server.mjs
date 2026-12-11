// ExitBell CoinGecko proxy — zero-dependency Node 18+ version. NOT DEPLOYED by research.
// Run: COINGECKO_API_KEY=... COINGECKO_PLAN=demo PORT=8787 node node-server.mjs
// Key comes from the server environment only. Never commit it, never put it in the APK.
import { createServer } from "node:http";

const KEY = process.env.COINGECKO_API_KEY || "";
const PRO = (process.env.COINGECKO_PLAN || "demo").toLowerCase() === "pro";
const BASE = PRO ? "https://pro-api.coingecko.com/api/v3" : "https://api.coingecko.com/api/v3";
const B58 = "[1-9A-HJ-NP-Za-km-z]{32,44}";
const ROUTES = [
  { re: new RegExp(`^/onchain/networks/solana/tokens/(${B58})$`), ttl: 60_000 },
  { re: new RegExp(`^/onchain/networks/solana/tokens/(${B58})/pools$`), ttl: 60_000 },
  { re: /^\/onchain\/networks\/solana\/(new_pools|trending_pools)$/, ttl: 120_000 },
  { re: /^\/simple\/token_price\/solana$/, ttl: 30_000 },
  { re: /^\/simple\/price$/, ttl: 30_000 },
];
const PARAMS = new Set(["include","include_composition","page","contract_addresses","ids",
  "vs_currencies","include_24hr_change","include_24hr_vol","include_last_updated_at"]);
const cache = new Map(); // url -> {at, ttl, status, body}
const hits = new Map();  // ip -> [timestamps]  (simple 60 req/min guard)

createServer(async (req, res) => {
  const send = (status, body, extra = {}) => {
    res.writeHead(status, { "content-type": "application/json",
      "x-exitbell-attribution": "Data by CoinGecko API", ...extra }); res.end(body);
  };
  if (req.method !== "GET") return send(405, '{"error":"GET only"}');
  if (!KEY) return send(503, '{"error":"proxy not configured"}');
  const now = Date.now(), ip = req.socket.remoteAddress || "?";
  const recent = (hits.get(ip) || []).filter((t) => now - t < 60_000);
  if (recent.length >= 60) return send(429, '{"error":"proxy rate limit"}', { "retry-after": "60" });
  recent.push(now); hits.set(ip, recent);

  const url = new URL(req.url, "http://localhost");
  const route = ROUTES.find((r) => r.re.test(url.pathname));
  if (!route) return send(404, '{"error":"path not allowlisted"}');
  const up = new URL(BASE + url.pathname);
  for (const [k, v] of url.searchParams) if (PARAMS.has(k)) up.searchParams.set(k, v);

  const c = cache.get(up.toString());
  if (c && now - c.at < c.ttl) return send(c.status, c.body, { "x-exitbell-cache": "hit" });
  try {
    const r = await fetch(up, { headers: { accept: "application/json",
      "user-agent": "ExitBell-proxy/1.0",
      [PRO ? "x-cg-pro-api-key" : "x-cg-demo-api-key"]: KEY } });
    const body = await r.text();
    if (r.ok) cache.set(up.toString(), { at: now, ttl: route.ttl, status: r.status, body });
    return send(r.status, body, { "cache-control": r.ok ? "public, max-age=30" : "no-store" });
  } catch {
    return send(502, '{"error":"upstream unreachable"}'); // never echo internals/secrets
  }
}).listen(Number(process.env.PORT || 8787), () =>
  console.log(`exitbell proxy on :${process.env.PORT || 8787} plan=${PRO ? "pro" : "demo"} key=${KEY ? "set" : "MISSING"}`));
