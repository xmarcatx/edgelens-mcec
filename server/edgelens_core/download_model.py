"""Download the MobileNet v1 quantized model used by all three tiers.

Usage:  python -m edgelens_core.download_model [target_dir]
"""
import io
import sys
import urllib.request
import zipfile

URL = ("https://storage.googleapis.com/download.tensorflow.org/models/tflite/"
       "mobilenet_v1_1.0_224_quant_and_labels.zip")


def main(target: str = "models") -> None:
    print(f"Downloading {URL} -> {target}/")
    with urllib.request.urlopen(URL, timeout=60) as r:
        zipfile.ZipFile(io.BytesIO(r.read())).extractall(target)
    print("Done.")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "models")
