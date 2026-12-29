"""Self-hosted FastAPI bridge wrapping pyschlage for remote Wi-Fi smart lock control.

Run behind HTTPS (Tailscale Funnel, Cloudflare Tunnel, or Caddy).
Configure credentials strictly via environment variables:
  SCHLAGE_EMAIL         Your Schlage Home account email
  SCHLAGE_PASSWORD      Your Schlage Home account password
  BRIDGE_TOKEN          Secret bearer token (required, >= 24 chars recommended)
  CACHE_TTL_SECONDS     Minimum seconds to cache lock state (enforced >= 10s)
  POLL_INTERVAL_SECONDS Background cloud polling interval for live alerts (enforced >= 10s)
"""

from __future__ import annotations

import asyncio
import json
import logging
import os
import secrets
import time
from collections import deque
from contextlib import asynccontextmanager
from typing import Any, AsyncIterator, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Query, status
from fastapi.responses import StreamingResponse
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
CACHE_TTL_SECONDS = max(10, int(os.getenv("CACHE_TTL_SECONDS", "25")))
POLL_INTERVAL_SECONDS = max(10, int(os.getenv("POLL_INTERVAL_SECONDS", "20")))
EVENT_HEARTBEAT_SECONDS = 15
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
    """Thread-safe wrapper around pyschlage with TTL caching, live monitoring, and SSE alerts."""

    def __init__(self) -> None:
        self._lock = asyncio.Lock()
        self._client: Optional[Schlage] = None
        self._locks_cache: dict[str, Any] = {}
        self._cache_ts: float = 0.0
        self._last_command_ts: dict[str, float] = {}

        # Live event stream state (mutated only on the asyncio event loop)
        self._baseline_initialized: bool = False
        self._last_snapshots: dict[str, dict[str, Any]] = {}
        self._seen_log_ids: dict[str, deque[str]] = {}
        self._events: deque[dict[str, Any]] = deque(maxlen=200)
        self._next_event_id: int = 1
        self._subscribers: set[asyncio.Queue[dict[str, Any]]] = set()
        self._last_poll_wall_ts: float = 0.0
        self._last_poll_error: Optional[str] = None
        self._monitor_running: bool = False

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

    def _refresh_locks_sync(self, force: bool = False) -> tuple[dict[str, Any], bool]:
        now = time.monotonic()
        if not force and self._locks_cache and (now - self._cache_ts) < CACHE_TTL_SECONDS:
            return self._locks_cache, False

        try:
            client = self._ensure_client_sync(force_reauth=False)
            locks = client.locks()
        except NotAuthorizedError:
            logger.info("Cloud session expired; re-authenticating")
            client = self._ensure_client_sync(force_reauth=True)
            locks = client.locks()

        self._locks_cache = {_safe_id(lk): lk for lk in locks}
        self._cache_ts = time.monotonic()
        return self._locks_cache, True

    def _emit_event(self, event: dict[str, Any]) -> None:
        event_id = self._next_event_id
        self._next_event_id += 1
        payload = {"id": event_id, **event}
        self._events.append(payload)

        dead: list[asyncio.Queue[dict[str, Any]]] = []
        for queue in self._subscribers:
            try:
                if queue.full():
                    try:
                        queue.get_nowait()
                    except asyncio.QueueEmpty:
                        pass
                queue.put_nowait(payload)
            except Exception:
                dead.append(queue)
        for q in dead:
            self._subscribers.discard(q)

        logger.info(
            "Event #%d emitted (type=%s, lock_id=%s, locked=%s, jammed=%s)",
            event_id,
            payload["event_type"],
            payload["lock_id"],
            payload["is_locked"],
            payload["is_jammed"],
        )

    def _fetch_latest_logs_sync(self, lock: Any, limit: int = 5) -> list[dict[str, Any]]:
        try:
            entries = lock.logs(limit=limit, sort_desc=True) or []
            return [_serialize_log(e) for e in entries]
        except Exception as exc:
            logger.debug("Could not fetch logs for lock %s: %s", _safe_id(lock), type(exc).__name__)
            return []

    def _classify_log_event(self, msg: str) -> Optional[str]:
        low = msg.lower()
        if "alarm" in low or "tamper" in low or "lockout" in low or "jam" in low:
            return "alarm"
        if "keypad" in low or "code" in low or "pin" in low:
            if "unlock" in low:
                return "code_used"
        if "battery" in low and "low" in low:
            return "low_battery"
        return None

    async def _record_and_emit(
        self,
        locks: dict[str, Any],
        check_logs_for_all: bool = False,
    ) -> None:
        self._last_poll_wall_ts = time.time()
        self._last_poll_error = None
        now_ms = int(self._last_poll_wall_ts * 1000)

        if not self._baseline_initialized:
            for lock_id, lock_obj in locks.items():
                self._last_snapshots[lock_id] = _serialize_lock(lock_obj)
                seen = self._seen_log_ids.setdefault(lock_id, deque(maxlen=50))
                if check_logs_for_all:
                    for entry in await asyncio.to_thread(self._fetch_latest_logs_sync, lock_obj, 5):
                        seen.append(entry["id"])
            self._baseline_initialized = True
            logger.info("Initial lock baseline captured (%d lock(s))", len(locks))
            return

        for lock_id, lock_obj in locks.items():
            snap = _serialize_lock(lock_obj)
            prev = self._last_snapshots.get(lock_id)
            self._last_snapshots[lock_id] = snap
            if prev is None:
                continue

            name = snap["name"]
            state_changed = (snap["is_locked"] != prev["is_locked"]) or (snap["is_jammed"] != prev["is_jammed"])
            latest_logs: list[dict[str, Any]] = []
            if state_changed or check_logs_for_all:
                latest_logs = await asyncio.to_thread(self._fetch_latest_logs_sync, lock_obj, 5)

            seen = self._seen_log_ids.setdefault(lock_id, deque(maxlen=50))
            new_logs = [entry for entry in reversed(latest_logs) if entry["id"] not in seen]
            for entry in new_logs:
                seen.append(entry["id"])

            # Detect jammed transition
            if snap["is_jammed"] and not prev["is_jammed"]:
                self._emit_event({
                    "event_type": "alarm",
                    "lock_id": lock_id,
                    "lock_name": name,
                    "message": f"{name} is jammed — check the door.",
                    "actor": "Lock",
                    "is_locked": snap["is_locked"],
                    "is_jammed": True,
                    "battery_level": snap["battery_level"],
                    "timestamp": now_ms,
                })
            elif snap["is_locked"] != prev["is_locked"]:
                # Enrich state change with most recent log entry if available
                actor = "Lock"
                event_type = "locked" if snap["is_locked"] else "unlocked"
                message = f"{name} was locked" if snap["is_locked"] else f"{name} was unlocked"
                if new_logs:
                    newest = new_logs[-1]
                    actor = newest.get("accessor_name") or "Lock"
                    if newest.get("message"):
                        message = newest["message"]
                    if not snap["is_locked"] and self._classify_log_event(message) == "code_used":
                        event_type = "code_used"
                self._emit_event({
                    "event_type": event_type,
                    "lock_id": lock_id,
                    "lock_name": name,
                    "message": message,
                    "actor": actor,
                    "is_locked": snap["is_locked"],
                    "is_jammed": snap["is_jammed"],
                    "battery_level": snap["battery_level"],
                    "timestamp": now_ms,
                })

            # Detect crossing low battery threshold (<= 20%)
            if prev["battery_level"] > 20 and snap["battery_level"] <= 20:
                self._emit_event({
                    "event_type": "low_battery",
                    "lock_id": lock_id,
                    "lock_name": name,
                    "message": f"{name} battery dropped to {snap['battery_level']}%.",
                    "actor": "Battery",
                    "is_locked": snap["is_locked"],
                    "is_jammed": snap["is_jammed"],
                    "battery_level": snap["battery_level"],
                    "timestamp": now_ms,
                })

            # Catch notable unseen log events (e.g., code unlock + auto-relock between polls)
            if not state_changed and new_logs:
                for entry in new_logs:
                    classified = self._classify_log_event(entry.get("message", ""))
                    if classified in ("alarm", "code_used"):
                        self._emit_event({
                            "event_type": classified,
                            "lock_id": lock_id,
                            "lock_name": name,
                            "message": entry["message"],
                            "actor": entry.get("accessor_name") or "Keypad",
                            "is_locked": snap["is_locked"],
                            "is_jammed": snap["is_jammed"],
                            "battery_level": snap["battery_level"],
                            "timestamp": entry.get("timestamp", now_ms),
                        })

    def get_events_since(self, since_id: int, limit: int = 50) -> list[dict[str, Any]]:
        filtered = [e for e in self._events if e["id"] > since_id]
        return filtered[-limit:]

    @property
    def latest_event_id(self) -> int:
        return self._next_event_id - 1

    def health_meta(self) -> dict[str, Any]:
        poll_age = round(time.time() - self._last_poll_wall_ts, 1) if self._last_poll_wall_ts > 0 else None
        return {
            "monitor_active": self._monitor_running,
            "poll_interval_seconds": POLL_INTERVAL_SECONDS,
            "last_poll_age_seconds": poll_age,
            "latest_event_id": self.latest_event_id,
            "last_poll_error": self._last_poll_error,
        }

    def subscribe(self) -> asyncio.Queue[dict[str, Any]]:
        queue: asyncio.Queue[dict[str, Any]] = asyncio.Queue(maxsize=100)
        self._subscribers.add(queue)
        return queue

    def unsubscribe(self, queue: asyncio.Queue[dict[str, Any]]) -> None:
        self._subscribers.discard(queue)

    async def poll_once(self, check_logs_for_all: bool = False) -> None:
        async with self._lock:
            locks, _ = await asyncio.to_thread(self._refresh_locks_sync, True)
            await self._record_and_emit(locks, check_logs_for_all=check_logs_for_all)

    async def run_monitor_loop(self) -> None:
        if not SCHLAGE_EMAIL or not SCHLAGE_PASSWORD:
            logger.warning("Monitor loop idle — SCHLAGE_EMAIL/SCHLAGE_PASSWORD not set.")
            return
        self._monitor_running = True
        backoff = POLL_INTERVAL_SECONDS
        cycle = 0
        await asyncio.sleep(1.0)
        try:
            while True:
                try:
                    check_logs = (cycle == 0) or (cycle % 3 == 0)
                    await self.poll_once(check_logs_for_all=check_logs)
                    backoff = POLL_INTERVAL_SECONDS
                    cycle += 1
                except asyncio.CancelledError:
                    raise
                except Exception as exc:
                    self._last_poll_error = type(exc).__name__
                    logger.warning("Background lock poll failed (%s); retrying in %ss", type(exc).__name__, backoff)
                    backoff = min(backoff * 2, 120)
                await asyncio.sleep(backoff)
        finally:
            self._monitor_running = False

    async def get_locks(self, force: bool = False) -> list[Any]:
        async with self._lock:
            locks, refreshed = await asyncio.to_thread(self._refresh_locks_sync, force)
            if refreshed or not self._baseline_initialized:
                await self._record_and_emit(locks, check_logs_for_all=False)
            return list(locks.values())

    async def get_lock(self, lock_id: str, force: bool = False) -> Any:
        async with self._lock:
            locks, refreshed = await asyncio.to_thread(self._refresh_locks_sync, force)
            if refreshed:
                await self._record_and_emit(locks, check_logs_for_all=False)
            lock = locks.get(lock_id)
            if lock is None and not force:
                locks, _ = await asyncio.to_thread(self._refresh_locks_sync, True)
                await self._record_and_emit(locks, check_logs_for_all=False)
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

            locks, _ = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                locks, _ = await asyncio.to_thread(self._refresh_locks_sync, True)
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
                refreshed, _ = await asyncio.to_thread(self._refresh_locks_sync, True)
                await self._record_and_emit(refreshed, check_logs_for_all=False)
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
            locks, _ = await asyncio.to_thread(self._refresh_locks_sync, False)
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
            locks, _ = await asyncio.to_thread(self._refresh_locks_sync, False)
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
            locks, _ = await asyncio.to_thread(self._refresh_locks_sync, False)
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
            locks, _ = await asyncio.to_thread(self._refresh_locks_sync, False)
            lock = locks.get(lock_id)
            if lock is None:
                raise HTTPException(status_code=404, detail="Lock not found")

            def _fetch() -> list[dict[str, Any]]:
                entries = lock.logs(limit=limit, sort_desc=True) or []
                return [_serialize_log(e) for e in entries]

            return await asyncio.to_thread(_fetch)

    async def update_settings(self, lock_id: str, body: "UpdateSettingsRequest") -> dict[str, Any]:
        async with self._lock:
            locks, _ = await asyncio.to_thread(self._refresh_locks_sync, False)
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
    monitor_task = asyncio.create_task(state.run_monitor_loop())
    try:
        yield
    finally:
        monitor_task.cancel()
        try:
            await monitor_task
        except asyncio.CancelledError:
            pass


app = FastAPI(
    title="Schlong Lock Bridge",
    version="1.1.0",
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
        return {
            "status": "ok",
            "version": app.version,
            "locks_count": len(locks),
            **state.health_meta(),
        }
    except Exception as exc:
        raise _handle_schlage_error(exc)


@app.get("/events", dependencies=[Depends(require_bearer_token)])
async def list_events(
    since_id: int = Query(default=0, ge=0),
    limit: int = Query(default=50, ge=1, le=200),
) -> dict[str, Any]:
    return {
        "latest_event_id": state.latest_event_id,
        "events": state.get_events_since(since_id=since_id, limit=limit),
    }


@app.get("/events/wait", dependencies=[Depends(require_bearer_token)])
async def wait_events(
    since_id: int = Query(default=0, ge=0),
    limit: int = Query(default=50, ge=1, le=200),
    timeout: int = Query(default=20, ge=1, le=25),
) -> dict[str, Any]:
    """Long-poll for new lock events using a standard Content-Length JSON response."""
    immediate = state.get_events_since(since_id=since_id, limit=limit) if since_id > 0 else []
    if immediate:
        return {"latest_event_id": state.latest_event_id, "events": immediate}

    queue = state.subscribe()
    try:
        try:
            event = await asyncio.wait_for(queue.get(), timeout=timeout)
            collected = [event] if event["id"] > since_id else []
            # Drain any burst of events already queued
            while len(collected) < limit:
                try:
                    extra = queue.get_nowait()
                    if extra["id"] > since_id:
                        collected.append(extra)
                except asyncio.QueueEmpty:
                    break
            return {"latest_event_id": state.latest_event_id, "events": collected}
        except asyncio.TimeoutError:
            return {"latest_event_id": state.latest_event_id, "events": []}
    finally:
        state.unsubscribe(queue)


@app.get("/events/stream", dependencies=[Depends(require_bearer_token)])
async def stream_events(
    since_id: int = Query(default=0, ge=0),
    last_event_id: Optional[str] = Header(default=None, alias="Last-Event-ID"),
) -> StreamingResponse:
    effective_since = since_id
    if effective_since == 0 and last_event_id and last_event_id.isdigit():
        effective_since = int(last_event_id)

    queue = state.subscribe()

    async def _gen() -> AsyncIterator[bytes]:
        started = time.monotonic()
        last_id = effective_since
        logger.info("SSE client connected (since_id=%d)", last_id)
        try:
            yield b"retry: 3000\n: connected\n\n"
            if last_id > 0:
                for missed in state.get_events_since(since_id=last_id, limit=50):
                    if missed["id"] > last_id:
                        last_id = missed["id"]
                    yield f"id: {missed['id']}\nevent: lock_event\ndata: {json.dumps(missed)}\n\n".encode("utf-8")

            while True:
                try:
                    event = await asyncio.wait_for(queue.get(), timeout=EVENT_HEARTBEAT_SECONDS)
                    if event["id"] > last_id:
                        last_id = event["id"]
                        yield f"id: {last_id}\nevent: lock_event\ndata: {json.dumps(event)}\n\n".encode("utf-8")
                except asyncio.TimeoutError:
                    yield b": keepalive\n\n"
        except asyncio.CancelledError:
            logger.info("SSE client stream cancelled after %.1fs", time.monotonic() - started)
            raise
        except Exception:
            logger.exception("SSE stream crashed after %.1fs", time.monotonic() - started)
            raise
        finally:
            state.unsubscribe(queue)

    return StreamingResponse(
        _gen(),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache, no-transform",
            "X-Accel-Buffering": "no",
        },
    )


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
