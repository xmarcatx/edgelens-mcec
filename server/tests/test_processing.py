import numpy as np
import pytest

from edgelens_core import anonymize_faces, decode_image, encode_jpeg
from edgelens_core.processing import analyze_image, resize_max_side


def test_sharp_image_has_higher_sharpness_than_flat(sharp_jpeg, flat_jpeg):
    sharp = analyze_image(sharp_jpeg, classifier=None)
    flat = analyze_image(flat_jpeg, classifier=None)
    assert sharp.sharpness > 100 * max(flat.sharpness, 1e-6)
    assert sharp.edge_density > flat.edge_density


def test_dominant_color_of_flat_image(flat_jpeg):
    r = analyze_image(flat_jpeg, classifier=None)
    red, green, blue = (int(r.dominant_color[i:i + 2], 16) for i in (1, 3, 5))
    assert abs(red - 200) < 6 and abs(green - 120) < 6 and abs(blue - 40) < 6


def test_large_image_is_resized(big_jpeg):
    r = analyze_image(big_jpeg, classifier=None)
    assert max(r.width, r.height) == 1024
    assert r.processing_ms > 0


def test_decode_rejects_garbage():
    with pytest.raises(ValueError):
        decode_image(b"not an image")
    with pytest.raises(ValueError):
        decode_image(b"")


def test_anonymize_blurs_only_face_region():
    rng = np.random.default_rng(1)
    img = rng.integers(0, 255, (200, 200, 3), dtype=np.uint8)
    out = anonymize_faces(img, [(50, 50, 80, 80)])
    assert np.array_equal(out[:40], img[:40])  # outside untouched
    assert out[50:130, 50:130].std() < img[50:130, 50:130].std() / 2  # inside blurred


def test_encode_reduces_size(big_jpeg):
    img = decode_image(big_jpeg)
    small = encode_jpeg(img, quality=70, max_side=640)
    assert len(small) < len(big_jpeg) / 5
    assert max(resize_max_side(img, 640).shape[:2]) == 640
