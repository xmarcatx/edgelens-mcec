"""Local SQLite cache on the edge node (store-and-forward outbox).

Observations are kept locally so the edge keeps working when the cloud is
unreachable; a background forwarder uploads pending rows later.
"""
from __future__ import annotations

import json
import os
import sqlite3
import threading
import time
import uuid
from typing import List, Optional

SCHEMA = """
CREATE TABLE IF NOT EXISTS observations (
    id TEXT PRIMARY KEY,
    uid TEXT NOT NULL,
    created_at REAL NOT NULL,
    metadata TEXT NOT NULL,
    analysis TEXT NOT NULL,
    image_path TEXT NOT NULL,
    bytes_in INTEGER NOT NULL,
    bytes_out INTEGER NOT NULL,
    forwarded INTEGER NOT NULL DEFAULT 0,
    cloud_id TEXT,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error TEXT
);
"""


class EdgeStore:
    def __init__(self, db_path: str, image_dir: str):
        self.db_path = db_path
        self.image_dir = image_dir
        os.makedirs(image_dir, exist_ok=True)
        if os.path.dirname(db_path):
            os.makedirs(os.path.dirname(db_path), exist_ok=True)
        self._lock = threading.Lock()
        self._conn = sqlite3.connect(db_path, check_same_thread=False)
        self._conn.row_factory = sqlite3.Row
        self._conn.executescript(SCHEMA)

    def add(self, uid: str, metadata: dict, analysis: dict, image: bytes, bytes_in: int) -> str:
        obs_id = uuid.uuid4().hex
        path = os.path.join(self.image_dir, f"{obs_id}.jpg")
        with open(path, "wb") as f:
            f.write(image)
        with self._lock:
            self._conn.execute(
                "INSERT INTO observations (id, uid, created_at, metadata, analysis, image_path, bytes_in, bytes_out)"
                " VALUES (?,?,?,?,?,?,?,?)",
                (obs_id, uid, time.time(), json.dumps(metadata), json.dumps(analysis), path, bytes_in, len(image)),
            )
            self._conn.commit()
        return obs_id

    def mark_forwarded(self, obs_id: str, cloud_id: str) -> None:
        with self._lock:
            self._conn.execute(
                "UPDATE observations SET forwarded=1, cloud_id=?, last_error=NULL WHERE id=?", (cloud_id, obs_id)
            )
            self._conn.commit()

    def mark_failed(self, obs_id: str, error: str) -> None:
        with self._lock:
            self._conn.execute(
                "UPDATE observations SET attempts=attempts+1, last_error=? WHERE id=?", (error[:500], obs_id)
            )
            self._conn.commit()

    def pending(self, limit: int = 20) -> List[dict]:
        with self._lock:
            rows = self._conn.execute(
                "SELECT * FROM observations WHERE forwarded=0 ORDER BY created_at LIMIT ?", (limit,)
            ).fetchall()
        return [self._row(r) for r in rows]

    def get(self, obs_id: str) -> Optional[dict]:
        with self._lock:
            row = self._conn.execute("SELECT * FROM observations WHERE id=?", (obs_id,)).fetchone()
        return self._row(row) if row else None

    def list(self, limit: int = 50) -> List[dict]:
        with self._lock:
            rows = self._conn.execute(
                "SELECT * FROM observations ORDER BY created_at DESC LIMIT ?", (limit,)
            ).fetchall()
        return [self._row(r) for r in rows]

    def stats(self) -> dict:
        with self._lock:
            r = self._conn.execute(
                "SELECT COUNT(*) n, COALESCE(SUM(forwarded),0) fwd, COALESCE(SUM(bytes_in),0) bin,"
                " COALESCE(SUM(bytes_out),0) bout FROM observations"
            ).fetchone()
        saved = 1.0 - (r["bout"] / r["bin"]) if r["bin"] else 0.0
        return {
            "observations": r["n"],
            "forwarded": r["fwd"],
            "pending": r["n"] - r["fwd"],
            "bytes_in": r["bin"],
            "bytes_out": r["bout"],
            "bandwidth_saving": round(saved, 4),
        }

    @staticmethod
    def _row(r: sqlite3.Row) -> dict:
        d = dict(r)
        d["metadata"] = json.loads(d["metadata"])
        d["analysis"] = json.loads(d["analysis"])
        d["forwarded"] = bool(d["forwarded"])
        return d
