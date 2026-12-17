"""Device slots for ad removal. All changes run under the caller's BEGIN IMMEDIATE."""
from hashlib import sha256
import re
import secrets
import time

from flask import abort

TRANSFER_INTERVAL = 7 * 24 * 60 * 60

SCHEMA = """
CREATE TABLE IF NOT EXISTS remove_ads_access (
    license_hash TEXT PRIMARY KEY NOT NULL,
    last_transfer INTEGER
);
CREATE TABLE IF NOT EXISTS remove_ads_devices (
    license_hash TEXT NOT NULL REFERENCES remove_ads_access(license_hash),
    device_hash TEXT NOT NULL,
    slot TEXT NOT NULL UNIQUE,
    model TEXT NOT NULL,
    activated_at INTEGER NOT NULL,
    PRIMARY KEY (license_hash, device_hash)
);
"""


def read_device(body):
    device = body.get("device")
    if not isinstance(device, dict):
        abort(400)
    digest, model = device.get("hash"), device.get("model")
    if not isinstance(digest, str) or not re.fullmatch("[0-9a-f]{64}", digest):
        abort(400)
    if not isinstance(model, str) or not 1 <= len(model.strip()) <= 80 or not model.isprintable():
        abort(400)
    return digest, model.strip()


def require_device(db, license_hash):
    inserted = db.execute("INSERT OR IGNORE INTO remove_ads_access (license_hash) VALUES (?)", (license_hash,))
    return inserted.rowcount == 1


def check_access(db, license_hash, limit, device, action, replace=None):
    """Return an alternative status only if access was denied. Never evict on a status check."""
    access = db.execute(
        "SELECT last_transfer FROM remove_ads_access WHERE license_hash = ?", (license_hash,),
    ).fetchone()
    if device is None:
        # Old clients can only use codes that have not switched to device accounting.
        if access is not None:
            abort(409)
        return None

    digest, model = device
    device_hash = sha256(f"{license_hash}:{digest}".encode("ascii")).hexdigest()
    rows = db.execute(
        "SELECT device_hash, slot, model, activated_at FROM remove_ads_devices "
        "WHERE license_hash = ? ORDER BY activated_at, slot", (license_hash,),
    ).fetchall()
    if any(row["device_hash"] == device_hash for row in rows):
        return None  # Also makes retries safe if the transfer response was lost.

    now = int(time.time())
    if len(rows) >= limit:
        if action not in ("restore", "transfer"):
            return {"state": "moved"}
        last = access["last_transfer"]
        retry_at = last + TRANSFER_INTERVAL if last is not None else 0
        if action != "transfer" or retry_at > now or not any(row["slot"] == replace for row in rows):
            return {
                "state": "device_limit",
                "retryAt": retry_at if retry_at > now else 0,
                "devices": [
                    {"slot": row["slot"], "model": row["model"], "activatedAt": row["activated_at"]}
                    for row in rows
                ],
            }
        db.execute("DELETE FROM remove_ads_devices WHERE license_hash = ? AND slot = ?", (license_hash, replace))
        db.execute("UPDATE remove_ads_access SET last_transfer = ? WHERE license_hash = ?", (now, license_hash))
    elif action == "transfer":
        abort(409)  # The selected slot must still exist for this license.

    if access is None:
        require_device(db, license_hash)
    db.execute(
        "INSERT INTO remove_ads_devices (license_hash, device_hash, slot, model, activated_at) "
        "VALUES (?, ?, ?, ?, ?)", (license_hash, device_hash, secrets.token_hex(16), model, now),
    )
    return None
