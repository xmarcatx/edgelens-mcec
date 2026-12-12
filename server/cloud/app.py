"""EdgeLens CLOUD service (Flask + gunicorn container).

The same image is deployed twice by Terraform:
  * Cloud Run (serverless, autoscaling 0..N)       -> /api/*   (storage + retrieval)
  * Compute Engine Managed Instance Group (VMs,
    CPU autoscaler) behind the HTTP Load Balancer   -> /analyze (heavy compute)
"""
from __future__ import annotations

import json
import logging
import os
import time

from flask import Flask, jsonify, request

from edgelens_core import decode_image
from edgelens_core.auth import AuthError, resolve_uid
from edgelens_core.processing import analyze_array

from .repository import GcpRepository, InMemoryRepository, ObservationRepository


def build_repository() -> ObservationRepository:
    if os.environ.get("REPOSITORY", "memory") == "gcp":
        return GcpRepository(os.environ["GCS_BUCKET"])
    return InMemoryRepository()


def create_app(repo: ObservationRepository | None = None) -> Flask:
    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = 20 * 1024 * 1024
    repo = repo or build_repository()
    instance = os.environ.get("K_REVISION") or os.environ.get("HOSTNAME", "local")

    def _uid() -> str:
        return resolve_uid(request.headers.get("Authorization"), request.headers.get("X-User-Id"),
                           edge_key=request.headers.get("X-Edge-Key"))

    def _image() -> bytes:
        f = request.files.get("image")
        if f is None:
            raise ValueError("missing 'image' file part")
        return f.read()

    @app.errorhandler(ValueError)
    def bad_request(exc):
        return jsonify(error=str(exc)), 400

    @app.errorhandler(AuthError)
    def unauthorized(exc):
        return jsonify(error=str(exc)), 401

    @app.get("/health")
    def health():
        return jsonify(status="ok", tier="cloud", instance=instance, time=time.time())

    @app.post("/analyze")
    def analyze():
        _uid()
        t0 = time.perf_counter()
        data = _image()
        result = analyze_array(decode_image(data)).to_dict()
        result.update(tier="cloud", instance=instance, bytes_received=len(data),
                      server_ms=(time.perf_counter() - t0) * 1000)
        return jsonify(result)

    @app.post("/api/observations")
    def create_observation():
        uid = _uid()
        data = _image()
        doc = json.loads(request.form.get("metadata", "{}"))
        if "analysis" not in doc:  # direct mobile->cloud (2-tier path): analyse here
            doc["analysis"] = analyze_array(decode_image(data)).to_dict()
        doc.setdefault("source", "mobile")
        obs_id = repo.save(uid, doc, data)
        return jsonify(id=obs_id), 201

    @app.get("/api/observations")
    def list_observations():
        _uid()
        return jsonify(repo.list(min(int(request.args.get("limit", 50)), 200)))

    @app.get("/api/stats")
    def stats():
        return jsonify(repo.stats())

    return app


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO)
    create_app().run(host="0.0.0.0", port=int(os.environ.get("PORT", "8080")))
