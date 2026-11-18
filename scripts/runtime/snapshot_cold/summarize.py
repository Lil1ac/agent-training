"""从原始样本重算各并发档的 P95、同轮胜场及快照回源次数。"""
import argparse
import gzip
import json
import math
from pathlib import Path
from statistics import median


def p95(values):
    ordered = sorted(values)
    return ordered[math.ceil(len(ordered) * 0.95) - 1]


def aggregate(rows):
    # 既给每波同等权重，也独立计算把所有成功请求合起来后的 P95。
    latencies = [ms for row in rows for ms in row["ms"] if ms is not None]
    from_release = []
    for row in rows:
        assert row["ok"] + len(row["errors"]) == len(row["ms"])
        valid = [ms for ms in row["ms"] if ms is not None]
        if valid:
            assert row["p95_ms"] == p95(valid)
            from_release.append(p95([ms + off for ms, off in zip(row["ms"], row["send_offset_ms"])
                                     if ms is not None]))
    batch = [row["p95_ms"] for row in rows if row["ok"]]
    return {
        "waves": len(rows), "success": len(latencies), "errors": sum(len(r["errors"]) for r in rows),
        "snapshot_sql": sum(r["snapshot_sql"] for r in rows), "task_sql": sum(r["task_sql"] for r in rows),
        "snapshot_sql_per_wave": [r["snapshot_sql"] for r in rows],
        "median_wave_p95_ms": round(median(batch), 3) if batch else None,
        "pooled_p95_ms": p95(latencies) if latencies else None,
        "median_p95_from_first_send_ms": round(median(from_release), 3) if from_release else None,
        "median_send_spread_ms": round(median(r["send_spread_ms"] for r in rows), 3),
        "max_send_spread_ms": max(r["send_spread_ms"] for r in rows),
    }


def paired(rows, baseline):
    ref = {(r["cycle"], r["wave"]): r["p95_ms"] for r in baseline}
    # 配对必须是相同人数、相同轮次及波次，保留差值符号以显示跨轮波动。
    deltas = {}
    for row in rows:
        base = ref[row["cycle"], row["wave"]]
        if base is not None and row["p95_ms"] is not None:
            deltas.setdefault(row["cycle"], []).append(base - row["p95_ms"])
    all_deltas = [ms for cycle in deltas.values() for ms in cycle]
    return {
        "faster_waves": sum(ms > 0 for ms in all_deltas), "matched_waves": len(all_deltas),
        "cycle_median_savings_ms": [round(median(deltas[c]), 3) for c in sorted(deltas)],
    }


def summarize(report):
    by_size = {}
    for n in report["sizes"]:
        rows = [r for r in report["rounds"] if r["size"] == n]
        baseline = [r for r in rows if r["mode"] == "DATABASE"]
        summary = {}
        for mode in ("DATABASE", "CACHE_ASIDE", "PROTECTED"):
            group = [r for r in rows if r["mode"] == mode]
            summary[mode] = aggregate(group)
            if mode != "DATABASE":
                summary[mode]["vs_database"] = paired(group, baseline)
        summary["after_eviction"] = aggregate([r for r in report["forced_cold"] if r["size"] == n])
        by_size[n] = summary
    return by_size


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("samples", type=Path)
    path = parser.parse_args().samples
    opener = gzip.open if path.suffix == ".gz" else open
    with opener(path, "rt", encoding="utf-8") as stream:
        print(json.dumps(summarize(json.load(stream)), indent=2))
