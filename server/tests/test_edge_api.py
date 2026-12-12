import io
import json

import pytest

from edge.app import create_app, forward_pending
from edge.store import EdgeStore


class FakeCloud:
    def __init__(self, up=True):
        self.up = up
        self.received = []

    configured = True

    def post_observation(self, image, metadata, analysis, uid, authorization=None):
        if not self.up:
            raise ConnectionError("cloud down")
        self.received.append((len(image), metadata, uid))
        return f"cloud-{len(self.received)}"


@pytest.fixture
def setup(tmp_path):
    store = EdgeStore(str(tmp_path / "edge.db"), str(tmp_path / "img"))
    cloud = FakeCloud()
    app = create_app(store, cloud, start_forwarder=False)
    return app.test_client(), store, cloud


def _post(client, url, jpeg, **form):
    data = {"image": (io.BytesIO(jpeg), "p.jpg"), **form}
    return client.post(url, data=data, content_type="multipart/form-data", headers={"X-User-Id": "u1"})


def test_health(setup):
    client, _, _ = setup
    body = client.get("/health").get_json()
    assert body["status"] == "ok" and body["tier"] == "edge"


def test_analyze(setup, sharp_jpeg):
    client, _, _ = setup
    r = _post(client, "/analyze", sharp_jpeg)
    assert r.status_code == 200
    body = r.get_json()
    assert body["tier"] == "edge" and body["bytes_received"] == len(sharp_jpeg)
    assert {"sharpness", "brightness", "edge_density", "face_count", "server_ms"} <= body.keys()


def test_analyze_without_image_is_400(setup):
    client, _, _ = setup
    assert client.post("/analyze").status_code == 400


def test_observation_is_reduced_and_forwarded(setup, big_jpeg):
    client, store, cloud = setup
    r = _post(client, "/observations", big_jpeg, metadata=json.dumps({"lat": 41.9, "lon": 12.5}))
    assert r.status_code == 201
    body = r.get_json()
    assert body["forwarded"] and body["cloud_id"] == "cloud-1"
    assert body["bytes_out"] < body["bytes_in"]
    assert cloud.received[0][1]["lat"] == 41.9 and cloud.received[0][2] == "u1"
    assert store.stats()["bandwidth_saving"] > 0.5


def test_store_and_forward_when_cloud_down(setup, sharp_jpeg):
    client, store, cloud = setup
    cloud.up = False
    body = _post(client, "/observations", sharp_jpeg, metadata="{}").get_json()
    assert not body["forwarded"]
    assert store.stats()["pending"] == 1
    cloud.up = True
    assert forward_pending(store, cloud) == 1
    assert store.stats()["pending"] == 0
    listed = client.get("/observations").get_json()
    assert listed[0]["forwarded"] and "image_path" not in listed[0]
