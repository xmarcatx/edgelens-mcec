"""Serverless Cloud Function (2nd gen), triggered by Cloud Storage `object.finalized`.

Every time an observation image lands in the bucket (from the Cloud Run API or
directly from the app via Firebase Storage) it:
  1. creates a 256 px thumbnail in thumbnails/<uid>/<docId>.jpg
  2. links it to the Firestore document observations/<docId>
  3. increments the global counter stats/global.images
"""
from __future__ import annotations

import io
from typing import Optional, Tuple

import functions_framework

THUMB_SIZE = (256, 256)


def parse_object_name(name: str) -> Optional[Tuple[str, str]]:
    """observations/<uid>/<docId>.jpg -> (uid, docId); None for anything else."""
    parts = name.split("/")
    if len(parts) != 3 or parts[0] != "observations" or not parts[2].lower().endswith((".jpg", ".jpeg")):
        return None
    return parts[1], parts[2].rsplit(".", 1)[0]


def make_thumbnail(data: bytes) -> bytes:
    from PIL import Image, ImageOps

    img = ImageOps.exif_transpose(Image.open(io.BytesIO(data))).convert("RGB")
    img.thumbnail(THUMB_SIZE)
    out = io.BytesIO()
    img.save(out, format="JPEG", quality=80)
    return out.getvalue()


@functions_framework.cloud_event
def on_image_uploaded(cloud_event):
    from google.cloud import firestore, storage

    data = cloud_event.data
    parsed = parse_object_name(data["name"])
    if parsed is None:  # thumbnails and other objects are ignored (no trigger loops)
        return
    uid, doc_id = parsed
    bucket = storage.Client().bucket(data["bucket"])
    thumb_path = f"thumbnails/{uid}/{doc_id}.jpg"
    bucket.blob(thumb_path).upload_from_string(
        make_thumbnail(bucket.blob(data["name"]).download_as_bytes()), content_type="image/jpeg")

    db = firestore.Client()
    db.collection("observations").document(doc_id).set({"thumbnailPath": thumb_path}, merge=True)
    db.collection("stats").document("global").set(
        {"images": firestore.Increment(1), "lastUpload": firestore.SERVER_TIMESTAMP}, merge=True)
    print(f"thumbnail created for {data['name']}")
