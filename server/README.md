# Schlong Bridge Server (`pyschlage` + FastAPI)

Self-hosted HTTPS bridge so the **Schlong** Android app can lock/unlock Wi-Fi Schlage locks over the internet from anywhere. Prebuilt multi-arch images are published by GitHub Actions to `ghcr.io/ypurpl/schlong-bridge:latest`.

## Quick Run (Docker or Podman)

1. Copy `.env.example` to `.env` and fill in your values:
   ```bash
   cp .env.example .env
   python3 -c "import secrets; print(secrets.token_urlsafe(32))"
   ```
2. Pull and start the prebuilt container:
   - **Docker:** `docker compose up -d`
   - **Podman:** `podman compose up -d` (or `podman run -d --name schlong-bridge --env-file .env -p 127.0.0.1:8000:8000 --read-only --tmpfs /tmp --security-opt no-new-privileges --cap-drop ALL ghcr.io/ypurpl/schlong-bridge:latest`)
3. Expose `http://127.0.0.1:8000` **strictly over HTTPS** (no router port forwarding):
   - **Tailscale Funnel (easiest):** `tailscale funnel --bg 8000` → gives you `https://<host>.<tailnet>.ts.net`
   - **Cloudflare Tunnel:** route a hostname like `locks.yourdomain.com` → `http://127.0.0.1:8000`
   - **Caddy:** `locks.yourdomain.com { reverse_proxy 127.0.0.1:8000 }`
4. In the **Schlong** Android app:
   - Open **Settings → Connection mode → Live Bridge**
   - Enter your `https://...` URL and `BRIDGE_TOKEN`
   - Tap **Test**, then **Save & use**, then **Sync locks**

## Maintenance & Full Guide

See [`docs/README.md`](../docs/README.md) and [`docs/compose.example.yaml`](../docs/compose.example.yaml) for the full setup guide, optional Caddy HTTPS profile, updates, and troubleshooting.

## Lower-Maintenance Alternative

If you don't want to maintain a custom FastAPI wrapper at all, run the official **Home Assistant Container** (`ghcr.io/home-assistant/home-assistant:stable`), enable the built-in **Schlage** integration (which is maintained directly alongside `pyschlage` by the Home Assistant community), and expose it via Tailscale Funnel or Nabu Casa. Its REST API (`POST /api/services/lock/lock`, `POST /api/services/lock/unlock`, `GET /api/states`) works out of the box—though note that switching the app to Home Assistant's REST API would require using HA's payload format and long-lived access token.

## Endpoints

All endpoints require `Authorization: Bearer <BRIDGE_TOKEN>`.

- `GET /health`
- `GET /locks` (`?refresh=true` bypasses cache)
- `POST /lock/{lock_id}`
- `POST /unlock/{lock_id}`
- `GET /locks/{lock_id}/codes`
- `POST /locks/{lock_id}/codes`
- `DELETE /locks/{lock_id}/codes/{code_id}`
- `GET /locks/{lock_id}/logs?limit=25`
- `PATCH /locks/{lock_id}/settings`

## Caveats

- `pyschlage` is unofficial; Schlage can change its cloud API at any time.
- **Schlage Arrive** is not supported by `pyschlage`.
- `CACHE_TTL_SECONDS` is enforced at **≥ 20s** to prevent account rate-limiting.
