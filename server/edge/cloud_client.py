"""Edge -> Cloud REST client (HTTP through the Google Cloud Load Balancer)."""
from __future__ import annotations

import json
import os
from typing import Optional

import requests


class CloudClient:
    def __init__(self, base_url: Optional[str], timeout: float = 10.0, session: Optional[requests.Session] = None):
        self.base_url = (base_url or "").rstrip("/")
        self.timeout = timeout
        self.session = session or requests.Session()

    @property
    def configured(self) -> bool:
        return bool(self.base_url)

    def health(self) -> bool:
        if not self.configured:
            return False
        try:
            return self.session.get(f"{self.base_url}/health", timeout=3).ok
        except requests.RequestException:
            return False

    def post_observation(self, image: bytes, metadata: dict, analysis: dict, uid: str,
                         authorization: Optional[str] = None) -> str:
        if not self.configured:
            raise ConnectionError("CLOUD_URL not configured")
        payload = dict(metadata)
        payload["analysis"] = analysis
        payload["source"] = "edge"
        headers = {"X-User-Id": uid}
        edge_key = os.environ.get("EDGE_SHARED_KEY")
        if edge_key:
            headers["X-Edge-Key"] = edge_key
        if authorization:
            headers["Authorization"] = authorization
        resp = self.session.post(
            f"{self.base_url}/api/observations",
            files={"image": ("image.jpg", image, "image/jpeg")},
            data={"metadata": json.dumps(payload)},
            headers=headers,
            timeout=self.timeout,
        )
        resp.raise_for_status()
        return resp.json()["id"]
