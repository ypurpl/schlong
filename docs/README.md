# Schlong — Setup & Maintenance Guide

**Schlong** is a Google Home-inspired Material 3 Expressive Android smart lock controller paired with a self-hosted `schlong-bridge` container (`ghcr.io/ypurpl/schlong-bridge:latest`) from [`ypurpl/schlong`](https://github.com/ypurpl/schlong/) for remote Wi-Fi lock control over the internet.

---

## Architecture

```text
Android App (Schlong)
   │  HTTPS + Bearer Token
   ▼
HTTPS Proxy / Tunnel (Tailscale Funnel, Cloudflare Tunnel, or Caddy)
   │  http://127.0.0.1:8000
   ▼
schlong-bridge (GHCR container, FastAPI + pyschlage)
   │  Outbound HTTPS
   ▼
Schlage Cloud API ──► Your Wi-Fi Lock (Encode, Encode Plus, Encode Lever)
```

---

## Prerequisites

- An always-on host (Raspberry Pi, mini PC, home server, or VPS) with **Docker** or **Podman** (and `compose`).
- Your **Schlage Home** account email and password.
- A strong random bearer token:
  ```bash
  python3 -c "import secrets; print(secrets.token_urlsafe(32))"
  ```

---

## Quick Start

1. Create a folder and download `compose.yaml` from the repo:
   ```bash
   mkdir -p /opt/schlong-bridge && cd /opt/schlong-bridge
   curl -fsSL https://raw.githubusercontent.com/ypurpl/schlong/main/docs/compose.example.yaml -o compose.yaml
   ```
2. If the GHCR package is private, log in first:
   ```bash
   echo "$GITHUB_PAT" | docker login ghcr.io -u ypurpl --password-stdin
   # or: podman login ghcr.io
   ```
3. Create `.env` with restricted permissions:
   ```env
   SCHLAGE_EMAIL=you@example.com
   SCHLAGE_PASSWORD=your-schlage-password
   BRIDGE_TOKEN=your-long-random-token
   CACHE_TTL_SECONDS=30
   LOG_LEVEL=INFO
   ```
   ```bash
   chmod 600 .env
   ```
4. Pull and start the container:
   ```bash
   docker compose up -d
   # or: podman compose up -d
   ```
5. Check it locally:
   ```bash
   set -a && source .env && set +a
   curl -sS -H "Authorization: Bearer $BRIDGE_TOKEN" http://127.0.0.1:8000/health
   ```
   Expected response: `{"status":"ok","version":"1.0.0","locks_count":1}`

---

## Expose Over HTTPS

The Android app requires `https://` so your bearer token and lock commands stay encrypted. Pick one:

- **Tailscale Funnel (easiest — no domain needed):**
  ```bash
  tailscale funnel --bg 8000
  ```
- **Cloudflare Tunnel:** Route a hostname (e.g., `locks.yourdomain.com`) to `http://127.0.0.1:8000`.
- **Bundled Caddy profile (VPS with a domain):** Download `Caddyfile.example`, add `BRIDGE_DOMAIN=locks.yourdomain.com` to `.env`, and run:
  ```bash
  curl -fsSL https://raw.githubusercontent.com/ypurpl/schlong/main/docs/Caddyfile.example -o Caddyfile
  docker compose --profile caddy up -d
  ```

---

## Connect the Android App

1. Open **Schlong** → **Settings** → **Connection mode** → **Live Bridge**.
2. Enter your `https://...` URL and `BRIDGE_TOKEN`.
3. Tap **Test**, then **Save & use**, then **Sync locks, codes & logs now**.

---

## Maintenance

- **Update:** `docker compose pull && docker compose up -d` (or `podman compose pull && podman compose up -d`)
- **Logs:** `docker compose logs -f --tail 100 schlong-bridge` (passwords, tokens, and PIN codes are never logged)
- **Rotate `BRIDGE_TOKEN`:** Update it in `.env`, run `docker compose up -d --force-recreate schlong-bridge`, and update the token in **Settings → Live Bridge**.

### Troubleshooting
| Status | Cause & Fix |
| --- | --- |
| `401 Unauthorized` | Missing or mismatched `BRIDGE_TOKEN` between `.env` and the app. |
| `502 Bad Gateway` | Schlage cloud rejected credentials or changed an endpoint; verify email/password and pull the latest image. |
| `503 Service Unavailable` | `BRIDGE_TOKEN`, `SCHLAGE_EMAIL`, or `SCHLAGE_PASSWORD` is missing in `.env`. |
| Connection refused | Confirm the container is healthy (`docker compose ps`) and your tunnel targets `127.0.0.1:8000`. |

---

## Compatibility & Limits

| Lock Family | Remote Wi-Fi (`pyschlage`) | Built-in Alarm | Max PIN Codes |
| --- | :---: | :---: | :---: |
| Encode Deadbolt / Lever | Yes | Yes | 250 |
| Encode Plus | Yes | Yes | 100 |
| Sense Pro | Partial / unofficial | Yes | 250 |
| Arrive | No | No | 250 |
| Sense (BLE) | Local BLE only | Yes | 30 |

- **Rate limiting:** `CACHE_TTL_SECONDS` is enforced at **≥ 20s** to avoid Schlage account throttling.
- **Virtual keys:** Account-level virtual key sharing has no public third-party API and is tracked locally in the app only.

---

## Android Release Builds (GitHub Actions)

`.github/workflows/release-android.yml` builds signed release APKs and AABs and publishes them as GitHub Releases whenever you push a `v*` tag (e.g. `git tag v1.0.0 && git push origin v1.0.0`) or run the workflow manually.

Set these repository secrets under **Settings → Secrets and variables → Actions**:

- `KEYSTORE_BASE64` — base64-encoded upload keystore (`base64 -w0 my-upload-key.jks`)
- `STORE_PASSWORD` — keystore password
- `KEY_PASSWORD` — key password (for alias `upload`)

> Demo sandbox mode is hidden under **Settings → Debug & sandbox** so normal launches start cleanly in Live Bridge mode.
