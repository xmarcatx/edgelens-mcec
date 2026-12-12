"""Load test of the /analyze endpoint on the EDGE node or the CLOUD load balancer.

Shows latency vs concurrency and, for the cloud, how requests are spread over the
VM instances of the Managed Instance Group (autoscaling + load balancing).

  python load_test.py --url http://192.168.1.10:5000 --image photo.jpg --requests 200 --concurrency 8
  python load_test.py --url http://<LB_IP> --image photo.jpg --requests 2000 --concurrency 32 --out cloud.csv
"""
from __future__ import annotations

import argparse
import collections
import csv
import statistics
import time
from concurrent.futures import ThreadPoolExecutor, as_completed

import requests


def one_request(session: requests.Session, url: str, image: bytes) -> dict:
    t0 = time.perf_counter()
    try:
        r = session.post(f"{url.rstrip('/')}/analyze", files={"image": ("img.jpg", image, "image/jpeg")}, timeout=60)
        latency = (time.perf_counter() - t0) * 1000
        body = r.json() if r.ok else {}
        return {"ok": r.ok, "status": r.status_code, "latency_ms": latency,
                "server_ms": body.get("server_ms"), "tier": body.get("tier"), "instance": body.get("instance", "")}
    except requests.RequestException as exc:
        return {"ok": False, "status": 0, "latency_ms": (time.perf_counter() - t0) * 1000,
                "server_ms": None, "tier": None, "instance": str(exc)[:60]}


def percentile(values, p):
    if not values:
        return 0.0
    s = sorted(values)
    return s[min(len(s) - 1, max(0, int(round(p / 100 * len(s) + 0.5)) - 1))]


def run(url: str, image_path: str, n: int, concurrency: int) -> list[dict]:
    image = open(image_path, "rb").read()
    session = requests.Session()
    adapter = requests.adapters.HTTPAdapter(pool_connections=concurrency, pool_maxsize=concurrency)
    session.mount("http://", adapter)
    session.mount("https://", adapter)
    results = []
    start = time.perf_counter()
    with ThreadPoolExecutor(concurrency) as pool:
        futures = [pool.submit(one_request, session, url, image) for _ in range(n)]
        for i, f in enumerate(as_completed(futures), 1):
            res = f.result()
            res["t_s"] = time.perf_counter() - start
            results.append(res)
            if i % max(1, n // 10) == 0:
                print(f"  {i}/{n} done")
    return results


def summarize(results: list[dict], elapsed: float) -> str:
    ok = [r for r in results if r["ok"]]
    lat = [r["latency_ms"] for r in ok]
    srv = [r["server_ms"] for r in ok if r["server_ms"] is not None]
    lines = [
        f"requests: {len(results)}  ok: {len(ok)}  errors: {len(results) - len(ok)}",
        f"throughput: {len(ok) / elapsed:.1f} req/s",
    ]
    if lat:
        lines.append(f"latency ms: mean {statistics.mean(lat):.1f}  median {statistics.median(lat):.1f}  "
                     f"p95 {percentile(lat, 95):.1f}  max {max(lat):.1f}")
    if srv:
        lines.append(f"server processing ms: mean {statistics.mean(srv):.1f}  -> network+queue ≈ "
                     f"{statistics.mean(lat) - statistics.mean(srv):.1f} ms")
    inst = collections.Counter(r["instance"] for r in ok if r["instance"])
    if inst:
        lines.append("requests per instance: " + ", ".join(f"{k}={v}" for k, v in inst.most_common()))
    return "\n".join(lines)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--url", required=True)
    ap.add_argument("--image", required=True)
    ap.add_argument("--requests", type=int, default=100)
    ap.add_argument("--concurrency", type=int, default=4)
    ap.add_argument("--out", help="CSV with one row per request")
    a = ap.parse_args()
    t0 = time.perf_counter()
    results = run(a.url, a.image, a.requests, a.concurrency)
    print(summarize(results, time.perf_counter() - t0))
    if a.out:
        with open(a.out, "w", newline="") as f:
            w = csv.DictWriter(f, fieldnames=["t_s", "ok", "status", "latency_ms", "server_ms", "tier", "instance"])
            w.writeheader()
            w.writerows(results)
        print(f"saved {a.out}")


if __name__ == "__main__":
    main()
