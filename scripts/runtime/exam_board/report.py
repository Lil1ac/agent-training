"""汇总指定实验标签的原始结果。CSV 只包含可公开的指标，不包含测试令牌或考生成绩。"""
import argparse
import csv
import json
from pathlib import Path
from statistics import median
from collections import defaultdict


def read_rows(directory, labels):
    rows = []
    for label in labels:
        for file in sorted(directory.glob(f"{label}-*.json")):
            if file.name.endswith(".raw.json"):
                continue
            data = json.loads(file.read_text(encoding="utf-8"))
            times = data.pop("times")
            rows.append(
                dict(
                    label=label,
                    **data,
                    p50_ms=times["med"],
                    p95_ms=times["p(95)"],
                    p99_ms=times["p(99)"],
                )
            )
    return rows


def main():
    p = argparse.ArgumentParser()
    p.add_argument("directory", type=Path)
    p.add_argument("--labels", nargs="+", default=["study"])
    p.add_argument("--csv", type=Path)
    args = p.parse_args()
    rows = read_rows(args.directory, args.labels)
    if not rows:
        raise ValueError("没有找到对应的完整采样窗口")
    if args.csv:
        keys = list(dict.fromkeys(k for r in rows for k in r))
        with args.csv.open("w", encoding="utf-8", newline="") as f:
            out = csv.DictWriter(f, keys, lineterminator="\n")
            out.writeheader()
            out.writerows(rows)
    groups = defaultdict(list)
    for row in rows:
        groups[row["label"], row["profile"], row["mode"]].append(row)
    for name, runs in groups.items():
        stats = {
            k: round(median(x[k] for x in runs), 3)
            for k in ["p95_ms", "p99_ms", "pg_cpu_cores", "jvm_cpu_cores", "redis_bytes"]
        }
        n = sum(x["read_hits"] + x["read_fallbacks"] for x in runs)
        print(
            *name,
            dict(
                rounds=len(runs),
                **stats,
                reads=sum(x["reads"] for x in runs),
                errors=sum(x["bad"] for x in runs),
                dropped=sum(x["dropped"] for x in runs),
                cache_hit_pct=round(100 * sum(x["read_hits"] for x in runs) / n, 2) if n else None,
            ),
        )


if __name__ == "__main__":
    main()
