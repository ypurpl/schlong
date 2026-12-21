# Schlong — Setup & Maintenance Guide

**Schlong** is a Google Home-inspired Material 3 Expressive Android smart lock controller paired with a self-hosted FastAPI bridge (`server/`) that wraps [`pyschlage`](https://github.com/dknowles2/pyschlage) for remote Wi-Fi lock control over the internet.

---

## Architecture

```text
Android App (Schlong)
   │  HTTPS + Bearer Token
   ▼
HTTPS Proxy / Tunnel (Tailscale Funnel, Cloudflare Tunnel, or Caddy)
   │  http://127.0.0.1:8000
   ▼
schlong-bridge (Docker / Podman container, FastAPI + pyschlage)
   │  Outbound HTTPS
   ▼
Schlage Cloud API ──► Your Wi-Fi Lock (Encode, Encode Plus, Encode Lever)
```

- **App-side security:** Live Bridge mode strictly requires `https://` URLs and attaches `Authorization: Bearer <BRIDGE_TOKEN>` on every request.
- **No router port forwarding needed** if you use Tailscale Funnel or Cloudflare Tunnel.

---

## Prerequisites

- An always-on Linux/macOS/Windows host (Raspberry Pi, mini PC, home server, or VPS) with **Docker** or **Podman** (plus `docker compose` or `podman compose`).
- Your **Schlage Home** account email and password.
- A strong random bearer token:
  ```bash
  python3 -c "import secrets; print(secrets.token_urlsafe(32))"
  ```

---

## Quick Start (Using the Example Compose File)

1. Copy the example files into a deployment folder on your server (e.g., `/opt/schlong-bridge/`):
   ```bash
   mkdir -p /opt/schlong-bridge && cd /opt/schlong-bridge
   cp /path/to/repo/docs/compose.example.yaml compose.yaml
   cp /path/to/repo/server/.env.example .env
   ```
2. Edit `compose.yaml` and replace `YOUR_GITHUB_USER` with your GitHub username (or uncomment `build:` to build locally from `server/`).
3. Edit `.env` with your real credentials and generated `BRIDGE_TOKEN`:
   ```env
   SCHLAGE_EMAIL=you@example.com
   SCHLAGE_PASSWORD=your-schlage-password
   BRIDGE_TOKEN=your-long-random-token
   CACHE_TTL_SECONDS=30
   LOG_LEVEL=INFO
   ```
   Restrict permissions so only your user can read it:
   ```bash
   chmod 600 .env
   ```
4. Start the container:
   - **Docker:** `docker compose up -d`
   - **Podman:** `podman compose up -d`
5. Verify it's running locally:
   ```bash
   set -a && source .env && set +a
   curl -sS -H "Authorization: Bearer $BRIDGE_TOKEN" http://127.0.0.1:8000/health
   ```
   Expected response:
   ```json
   {"status":"ok","version":"1.0.0","locks_count":1}
   ```

---

## Expose Over HTTPS

The Android app refuses plain `http://` URLs so your bearer token and lock commands stay encrypted. Pick **one** option:

### Option A: Tailscale Funnel (Easiest — No Domain Needed)
```bash
tailscale funnel --bg 8000
```
Tailscale prints your public URL (for example `https://homebox.your-tailnet.ts.net`).

### Option B: Cloudflare Tunnel
Point a public hostname (e.g., `locks.yourdomain.com`) in Cloudflare Zero Trust to `http://127.0.0.1:8000`.

### Option C: Bundled Caddy Profile (VPS with a Domain)
1. Copy `docs/Caddyfile.example` to `Caddyfile` alongside `compose.yaml`.
2. Add `BRIDGE_DOMAIN=locks.yourdomain.com` to `.env`.
3. Point your domain's DNS `A` record to the server and allow ports `80` and `443`.
4. Start with the `caddy` profile:
   ```bash
   docker compose --profile caddy up -d
   # or: podman compose --profile caddy up -d
   ```

---

## Connect the Android App

1. Open **Schlong** → **Settings** → **Connection mode** → **Live Bridge**.
2. Paste your `https://...` URL and `BRIDGE_TOKEN`.
3. Tap **Test** — you should see `Connected to bridge (200) • N lock(s) reported`.
4. Tap **Save & use**, then **Sync locks, codes & logs now**.

---

## Publishing to GHCR

Push this repository to GitHub. The workflow at `.github/workflows/publish-bridge-ghcr.yml` builds multi-arch images (`linux/amd64`, `linux/arm64`) and publishes to:

```text
ghcr.io/<your-github-username>/schlong-bridge:latest
```

To pull a private package on your host:
```bash
echo "$GITHUB_PAT" | docker login ghcr.io -u YOUR_GITHUB_USER --password-stdin
# or: podman login ghcr.io
```

---

## Day-to-Day Maintenance

### Update to the latest image
```bash
docker compose pull && docker compose up -d
# or: podman compose pull && podman compose up -d
```

### View logs
```bash
docker compose logs -f --tail 100 schlong-bridge
```
The bridge does not log your password, bearer token, or access code PINs.

### Rotate `BRIDGE_TOKEN`
1. Generate a new token (`python3 -c "import secrets; print(secrets.token_urlsafe(32))"`).
2. Update `BRIDGE_TOKEN` in `.env`.
3. Restart: `docker compose up -d --force-recreate schlong-bridge`.
4. Update the token in **Schlong → Settings → Live Bridge**.

### Troubleshooting
| Status | Cause & Fix |
| --- | --- |
| `401 Unauthorized` | Missing or mismatched `BRIDGE_TOKEN` between `.env` and the app. |
| `502 Bad Gateway` | Schlage cloud rejected credentials or changed an endpoint; verify email/password and check if `pyschlage` has a newer release. |
| `503 Service Unavailable` | `BRIDGE_TOKEN`, `SCHLAGE_EMAIL`, or `SCHLAGE_PASSWORD` is missing in `.env`. |
| Connection refused | Confirm the container is running (`docker compose ps`) and your tunnel targets `127.0.0.1:8000`. |

---

## Compatibility & Limits

| Lock Family | Remote Wi-Fi (`pyschlage`) | Built-in Alarm | Max PIN Codes |
| --- | :---: | :---: | :---: |
| Encode Deadbolt / Lever | Yes | Yes | 250 |
| Encode Plus | Yes | Yes | 100 |
| Sense Pro | Partial / unofficial | Yes | 250 |
| Arrive | No | No | 250 |
| Sense (BLE) | Local BLE only | Yes | 30 |

- **Rate limiting:** `CACHE_TTL_SECONDS` is enforced at **≥ 20s** so polling won't throttle your Schlage account.
- **Virtual keys:** Account-level virtual key sharing has no public third-party API and is tracked locally in the app only.
- **Lower-maintenance option:** If you don't want to maintain this FastAPI bridge yourself, you can run **Home Assistant Container** (`ghcr.io/home-assistant/home-assistant:stable`) with its built-in Schlage integration. (Note: talking directly to HA requires adapting the app's REST client to HA's `/api/services/lock/*` endpoints.)
