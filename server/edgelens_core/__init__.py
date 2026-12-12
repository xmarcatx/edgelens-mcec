"""Shared image-analysis core used by BOTH the Edge node and the Cloud service.

Running exactly the same code on the edge (your PC, Docker) and in the cloud
(Cloud Run / Compute Engine) makes the edge-vs-cloud latency comparison fair:
the only differences are the network path and the hardware.
"""

from .processing import AnalysisResult, analyze_image, anonymize_faces, encode_jpeg, decode_image

__all__ = ["AnalysisResult", "analyze_image", "anonymize_faces", "encode_jpeg", "decode_image"]
