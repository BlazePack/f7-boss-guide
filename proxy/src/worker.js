/**
 * F7 Boss Guide profile proxy (Cloudflare Worker).
 *
 * The mod can't ship a Hypixel key, and Hypixel's policy forbids asking players for theirs, so
 * this small server holds the mod's production key and answers one question: "what's in MY
 * SkyBlock profile?". It never fetches anyone else's profile.
 *
 * Who you are is proven the same way a Minecraft server does it (and NEU's Ursa proxy):
 *   1. the mod picks a random serverId and calls Mojang's joinServer with the player's session,
 *   2. it sends us x-f7-username + x-f7-serverid,
 *   3. we ask Mojang's hasJoined; Mojang answers with that player's uuid only if step 1 happened.
 * We then hand back a signed token (x-f7-token, 1 hour) so the mod doesn't repeat that each time.
 * The player's session token never leaves their game; we only ever see their name and uuid.
 *
 * Profiles are cached for CACHE_SECONDS per player, as Hypixel's policy asks.
 *
 * Secrets (set with `wrangler secret put`, never in git): HYPIXEL_KEY, TOKEN_SECRET.
 */

const TOKEN_SECONDS = 3600;
const CACHE_SECONDS = 300;
const UUID_RE = /^[0-9a-f]{32}$/;

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    try {
      if (request.method === "GET" && url.pathname === "/v1/profiles") return await profiles(request, env, ctx);
      if (url.pathname === "/" || url.pathname === "/health") return json({ ok: true, service: "f7guide-proxy" });
      return json({ success: false, cause: "Not found" }, 404);
    } catch (e) {
      return json({ success: false, cause: "Proxy error" }, 500);
    }
  },
};

async function profiles(request, env, ctx) {
  if (!env.HYPIXEL_KEY || !env.TOKEN_SECRET) return json({ success: false, cause: "Proxy is not configured" }, 503);

  // Who is asking?
  let uuid = await readToken(request.headers.get("x-f7-token"), env);
  let newToken = null;
  if (!uuid) {
    const username = request.headers.get("x-f7-username") || "";
    const serverId = request.headers.get("x-f7-serverid") || "";
    if (!/^\w{1,16}$/.test(username) || !/^[0-9a-f-]{8,64}$/i.test(serverId)) {
      return json({ success: false, cause: "Not signed in" }, 401);
    }
    // Mojang can take a moment to see a fresh join, so try twice.
    const check = () => fetch(
      `https://sessionserver.mojang.com/session/minecraft/hasJoined?username=${encodeURIComponent(username)}&serverId=${encodeURIComponent(serverId)}`,
      { headers: { "User-Agent": "f7guide-proxy" } },
    );
    let res = await check();
    if (res.status === 204) {
      await new Promise((r) => setTimeout(r, 1000));
      res = await check();
    }
    if (res.status !== 200) return json({ success: false, cause: `Mojang could not confirm your login (${res.status})` }, 401);
    const profile = await res.json();
    uuid = String(profile.id || "").toLowerCase();
    if (!UUID_RE.test(uuid)) return json({ success: false, cause: "Mojang could not confirm your login" }, 401);
    newToken = await makeToken(uuid, env);
  }

  // Cached copy first.
  const cache = caches.default;
  const cacheKey = new Request(`https://f7guide-cache.internal/profiles/${uuid}`);
  let res = await cache.match(cacheKey);
  if (!res) {
    const upstream = await fetch(`https://api.hypixel.net/v2/skyblock/profiles?uuid=${uuid}`, {
      headers: { "API-Key": env.HYPIXEL_KEY, "User-Agent": "f7guide-proxy" },
    });
    const body = await upstream.text();
    if (upstream.status !== 200) {
      const cause = upstream.status === 429 ? "Hypixel is rate limiting, try again soon" : `Hypixel answered ${upstream.status}`;
      return withToken(json({ success: false, cause }, upstream.status === 429 ? 429 : 502), newToken);
    }
    res = new Response(body, {
      headers: { "content-type": "application/json", "cache-control": `public, max-age=${CACHE_SECONDS}` },
    });
    ctx.waitUntil(cache.put(cacheKey, res.clone()));
  }
  const out = new Response(res.body, { status: 200, headers: { "content-type": "application/json" } });
  return withToken(out, newToken);
}

function withToken(res, token) {
  if (token) {
    res.headers.set("x-f7-token", token.value);
    res.headers.set("x-f7-expires", String(token.expires));
  }
  return res;
}

// Token: "<uuid>.<expiry ms>.<hmac>", signed with TOKEN_SECRET.
async function makeToken(uuid, env) {
  const expires = Date.now() + TOKEN_SECONDS * 1000;
  const payload = `${uuid}.${expires}`;
  return { value: `${payload}.${await hmac(payload, env.TOKEN_SECRET)}`, expires };
}

async function readToken(token, env) {
  if (!token) return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [uuid, expires, sig] = parts;
  if (!UUID_RE.test(uuid) || !(Number(expires) > Date.now())) return null;
  const expected = await hmac(`${uuid}.${expires}`, env.TOKEN_SECRET);
  return timingSafeEqual(sig, expected) ? uuid : null;
}

async function hmac(text, secret) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(text));
  return [...new Uint8Array(sig)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function timingSafeEqual(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function json(obj, status = 200) {
  return new Response(JSON.stringify(obj), { status, headers: { "content-type": "application/json" } });
}
