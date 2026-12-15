# F7 Boss Guide profile proxy

A tiny Cloudflare Worker that lets the mod read **your own** SkyBlock profile from the Hypixel API
without any player needing a key. It holds the mod's production key (as a secret, never in git),
checks who you are with Mojang's login check, and caches each profile for 5 minutes.

- `GET /v1/profiles` → the Hypixel `skyblock/profiles` answer for the signed-in player only.
- Login: the mod calls Mojang `joinServer` with a random server id and sends `x-f7-username` +
  `x-f7-serverid`; the worker asks Mojang `hasJoined` (the same check every Minecraft server does).
  It then returns a signed `x-f7-token` good for an hour. The player's session token never leaves
  the game.
- `GET /health` → `{"ok": true}`.

## Deploy (one time)

1. Make a free Cloudflare account and buy or add a domain there (Hypixel requires a domain you
   own, not a free subdomain).
2. Install Node.js, then in this folder: `npx wrangler login`.
3. Set the secrets (it prompts for the value; nothing is saved in the repo):
   - `npx wrangler secret put HYPIXEL_KEY` → the application key from developer.hypixel.net
   - `npx wrangler secret put TOKEN_SECRET` → any long random string
4. In `wrangler.toml`, uncomment `routes` and put your subdomain, e.g. `api.yourdomain.com`.
5. `npx wrangler deploy`. Check `https://api.yourdomain.com/health` shows `{"ok":true,...}`.
6. In the mod, `apiUrl` in `config/f7guide.json` is set to `https://api.yourdomain.com/` (the next
   release will make that the default, so players don't touch anything).

Free plan limits (100k requests/day) are far above what the mod needs.
