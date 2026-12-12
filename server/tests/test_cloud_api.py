import io
import json

import pytest

from cloud.app import create_app
from cloud.repository import InMemoryRepository


@pytest.fixture
def client():
    repo = InMemoryRepository()
    return create_app(repo).test_client(), repo


def test_direct_mobile_upload_is_analysed(client, sharp_jpeg):
    c, repo = client
    r = c.post("/api/observations", data={"image": (io.BytesIO(sharp_jpeg), "a.jpg"),
                                          "metadata": json.dumps({"lat": 1.0})},
               content_type="multipart/form-data", headers={"X-User-Id": "u9"})
    assert r.status_code == 201
    doc = repo.list()[0]
    assert doc["uid"] == "u9" and doc["source"] == "mobile" and "sharpness" in doc["analysis"]


def test_edge_upload_keeps_edge_analysis(client, flat_jpeg):
    c, repo = client
    meta = {"analysis": {"labels": [{"label": "cat", "score": 0.9}]}, "source": "edge"}
    c.post("/api/observations", data={"image": (io.BytesIO(flat_jpeg), "a.jpg"), "metadata": json.dumps(meta)},
           content_type="multipart/form-data")
    assert repo.list()[0]["analysis"]["labels"][0]["label"] == "cat"
    assert c.get("/api/stats").get_json()["byLabel"] == {"cat": 1}
    assert len(c.get("/api/observations").get_json()) == 1


def test_analyze_reports_cloud_tier(client, sharp_jpeg):
    c, _ = client
    body = c.post("/analyze", data={"image": (io.BytesIO(sharp_jpeg), "a.jpg")},
                  content_type="multipart/form-data").get_json()
    assert body["tier"] == "cloud" and body["face_count"] == 0


def test_firebase_mode_requires_token(client, monkeypatch, flat_jpeg):
    c, _ = client
    monkeypatch.setenv("AUTH_MODE", "firebase")
    r = c.post("/analyze", data={"image": (io.BytesIO(flat_jpeg), "a.jpg")}, content_type="multipart/form-data")
    assert r.status_code == 401


def test_edge_shared_key_bypasses_token(client, monkeypatch, flat_jpeg):
    c, repo = client
    monkeypatch.setenv("AUTH_MODE", "firebase")
    monkeypatch.setenv("EDGE_SHARED_KEY", "s3cret")
    r = c.post("/api/observations", data={"image": (io.BytesIO(flat_jpeg), "a.jpg"), "metadata": "{}"},
               content_type="multipart/form-data", headers={"X-Edge-Key": "s3cret", "X-User-Id": "u5"})
    assert r.status_code == 201 and repo.list()[0]["uid"] == "u5"
