"""Optional neural-network classifier (MobileNet .tflite) executed with LiteRT.

The SAME model file used on the phone (app/src/main/assets) can be mounted on
the edge and in the cloud, so the three tiers run the same NN.
If the runtime or the model is missing the pipeline still works (OpenCV only).

Model: mobilenet_v1_1.0_224_quant.tflite + labels_mobilenet_quant_v1_224.txt
(download with `python -m edgelens_core.download_model`).
"""
from __future__ import annotations

import logging
import os
from typing import List, Optional

import cv2
import numpy as np

log = logging.getLogger(__name__)

DEFAULT_MODEL = os.environ.get("MODEL_PATH", "/models/mobilenet_v1_1.0_224_quant.tflite")
DEFAULT_LABELS = os.environ.get("LABELS_PATH", "/models/labels_mobilenet_quant_v1_224.txt")


def _load_interpreter_class():
    try:
        from ai_edge_litert.interpreter import Interpreter  # LiteRT (new name of TFLite)
        return Interpreter
    except Exception:  # pragma: no cover - depends on installed runtime
        try:
            from tflite_runtime.interpreter import Interpreter
            return Interpreter
        except Exception:
            return None


class Classifier:
    name = "base"

    def classify(self, bgr: np.ndarray, top_k: int = 3) -> List[dict]:
        raise NotImplementedError


class LiteRtClassifier(Classifier):
    name = "litert-mobilenet"

    def __init__(self, model_path: str, labels_path: str, threads: int = 2):
        interpreter_cls = _load_interpreter_class()
        if interpreter_cls is None:
            raise RuntimeError("LiteRT runtime not installed")
        self.interpreter = interpreter_cls(model_path=model_path, num_threads=threads)
        self.interpreter.allocate_tensors()
        self.input = self.interpreter.get_input_details()[0]
        self.output = self.interpreter.get_output_details()[0]
        with open(labels_path, encoding="utf-8") as f:
            self.labels = [line.strip() for line in f if line.strip()]

    def classify(self, bgr: np.ndarray, top_k: int = 3) -> List[dict]:
        _, h, w, _ = self.input["shape"]
        rgb = cv2.cvtColor(cv2.resize(bgr, (int(w), int(h))), cv2.COLOR_BGR2RGB)
        if self.input["dtype"] == np.uint8:
            tensor = rgb.astype(np.uint8)[None, ...]
        else:
            tensor = ((rgb.astype(np.float32) - 127.5) / 127.5)[None, ...]
        self.interpreter.set_tensor(self.input["index"], tensor)
        self.interpreter.invoke()
        out = self.interpreter.get_tensor(self.output["index"])[0]
        scale, zero = self.output.get("quantization", (0.0, 0))
        scores = (out.astype(np.float32) - zero) * scale if scale else out.astype(np.float32)
        idx = np.argsort(scores)[::-1][:top_k]
        return [
            {"label": self.labels[i] if i < len(self.labels) else str(i), "score": round(float(scores[i]), 4)}
            for i in idx
        ]


_default: Optional[Classifier] = None
_loaded = False


def get_default_classifier() -> Optional[Classifier]:
    """Lazily load the classifier once; returns None if unavailable."""
    global _default, _loaded
    if not _loaded:
        _loaded = True
        if os.path.exists(DEFAULT_MODEL) and os.path.exists(DEFAULT_LABELS):
            try:
                _default = LiteRtClassifier(DEFAULT_MODEL, DEFAULT_LABELS)
                log.info("LiteRT classifier loaded from %s", DEFAULT_MODEL)
            except Exception as exc:  # pragma: no cover
                log.warning("Classifier unavailable: %s", exc)
        else:
            log.info("No model at %s: running OpenCV-only analysis", DEFAULT_MODEL)
    return _default
