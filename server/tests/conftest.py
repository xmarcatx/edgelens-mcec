import os
import sys

import cv2
import numpy as np
import pytest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
os.environ.setdefault("AUTH_MODE", "off")
os.environ.setdefault("MODEL_PATH", "/nonexistent/model.tflite")


def _jpeg(img):
    ok, buf = cv2.imencode(".jpg", img)
    assert ok
    return buf.tobytes()


@pytest.fixture
def sharp_jpeg():
    """Checkerboard: many edges, high Laplacian variance."""
    img = np.zeros((400, 600, 3), np.uint8)
    for y in range(0, 400, 20):
        for x in range(0, 600, 20):
            if (x // 20 + y // 20) % 2 == 0:
                img[y:y + 20, x:x + 20] = (255, 255, 255)
    return _jpeg(img)


@pytest.fixture
def flat_jpeg():
    img = np.full((300, 300, 3), (40, 120, 200), np.uint8)  # BGR -> #C87828
    return _jpeg(img)


@pytest.fixture
def big_jpeg():
    rng = np.random.default_rng(0)
    img = rng.integers(0, 255, (2000, 3000, 3), dtype=np.uint8)
    return _jpeg(img)
