import argparse
import bisect
import json
import os
import random
import shutil
import sys
import time
from datetime import datetime, timedelta, timezone

PROJECTS = [
    ("club-website", 0.10, 120.0, 300.0),
    ("ml-lab", 0.25, 850.0, 1000.0),
    ("hackathon-infra", 0.25, 1200.0, 1000.0),
    ("research-batch", 0.20, 500.0, 1000.0),
    ("dev-sandbox", 0.05, 60.0, 200.0),
    ("placement-portal", 0.15, 300.0, 400.0),
]
SPIKE_PROJECT = "research-batch"
SPIKE_FROM = 0.90
SPIKE_FACTOR = 3.0

SERVICES = [
    ("AmazonEC2", "Hrs", 0.35),
    ("AmazonS3", "GB-Mo", 0.10),
    ("AWSLambda", "Requests", 0.15),
    ("AmazonDynamoDB", "RRU", 0.10),
    ("AmazonRDS", "Hrs", 0.12),
    ("AmazonCloudWatch", "GB", 0.08),
    ("AmazonVPC", "GB", 0.10),
]
REGIONS = ["ap-south-1", "us-east-1", "eu-west-1"]


def build_tables():
    pcum, acc = [], 0.0
    for _, w, _, _ in PROJECTS:
        acc += w
        pcum.append(acc)
    scum, acc = [], 0.0
    for _, _, w in SERVICES:
        acc += w
        scum.append(acc)
    return pcum, scum


def generate(total, month_start, seed, out_path, fmt="jsonl"):
    rnd = random.Random(seed)
    pcum, scum = build_tables()
    if fmt == "csv":
        pn = [p[0] for p in PROJECTS]
        sn = [s[0] for s in SERVICES]
        su = [s[1] for s in SERVICES]
        rg = REGIONS
    else:
        pn = [json.dumps(p[0]) for p in PROJECTS]
        sn = [json.dumps(s[0]) for s in SERVICES]
        su = [json.dumps(s[1]) for s in SERVICES]
        rg = [json.dumps(r) for r in REGIONS]
    base = [p[2] / (total * p[1]) for p in PROJECTS]
    spike_idx = [p[0] for p in PROJECTS].index(SPIKE_PROJECT)
    month_seconds = 30 * 24 * 3600
    step = month_seconds / total
    t0 = month_start.timestamp()
    sums = [0.0] * len(PROJECTS)
    counts = [0] * len(PROJECTS)
    rand = rnd.random
    uniform = rnd.uniform
    spike_from_i = int(total * SPIKE_FROM)
    chunk, buf = 100000, []
    with open(out_path, "w", encoding="utf-8", newline="\n") as f:
        if fmt == "csv":
            f.write("ts,project,service,region,usage_qty,unit,cost_usd\n")
        for i in range(total):
            pi = bisect.bisect(pcum, rand() * pcum[-1])
            si = bisect.bisect(scum, rand() * scum[-1])
            cost = base[pi] * uniform(0.5, 1.5)
            if pi == spike_idx and i >= spike_from_i:
                cost *= SPIKE_FACTOR
            cost = round(cost, 8)
            qty = round(cost * (1.0 + si) * 10.0, 4)
            ts = datetime.fromtimestamp(t0 + i * step, tz=timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
            if fmt == "csv":
                buf.append("%s,%s,%s,%s,%s,%s,%s\n" % (ts, pn[pi], sn[si], rg[int(rand() * 3)], qty, su[si], cost))
            else:
                buf.append(
                    '{"ts":"%s","project":%s,"service":%s,"region":%s,"usage_qty":%s,"unit":%s,"cost_usd":%s}\n'
                    % (ts, pn[pi], sn[si], rg[int(rand() * 3)], qty, su[si], cost)
                )
            sums[pi] += cost
            counts[pi] += 1
            if len(buf) >= chunk:
                f.write("".join(buf))
                buf.clear()
        if buf:
            f.write("".join(buf))
    return sums, counts


def estimate_record_bytes(month_start, seed, fmt):
    probe = "_probe.tmp"
    n = 5000
    generate(n, month_start, seed, probe, fmt)
    size = os.path.getsize(probe)
    os.remove(probe)
    return size / n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--size-mb", type=float, default=50)
    ap.add_argument("--month", default="2026-12")
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--format", choices=["jsonl", "csv"], default="jsonl")
    ap.add_argument("--out", default=None)
    a = ap.parse_args()

    out_path = a.out or ("usage.csv" if a.format == "csv" else "usage.jsonl")
    year, mon = (int(x) for x in a.month.split("-"))
    month_start = datetime(year, mon, 1, tzinfo=timezone.utc)
    target = int(a.size_mb * 1024 * 1024)

    out_dir = os.path.dirname(os.path.abspath(out_path))
    free = shutil.disk_usage(out_dir).free
    if free < target * 1.1:
        print("not enough free disk space: need %.1f GB, have %.1f GB" % (target * 1.1 / 1e9, free / 1e9))
        sys.exit(1)

    avg = estimate_record_bytes(month_start, a.seed, a.format)
    total = int(target / avg)
    print("about %d records of ~%.0f bytes each" % (total, avg))

    started = time.time()
    sums, counts = generate(total, month_start, a.seed, out_path, a.format)
    took = time.time() - started

    summary = {
        "month": a.month,
        "seed": a.seed,
        "format": a.format,
        "records": total,
        "file_bytes": os.path.getsize(out_path),
        "projects": [
            {
                "project": p[0],
                "records": counts[k],
                "spend_usd": round(sums[k], 2),
                "suggested_budget_usd": p[3],
                "percent_of_budget": round(100.0 * sums[k] / p[3], 1),
            }
            for k, p in enumerate(PROJECTS)
        ],
    }
    with open(out_path + ".summary.json", "w", encoding="utf-8") as f:
        json.dump(summary, f, indent=2)
    print("wrote %s (%.2f GB) in %.0f s, %.0f records/s" % (out_path, summary["file_bytes"] / 1e9, took, total / took))
    for row in summary["projects"]:
        print("%-18s spend %9.2f  budget %7.1f  %6.1f%%" % (row["project"], row["spend_usd"], row["suggested_budget_usd"], row["percent_of_budget"]))


if __name__ == "__main__":
    main()
