# Schlong Bridge Server (`pyschlage` + FastAPI)

Self-hosted HTTPS bridge so the **Schlong** Android app can lock/unlock Wi-Fi Schlage locks over the internet from anywhere.

## Quick Run (Docker or Podman)

1. Copy `.env.example` to `.env` and fill in your values:
   ```bash
   cp .env.example .env
   python3 -c "import secrets; print(secrets.token_urlsafe(32))"
   ```
2. Start the container:
   - **Docker:** `docker compose up -d --build`
   - **Podman:** `podman compose up -d --build` (or `podman build -t schlong-bridge . && podman run -d --name schlong-bridge --env-file .env -p 127.0.0.1:8000:8000 --read-only --tmpfs /tmp schlong-bridge`)
3. Expose `http://127.0.0.1:8000` **strictly over HTTPS** (no router port forwarding):
   - **Tailscale Funnel (easiest):** `tailscale funnel --bg 8000` → gives you `https://<host>.<tailnet>.ts.net`
   - **Cloudflare Tunnel:** route a hostname like `locks.yourdomain.com` → `http://127.0.0.1:8000`
   - **Caddy:** `locks.yourdomain.com { reverse_proxy 127.0.0.1:8000 }`
4. In the **Schlong** Android app:
   - Open **Settings → Connection mode → Live Bridge**
   - Enter your `https://...` URL and `BRIDGE_TOKEN`
   - Tap **Test**, then **Save & use**, then **Sync locks**

## Publish to GHCR

Push this repo to GitHub — `.github/workflows/publish-bridge-ghcr.yml` automatically builds `linux/amd64` and `linux/arm64` images and publishes to:

```text
ghcr.io/<your-github-username>/schlong-bridge:latest
```

Make sure the package visibility in GitHub Packages is set to **private** (or log in via `podman login ghcr.io` / `docker login ghcr.io`).

## Lower-Maintenance Alternative

If you don't want to maintain your own FastAPI wrapper at all, run the official **Home Assistant Container** (`ghcr.io/home-assistant/home-assistant:stable`), enable the built-in **Schlage** integration (which is maintained directly alongside `pyschlage` by the Home Assistant community), and expose it via Tailscale Funnel or Nabu Casa. Its REST API (`POST /api/services/lock/lock`, `POST /api/services/lock/unlock`, `GET /api/states`) works out of the box—though note that switching the app to Home Assistant's REST API would require using HA's payload format and long-lived access token.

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
