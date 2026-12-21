"""Self-hosted FastAPI bridge wrapping pyschlage for remote Wi-Fi smart lock control.

Run behind HTTPS (Tailscale Funnel, Cloudflare Tunnel, or Caddy).
Configure credentials strictly via environment variables:
  SCHLAGE_EMAIL     Your Schlage Home account email
  SCHLAGE_PASSWORD  Your Schlage Home account password
  BRIDGE_TOKEN      Secret bearer token (required, >= 24 chars recommended)
  CACHE_TTL_SECONDS Minimum seconds to cache lock state (enforced >= 20s)
"""

from __future__ import annotations

import asyncio
import logging
import os
import secrets
import time
from contextlib import asynccontextmanager
from typing import Any, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Query, status
from pydantic import BaseModel, Field
from pyschlage import Auth, Schlage
from pyschlage.code import AccessCode
from pyschlage.exceptions import Error as SchlageError, NotAuthorizedError

logging.basicConfig(
    level=os.getenv("LOG_LEVEL", "INFO").upper(),
    format="%(asctime)s %(levelname)s %(name)s: %(message)s",
)
logger = logging.getLogger("schlong-bridge")

SCHLAGE_EMAIL = os.getenv("SCHLAGE_EMAIL", "").strip()
SCHLAGE_PASSWORD = os.getenv("SCHLAGE_PASSWORD", "")
BRIDGE_TOKEN = os.getenv("BRIDGE_TOKEN", "").strip()
CACHE_TTL_SECONDS = max(20, int(os.getenv("CACHE_TTL_SECONDS", "30")))
MIN_COMMAND_INTERVAL_SECONDS = max(2.0, float(os.getenv("MIN_COMMAND_INTERVAL_SECONDS", "2.0")))
VERIFY_INITIAL_DELAY_SECONDS = 1.5
VERIFY_RETRY_DELAY_SECONDS = 1.5
VERIFY_MAX_ATTEMPTS = 3


def _safe_id(lock: Any) -> str:
    return str(getattr(lock, "device_id", None) or getattr(lock, "id", None) or lock.name)


def _serialize_lock(lock: Any) -> dict[str, Any]:
    return {
        "id": _safe_id(lock),
        "name": getattr(lock, "name", "Unnamed Lock"),
        "is_locked": bool(getattr(lock, "is_locked", False)),
        "is_jammed": bool(getattr(lock, "is_jammed", False)),
        "battery_level": int(getattr(lock, "battery_level", 0) or 0),
        "model": getattr(lock, "model_name", None) or getattr(lock, "model", None),
        "firmware_version": getattr(lock, "firmware_version", None),
        "auto_lock_time": getattr(lock, "auto_lock_time", None),
        "lock_and_leave": getattr(lock, "lock_and_leave_enabled", getattr(lock, "lock_and_leave", None)),
        "beeper_enabled": getattr(lock, "beeper_enabled", None),
    }


def _serialize_code(code: Any) -> dict[str, Any]:
    return {
        "id": str(getattr(code, "access_code_id", None) or getattr(code, "id", None) or getattr(code, "name", "")),
        "name": str(getattr(code, "name", "")),
        "code": str(getattr(code, "code", "")),
        "enabled": bool(getattr(code, "disabled", False) is False),
    }


def _serialize_log(entry: Any) -> dict[str, Any]:
    created_at = getattr(entry, "created_at", None)
    ts_ms = int(created_at.timestamp() * 1000) if created_at is not None else int(time.time() * 1000)
    return {
        "id": str(getattr(entry, "log_id", None) or f"{ts_ms}-{hash(getattr(entry, 'message', ''))}"),
        "timestamp": ts_ms,
        "message": str(getattr(entry, "message", "")),
        "accessor_name": getattr(entry, "accessor_name", None) or "System",
    }


class BridgeState:
    """Thread-safe wrapper around pyschlage with TTL caching and auto re-auth."""

    def __init__(self) -> None:
        self._lock = asyncio.Lock()
        self._client: Optional[Schlage] = None
        self._locks_cache: dict[str, Any] = {}
        self._cache_ts: float = 0.0
        self._last_command_ts: dict[str, float] = {}

    def _connect_sync(self) -> Schlage:
        if not SCHLAGE_EMAIL or not SCHLAGE_PASSWORD:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail="SCHLAGE_EMAIL and SCHLAGE_PASSWORD environment variables are not configured.",
            )
        auth = Auth(SCHLAGE_EMAIL, SCHLAGE_PASSWORD)
        return Schlage(auth)

    def _ensure_client_sync(self, force_reauth: bool = False) -> Schlage:
        if self._client is None or force_reauth:
            logger.info("Authenticating with Schlage cloud")
            self._client = self._connect_sync()
        return self._client

    def _refresh_locks_sync(self, force: bool = False) -> dict[str, Any]:
        now = time.monotonic()
        if not force and self._locks_cache and (now - self._cache_ts) < CACHE_TTL_SECONDS:
            return self._locks_cache

        try:
            client = self._ensure_client_sync(force_reauth=False)
            locks = client.locks()
        except NotAuthorizedError:
            logger.info("Cloud session expired; re-authenticating")
            client = self._ensure_client_sync(force_reauth=True)
            locks = client.locks()

        self._locks_cache = {_safe_id(lk): lk for lk in locks}
        self._cache_ts = time.monotonic()
        return self._locks_cache

    async def get_locks(self, force: bool = False) -> list[Any]:
        async with self._lock:
            locks = await asyncio.to_thread(self._refresh_locks_sync, force)
            return list(locks.values())

    async def get_lock(self, lock_id: str, force: bool = False) -> Any:
        async with self._lock:
            locks = await asyncio.to_thread(self._refresh_locks_sync, force)
            lock = locks.get(lock_id)
            if lock is None and not force:
                locks = await asyncio.to_thread(self._refresh_locks_sync, True)
                lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")
            return lock

    async def set_locked(self, lock_id: str, locked: bool) -> dict[str, Any]:
        async with self._lock:
            now = time.monotonic()
            last_ts = self._last_command_ts.get(lock_id, 0.0)
            remaining = MIN_COMMAND_INTERVAL_SECONDS - (now - last_ts)
            if last_ts > 0.0 and remaining > 0.0:
                raise HTTPException(
                    status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                    detail=f"Lock command sent too quickly. Wait {remaining:.1f}s and try again.",
                )

            locks = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                locks = await asyncio.to_thread(self._refresh_locks_sync, True)
                lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")

            def _act() -> Any:
                try:
                    if locked:
                        lock.lock()
                    else:
                        lock.unlock()
                except NotAuthorizedError:
                    client = self._ensure_client_sync(force_reauth=True)
                    refreshed = {_safe_id(lk): lk for lk in client.locks()}
                    self._locks_cache = refreshed
                    target = refreshed.get(lock_id)
                    if target is None:
                        raise HTTPException(status_code=404, detail="Lock not found")
                    target.lock() if locked else target.unlock()
                    return target
                return lock

            self._last_command_ts[lock_id] = time.monotonic()
            updated = await asyncio.to_thread(_act)
            self._last_command_ts[lock_id] = time.monotonic()

            confirmed = False
            actual = updated
            for attempt in range(VERIFY_MAX_ATTEMPTS):
                await asyncio.sleep(
                    VERIFY_INITIAL_DELAY_SECONDS if attempt == 0 else VERIFY_RETRY_DELAY_SECONDS
                )
                refreshed = await asyncio.to_thread(self._refresh_locks_sync, True)
                candidate = refreshed.get(lock_id)
                if candidate is not None:
                    actual = candidate
                    is_locked = bool(getattr(actual, "is_locked", False))
                    is_jammed = bool(getattr(actual, "is_jammed", False))
                    if is_jammed:
                        confirmed = False
                        break
                    if is_locked == locked:
                        confirmed = True
                        break

            serialized = _serialize_lock(actual)
            logger.info(
                "Lock command finished (id=%s, requested_locked=%s, actual_locked=%s, jammed=%s, confirmed=%s)",
                lock_id,
                locked,
                serialized["is_locked"],
                serialized["is_jammed"],
                confirmed,
            )
            return {
                "status": ("locked" if locked else "unlocked") if confirmed else "unconfirmed",
                "confirmed": confirmed,
                "lock": serialized,
            }

    async def list_codes(self, lock_id: str) -> list[dict[str, Any]]:
        async with self._lock:
            locks = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")

            def _fetch() -> list[dict[str, Any]]:
                lock.refresh_access_codes()
                raw = getattr(lock, "access_codes", {}) or {}
                items = raw.values() if isinstance(raw, dict) else raw
                return [_serialize_code(c) for c in items]

            return await asyncio.to_thread(_fetch)

    async def add_code(self, lock_id: str, name: str, pin: str, enabled: bool) -> dict[str, Any]:
        async with self._lock:
            locks = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")

            def _add() -> dict[str, Any]:
                code_obj = AccessCode(name=name, code=pin, disabled=not enabled)
                lock.add_access_code(code_obj)
                logger.info("Added access code on lock %s", lock_id)
                return {"status": "created", "id": str(getattr(code_obj, "access_code_id", name))}

            return await asyncio.to_thread(_add)

    async def delete_code(self, lock_id: str, code_id: str) -> dict[str, Any]:
        async with self._lock:
            locks = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")

            def _delete() -> dict[str, Any]:
                lock.refresh_access_codes()
                raw = getattr(lock, "access_codes", {}) or {}
                items = raw.values() if isinstance(raw, dict) else raw
                target = next(
                    (
                        c
                        for c in items
                        if str(getattr(c, "access_code_id", None) or getattr(c, "id", None) or "") == code_id
                        or str(getattr(c, "name", "")) == code_id
                    ),
                    None,
                )
                if target is None:
                    raise HTTPException(status_code=404, detail="Access code not found")
                target.delete()
                logger.info("Deleted access code on lock %s", lock_id)
                return {"status": "deleted"}

            return await asyncio.to_thread(_delete)

    async def list_logs(self, lock_id: str, limit: int) -> list[dict[str, Any]]:
        async with self._lock:
            locks = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")

            def _fetch() -> list[dict[str, Any]]:
                entries = lock.logs(limit=limit, sort_desc=True) or []
                return [_serialize_log(e) for e in entries]

            return await asyncio.to_thread(_fetch)

    async def update_settings(self, lock_id: str, body: "UpdateSettingsRequest") -> dict[str, Any]:
        async with self._lock:
            locks = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")

            def _apply() -> list[str]:
                applied: list[str] = []
                if body.auto_lock_time is not None:
                    setter = getattr(lock, "set_auto_lock_time", None)
                    if callable(setter):
                        setter(body.auto_lock_time)
                        applied.append("auto_lock_time")
                if body.lock_and_leave is not None:
                    setter = getattr(lock, "set_lock_and_leave", None)
                    if callable(setter):
                        setter(body.lock_and_leave)
                        applied.append("lock_and_leave")
                if body.beeper_enabled is not None:
                    setter = getattr(lock, "set_beeper", None) or getattr(lock, "set_beeper_enabled", None)
                    if callable(setter):
                        setter(body.beeper_enabled)
                        applied.append("beeper_enabled")
                return applied

            applied = await asyncio.to_thread(_apply)
            return {"status": "updated", "applied": applied}


state = BridgeState()


def require_bearer_token(authorization: Optional[str] = Header(default=None)) -> None:
    if not BRIDGE_TOKEN:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="BRIDGE_TOKEN is not configured on the server.",
        )
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Missing bearer token.",
        )
    provided = authorization.removeprefix("Bearer ").strip()
    if not secrets.compare_digest(provided, BRIDGE_TOKEN):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid bearer token.",
        )


class CreateCodeRequest(BaseModel):
    name: str = Field(min_length=1, max_length=64)
    code: str = Field(pattern=r"^\d{4,8}$")
    enabled: bool = True


class UpdateSettingsRequest(BaseModel):
    auto_lock_time: Optional[int] = Field(default=None, ge=0, le=600)
    lock_and_leave: Optional[bool] = None
    beeper_enabled: Optional[bool] = None


@asynccontextmanager
async def lifespan(_: FastAPI):
    if not BRIDGE_TOKEN:
        logger.warning("BRIDGE_TOKEN is empty — all API endpoints will return 503 until configured.")
    elif len(BRIDGE_TOKEN) < 24:
        logger.warning("BRIDGE_TOKEN is short (<24 chars). Consider generating a stronger random secret.")
    yield


app = FastAPI(
    title="Schlong Lock Bridge",
    version="1.0.0",
    lifespan=lifespan,
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)


def _handle_schlage_error(exc: Exception) -> HTTPException:
    if isinstance(exc, HTTPException):
        return exc
    if isinstance(exc, NotAuthorizedError):
        return HTTPException(status_code=502, detail="Schlage cloud rejected credentials.")
    if isinstance(exc, SchlageError):
        logger.error("Schlage API error: %s", type(exc).__name__)
        return HTTPException(status_code=502, detail="Schlage cloud request failed.")
    logger.exception("Unexpected bridge error")
    return HTTPException(status_code=500, detail="Internal bridge error.")


@app.get("/health", dependencies=[Depends(require_bearer_token)])
async def health() -> dict[str, Any]:
    try:
        locks = await state.get_locks(force=False)
        return {"status": "ok", "version": app.version, "locks_count": len(locks)}
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.get("/locks", dependencies=[Depends(require_bearer_token)])
async def list_locks(refresh: bool = Query(default=False)) -> list[dict[str, Any]]:
    try:
        locks = await state.get_locks(force=refresh)
        return [_serialize_lock(lk) for lk in locks]
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.post("/lock/{lock_id}", dependencies=[Depends(require_bearer_token)])
async def lock_door(lock_id: str) -> dict[str, Any]:
    try:
        return await state.set_locked(lock_id, locked=True)
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.post("/unlock/{lock_id}", dependencies=[Depends(require_bearer_token)])
async def unlock_door(lock_id: str) -> dict[str, Any]:
    try:
        return await state.set_locked(lock_id, locked=False)
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.get("/locks/{lock_id}/codes", dependencies=[Depends(require_bearer_token)])
async def list_codes(lock_id: str) -> list[dict[str, Any]]:
    try:
        return await state.list_codes(lock_id)
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.post("/locks/{lock_id}/codes", dependencies=[Depends(require_bearer_token)])
async def add_code(lock_id: str, body: CreateCodeRequest) -> dict[str, Any]:
    try:
        return await state.add_code(lock_id, body.name.strip(), body.code, body.enabled)
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.delete("/locks/{lock_id}/codes/{code_id}", dependencies=[Depends(require_bearer_token)])
async def delete_code(lock_id: str, code_id: str) -> dict[str, Any]:
    try:
        return await state.delete_code(lock_id, code_id)
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.get("/locks/{lock_id}/logs", dependencies=[Depends(require_bearer_token)])
async def list_logs(lock_id: str, limit: int = Query(default=25, ge=1, le=100)) -> list[dict[str, Any]]:
    try:
        return await state.list_logs(lock_id, limit=limit)
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.patch("/locks/{lock_id}/settings", dependencies=[Depends(require_bearer_token)])
async def update_settings(lock_id: str, body: UpdateSettingsRequest) -> dict[str, Any]:
    try:
        return await state.update_settings(lock_id, body)
    except Exception as exc:
        raise _handle_schlage_error(exc)
