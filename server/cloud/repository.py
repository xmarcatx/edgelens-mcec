"""Cloud persistence: Firestore (documents) + Cloud Storage (images).

The in-memory implementation is used by the unit tests and by the local
docker-compose "fake cloud", so the 3-tier flow can be tried without GCP.
"""
from __future__ import annotations

import threading
import time
import uuid
from typing import List, Protocol


class ObservationRepository(Protocol):
    def save(self, uid: str, doc: dict, image: bytes) -> str: ...
    def list(self, limit: int = 50) -> List[dict]: ...
    def stats(self) -> dict: ...


def _label_of(doc: dict) -> str:
    labels = (doc.get("analysis") or {}).get("labels") or doc.get("labels") or []
    if labels and isinstance(labels[0], dict):
        return labels[0].get("label", "unknown")
    return labels[0] if labels else "unknown"


class InMemoryRepository:
    def __init__(self):
        self._docs: dict[str, dict] = {}
        self._images: dict[str, bytes] = {}
        self._lock = threading.Lock()

    def save(self, uid: str, doc: dict, image: bytes) -> str:
        obs_id = uuid.uuid4().hex
        with self._lock:
            self._docs[obs_id] = {**doc, "id": obs_id, "uid": uid, "createdAt": time.time(),
                                  "imagePath": f"observations/{uid}/{obs_id}.jpg"}
            self._images[obs_id] = image
        return obs_id

    def list(self, limit: int = 50) -> List[dict]:
        with self._lock:
            docs = sorted(self._docs.values(), key=lambda d: d["createdAt"], reverse=True)
        return docs[:limit]

    def stats(self) -> dict:
        with self._lock:
            docs = list(self._docs.values())
        by_label: dict[str, int] = {}
        for d in docs:
            by_label[_label_of(d)] = by_label.get(_label_of(d), 0) + 1
        return {"observations": len(docs), "byLabel": by_label}


class GcpRepository:
    """Firestore collection `observations` + bucket `<GCS_BUCKET>/observations/<uid>/<id>.jpg`."""

    def __init__(self, bucket_name: str, collection: str = "observations"):
        from google.cloud import firestore, storage

        self.db = firestore.Client()
        self.bucket = storage.Client().bucket(bucket_name)
        self.collection = collection
        self._firestore = firestore

    def save(self, uid: str, doc: dict, image: bytes) -> str:
        ref = self.db.collection(self.collection).document()
        path = f"observations/{uid}/{ref.id}.jpg"
        self.bucket.blob(path).upload_from_string(image, content_type="image/jpeg")
        ref.set({**doc, "uid": uid, "imagePath": path, "createdAt": self._firestore.SERVER_TIMESTAMP})
        label = _label_of(doc).replace(".", "_").replace("/", "_")
        self.db.collection("stats").document("global").set(
            {"observations": self._firestore.Increment(1), "byLabel": {label: self._firestore.Increment(1)}},
            merge=True,
        )
        return ref.id

    def list(self, limit: int = 50) -> List[dict]:
        q = (self.db.collection(self.collection)
             .order_by("createdAt", direction=self._firestore.Query.DESCENDING).limit(limit))
        out = []
        for snap in q.stream():
            d = snap.to_dict()
            d["id"] = snap.id
            if hasattr(d.get("createdAt"), "timestamp"):
                d["createdAt"] = d["createdAt"].timestamp()
            out.append(d)
        return out

    def stats(self) -> dict:
        snap = self.db.collection("stats").document("global").get()
        return snap.to_dict() if snap.exists else {"observations": 0, "byLabel": {}}
