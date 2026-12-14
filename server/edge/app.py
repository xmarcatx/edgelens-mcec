"""EdgeLens EDGE node (Flask, runs on your PC inside Docker).

Mobile  --HTTP/REST-->  Edge  --HTTP/REST (via Load Balancer)-->  Cloud

Responsibilities of the edge tier:
  * /analyze       low-latency OpenCV (+NN) analysis close to the user
  * /observations  privacy filter (faces blurred), data reduction (resize +
                   JPEG re-encoding), local cache, store-and-forward to cloud
  * /stats         bandwidth saved, pending uploads (used in the evaluation)
"""
from __future__ import annotations

import json
import logging
import os
import threading
import time

from flask import Flask, jsonify, request

from edgelens_core import anonymize_faces, decode_image, encode_jpeg
from edgelens_core.auth import AuthError, resolve_uid
from edgelens_core.processing import analyze_array, resize_max_side

from .cloud_client import CloudClient
from .store import EdgeStore

log = logging.getLogger("edge")


def create_app(store: EdgeStore | None = None, cloud: CloudClient | None = None,
               start_forwarder: bool = True) -> Flask:
    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = 20 * 1024 * 1024
    store = store or EdgeStore(os.environ.get("DB_PATH", "data/edge.db"), os.environ.get("IMAGE_DIR", "data/images"))
    cloud = cloud or CloudClient(os.environ.get("CLOUD_URL"))
    forward_side = int(os.environ.get("FORWARD_MAX_SIDE", "640"))
    forward_quality = int(os.environ.get("FORWARD_QUALITY", "70"))
    app.extensions["edge_store"] = store
    app.extensions["cloud_client"] = cloud

    def _uid() -> str:
        return resolve_uid(request.headers.get("Authorization"), request.headers.get("X-User-Id"))

    def _image_bytes() -> bytes:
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
        from edgelens_core.classifier import get_default_classifier
        clf = get_default_classifier()
        return jsonify(status="ok", tier="edge", classifier=clf.name if clf else "none",
                       cloud_configured=cloud.configured, time=time.time())

    @app.post("/analyze")
    def analyze():
        _uid()
        t0 = time.perf_counter()
        data = _image_bytes()
        result = analyze_array(decode_image(data)).to_dict()
        result.update(tier="edge", bytes_received=len(data), server_ms=(time.perf_counter() - t0) * 1000)
        return jsonify(result)

    @app.post("/observations")
    def submit_observation():
        uid = _uid()
        data = _image_bytes()
        metadata = json.loads(request.form.get("metadata", "{}"))
        # Resize BEFORE analysing: face boxes must be in the same coordinates
        # as the image we blur (analyze_array works on the resized image).
        img = resize_max_side(decode_image(data))
        analysis = analyze_array(img)
        safe = anonymize_faces(img, analysis.faces)  # privacy: faces never leave the edge
        reduced = encode_jpeg(safe, quality=forward_quality, max_side=forward_side)
        analysis_dict = analysis.to_dict()
        obs_id = store.add(uid, metadata, analysis_dict, reduced, bytes_in=len(data))
        forwarded, cloud_id, error = False, None, None
        try:
            cloud_id = cloud.post_observation(reduced, metadata, analysis_dict, uid,
                                              request.headers.get("Authorization"))
            store.mark_forwarded(obs_id, cloud_id)
            forwarded = True
        except Exception as exc:  # cloud down -> keep it in the outbox
            error = str(exc)
            store.mark_failed(obs_id, error)
        return jsonify(id=obs_id, forwarded=forwarded, cloud_id=cloud_id, error=error,
                       analysis=analysis_dict, bytes_in=len(data), bytes_out=len(reduced)), 201

    @app.get("/observations")
    def list_observations():
        limit = min(int(request.args.get("limit", 50)), 200)
        rows = store.list(limit)
        for r in rows:
            r.pop("image_path", None)
        return jsonify(rows)

    @app.get("/stats")
    def stats():
        return jsonify(store.stats())

    if start_forwarder:
        threading.Thread(target=forward_loop, args=(store, cloud), daemon=True).start()
    return app


def forward_pending(store: EdgeStore, cloud: CloudClient) -> int:
    """Upload pending observations; returns how many were forwarded."""
    done = 0
    for row in store.pending():
        try:
            with open(row["image_path"], "rb") as f:
                image = f.read()
            cloud_id = cloud.post_observation(image, row["metadata"], row["analysis"], row["uid"])
            store.mark_forwarded(row["id"], cloud_id)
            done += 1
        except Exception as exc:
            store.mark_failed(row["id"], str(exc))
            break  # cloud probably down: retry at next cycle
    return done


def forward_loop(store: EdgeStore, cloud: CloudClient) -> None:
    interval = float(os.environ.get("RETRY_SECONDS", "30"))
    while True:
        time.sleep(interval)
        if cloud.configured:
            n = forward_pending(store, cloud)
            if n:
                log.info("forwarded %d pending observations", n)


def main() -> None:  # python -m edge.app
    logging.basicConfig(level=logging.INFO)
    create_app().run(host="0.0.0.0", port=int(os.environ.get("PORT", "5000")))


if __name__ == "__main__":
    main()
