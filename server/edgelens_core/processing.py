"""OpenCV image processing pipeline (pixel, spatial and semantic level).

- Pixel level   : brightness, dominant colour
- Spatial level : resize, Laplacian sharpness, Canny edge density, Gaussian blur
- Semantic level: face detection (Haar cascade) + optional NN classification (LiteRT)
"""
from __future__ import annotations

import time
from dataclasses import asdict, dataclass, field
from typing import List, Optional, Tuple

import cv2
import numpy as np

from .classifier import Classifier, get_default_classifier

MAX_SIDE = 1024
_FACE_CASCADE: Optional[cv2.CascadeClassifier] = None


def _face_cascade() -> cv2.CascadeClassifier:
    global _FACE_CASCADE
    if _FACE_CASCADE is None:
        path = cv2.data.haarcascades + "haarcascade_frontalface_default.xml"
        _FACE_CASCADE = cv2.CascadeClassifier(path)
    return _FACE_CASCADE


@dataclass
class AnalysisResult:
    width: int
    height: int
    brightness: float
    sharpness: float
    edge_density: float
    dominant_color: str
    faces: List[Tuple[int, int, int, int]] = field(default_factory=list)
    labels: List[dict] = field(default_factory=list)
    processing_ms: float = 0.0
    classifier: str = "none"

    def to_dict(self) -> dict:
        d = asdict(self)
        d["faces"] = [list(f) for f in self.faces]
        d["face_count"] = len(self.faces)
        return d


def decode_image(data: bytes) -> np.ndarray:
    """Decode JPEG/PNG bytes into a BGR image. Raises ValueError on bad input."""
    if not data:
        raise ValueError("empty image")
    arr = np.frombuffer(data, dtype=np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError("cannot decode image")
    return img


def resize_max_side(img: np.ndarray, max_side: int = MAX_SIDE) -> np.ndarray:
    h, w = img.shape[:2]
    scale = max_side / float(max(h, w))
    if scale >= 1.0:
        return img
    return cv2.resize(img, (int(w * scale), int(h * scale)), interpolation=cv2.INTER_AREA)


def sharpness(gray: np.ndarray) -> float:
    """Variance of the Laplacian: low values mean a blurry photo."""
    return float(cv2.Laplacian(gray, cv2.CV_64F).var())


def edge_density(gray: np.ndarray) -> float:
    edges = cv2.Canny(gray, 80, 160)
    return float(np.count_nonzero(edges)) / edges.size


def dominant_color(img: np.ndarray, k: int = 3) -> str:
    """Dominant colour via k-means on a 32x32 thumbnail, returned as #RRGGBB."""
    small = cv2.resize(img, (32, 32), interpolation=cv2.INTER_AREA)
    data = small.reshape(-1, 3).astype(np.float32)
    criteria = (cv2.TERM_CRITERIA_EPS + cv2.TERM_CRITERIA_MAX_ITER, 10, 1.0)
    _, labels, centers = cv2.kmeans(data, k, None, criteria, 3, cv2.KMEANS_PP_CENTERS)
    counts = np.bincount(labels.flatten(), minlength=k)
    b, g, r = centers[int(np.argmax(counts))].astype(int)
    return f"#{r:02X}{g:02X}{b:02X}"


def detect_faces(gray: np.ndarray) -> List[Tuple[int, int, int, int]]:
    faces = _face_cascade().detectMultiScale(gray, scaleFactor=1.1, minNeighbors=5, minSize=(30, 30))
    return [tuple(int(v) for v in f) for f in faces]


def anonymize_faces(img: np.ndarray, faces) -> np.ndarray:
    """Privacy filter: strong Gaussian blur on every detected face (edge-side)."""
    out = img.copy()
    for (x, y, w, h) in faces:
        roi = out[y:y + h, x:x + w]
        if roi.size:
            k = max(31, (w // 3) | 1)
            out[y:y + h, x:x + w] = cv2.GaussianBlur(roi, (k, k), 0)
    return out


def encode_jpeg(img: np.ndarray, quality: int = 80, max_side: Optional[int] = None) -> bytes:
    if max_side:
        img = resize_max_side(img, max_side)
    ok, buf = cv2.imencode(".jpg", img, [int(cv2.IMWRITE_JPEG_QUALITY), quality])
    if not ok:
        raise ValueError("jpeg encoding failed")
    return buf.tobytes()


def analyze_array(img: np.ndarray, classifier: Optional[Classifier] = None) -> AnalysisResult:
    t0 = time.perf_counter()
    img = resize_max_side(img)
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    faces = detect_faces(gray)
    clf = classifier if classifier is not None else get_default_classifier()
    labels = clf.classify(img) if clf else []
    result = AnalysisResult(
        width=int(img.shape[1]),
        height=int(img.shape[0]),
        brightness=float(gray.mean()),
        sharpness=sharpness(gray),
        edge_density=edge_density(gray),
        dominant_color=dominant_color(img),
        faces=faces,
        labels=labels,
        classifier=clf.name if clf else "none",
    )
    result.processing_ms = (time.perf_counter() - t0) * 1000.0
    return result


def analyze_image(data: bytes, classifier: Optional[Classifier] = None) -> AnalysisResult:
    return analyze_array(decode_image(data), classifier)
