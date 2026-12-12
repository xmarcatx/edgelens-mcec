import io

from PIL import Image

from main import make_thumbnail, parse_object_name


def test_parse_object_name():
    assert parse_object_name("observations/u1/abc.jpg") == ("u1", "abc")
    assert parse_object_name("thumbnails/u1/abc.jpg") is None
    assert parse_object_name("observations/abc.jpg") is None
    assert parse_object_name("observations/u1/readme.txt") is None


def test_make_thumbnail():
    buf = io.BytesIO()
    Image.new("RGB", (2000, 1000), "red").save(buf, format="JPEG")
    thumb = Image.open(io.BytesIO(make_thumbnail(buf.getvalue())))
    assert max(thumb.size) == 256
