"""Analyse the benchmark CSV exported by the app (Benchmark > Export CSV).

  python analyze.py edgelens_benchmark_XXXX.csv --out results/

Produces results/summary.md (table for the report / presentation) and
results/latency.png, results/breakdown.png, results/bytes.png
"""
from __future__ import annotations

import argparse
import csv
import os
import statistics
from collections import defaultdict

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

TIERS = ["DEVICE", "EDGE", "CLOUD"]
COLORS = {"DEVICE": "#2E7D32", "EDGE": "#EF6C00", "CLOUD": "#1565C0"}


def load(path: str) -> dict[str, list[dict]]:
    rows = defaultdict(list)
    with open(path) as f:
        for r in csv.DictReader(f):
            r["success"] = r["success"].lower() == "true"
            for k in ("latency_ms", "server_ms", "network_ms", "bytes_sent", "energy_uah"):
                r[k] = float(r[k]) if r.get(k) not in (None, "") else None
            rows[r["tier"]].append(r)
    return rows


def p95(values):
    s = sorted(values)
    return s[max(0, int(0.95 * len(s) + 0.999) - 1)] if s else 0.0


def stats(rows: dict[str, list[dict]]) -> dict[str, dict]:
    out = {}
    for tier in TIERS:
        ok = [r for r in rows.get(tier, []) if r["success"]]
        if not ok:
            continue
        lat = [r["latency_ms"] for r in ok]
        srv = [r["server_ms"] for r in ok if r["server_ms"] is not None]
        energy = [r["energy_uah"] for r in rows[tier] if r["energy_uah"] is not None]
        out[tier] = {
            "runs": len(rows[tier]),
            "failures": len(rows[tier]) - len(ok),
            "mean": statistics.mean(lat),
            "median": statistics.median(lat),
            "p95": p95(lat),
            "std": statistics.stdev(lat) if len(lat) > 1 else 0.0,
            "server": statistics.mean(srv) if srv else statistics.mean(lat),
            "network": statistics.mean(lat) - statistics.mean(srv) if srv else 0.0,
            "kb": statistics.mean(r["bytes_sent"] for r in ok) / 1024,
            "energy_per_run": (sum(energy) / len(rows[tier])) if energy else None,
        }
    return out


def write_summary(s: dict, path: str) -> None:
    lines = ["| Tier | Runs (fail) | Mean ms | Median ms | p95 ms | Std ms | Compute ms | Network ms | Upload KB | Battery µAh/run |",
             "|---|---|---|---|---|---|---|---|---|---|"]
    for t, v in s.items():
        e = f"{v['energy_per_run']:.1f}" if v["energy_per_run"] is not None else "n/a"
        lines.append(f"| {t} | {v['runs']} ({v['failures']}) | {v['mean']:.1f} | {v['median']:.1f} | {v['p95']:.1f} | "
                     f"{v['std']:.1f} | {v['server']:.1f} | {v['network']:.1f} | {v['kb']:.0f} | {e} |")
    if s:
        best = min(s, key=lambda t: s[t]["mean"])
        lines += ["", f"Fastest tier on average: **{best}**."]
        if "EDGE" in s and "CLOUD" in s:
            lines.append(f"Edge vs cloud speed-up: **{s['CLOUD']['mean'] / s['EDGE']['mean']:.2f}x** "
                         f"(network share: edge {s['EDGE']['network']:.0f} ms, cloud {s['CLOUD']['network']:.0f} ms).")
    with open(path, "w") as f:
        f.write("\n".join(lines) + "\n")


def plots(s: dict, out: str) -> None:
    tiers = list(s)
    fig, ax = plt.subplots(figsize=(6, 4))
    ax.bar(tiers, [s[t]["mean"] for t in tiers], color=[COLORS[t] for t in tiers],
           yerr=[[0] * len(tiers), [s[t]["p95"] - s[t]["mean"] for t in tiers]], capsize=6)
    ax.set_ylabel("End-to-end latency (ms)")
    ax.set_title("Mean latency per tier (whisker = p95)")
    fig.tight_layout(); fig.savefig(os.path.join(out, "latency.png"), dpi=150); plt.close(fig)

    fig, ax = plt.subplots(figsize=(6, 4))
    comp = [s[t]["server"] for t in tiers]
    net = [s[t]["network"] for t in tiers]
    ax.bar(tiers, comp, label="compute", color="#9E9E9E")
    ax.bar(tiers, net, bottom=comp, label="network + queueing", color="#42A5F5")
    ax.set_ylabel("ms"); ax.set_title("Latency breakdown"); ax.legend()
    fig.tight_layout(); fig.savefig(os.path.join(out, "breakdown.png"), dpi=150); plt.close(fig)

    fig, ax = plt.subplots(figsize=(6, 4))
    ax.bar(tiers, [s[t]["kb"] for t in tiers], color=[COLORS[t] for t in tiers])
    ax.set_ylabel("KB uploaded per request"); ax.set_title("Bandwidth per inference")
    fig.tight_layout(); fig.savefig(os.path.join(out, "bytes.png"), dpi=150); plt.close(fig)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("csv")
    ap.add_argument("--out", default="results")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    s = stats(load(a.csv))
    write_summary(s, os.path.join(a.out, "summary.md"))
    plots(s, a.out)
    print(open(os.path.join(a.out, "summary.md")).read())


if __name__ == "__main__":
    main()
