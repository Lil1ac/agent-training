"""汇总配对隔离实验。只比较同一实验的两条路径，不外推并发容量。"""
import argparse
import json
import math
from pathlib import Path
from statistics import median


def distribution(values):
    if not values or any(type(v) is not int or v <= 0 for v in values):
        raise ValueError("耗时必须是正整数微秒")
    ordered = sorted(values)
    return {"medianMs": round(median(ordered) / 1000, 3),
            "p95Ms": round(ordered[math.ceil(len(ordered) * .95) - 1] / 1000, 3)}


def paired(rows, base, candidate):
    def values(mode):
        return [r[mode] for r in rows]

    def describe(measurements):
        timers = [x["elapsedUs"] for x in measurements]
        result = distribution(timers)
        for key in ("modelCalls", "reportedTokens", "restored", "reused"):
            if not any(key in m for m in measurements):
                continue
            values = [m[key] for m in measurements]
            if any(type(v) is not int or v < 0 for v in values):
                raise ValueError("计数必须为非负整数")
            result[key] = sum(values)
        return result

    before, after = values(base), values(candidate)
    left, right = describe(before), describe(after)
    # 配对差值中位数与两组中位数相减通常不相等，两种统计量都保留。
    deltas = [a["elapsedUs"] - b["elapsedUs"] for a, b in zip(before, after)]
    return {"pairs": len(rows), base: left, candidate: right,
            "medianPairedReductionMs": round(median(deltas) / 1000, 3),
            "fasterPairs": sum(v > 0 for v in deltas)}


def summarize(directory):
    def read(name):
        return json.loads((directory / name).read_text(encoding="utf-8"))

    samples = read("edit-recovery.json")
    parallel = [{"serial": {"elapsedUs": row["serialUs"]}, "parallel": {"elapsedUs": row["parallelUs"]}}
                for row in read("fan-out.json")]
    if not samples or len(samples) != len(parallel):
        raise ValueError("两组隔离实验的样本组数必须相同且非空")
    for row in samples:
        for key in ("full", "incremental", "restart", "restore"):
            if not {"elapsedUs", "modelCalls", "reportedTokens", "restored", "reused"} <= row.get(key, {}).keys():
                raise ValueError("隔离实验缺失耗时、用量或复用计数")
    return {"fixture": "isolated-postgres-mock-25ms", "percentile": "nearest-rank",
            "fanOut": paired(parallel, "serial", "parallel"),
            "edit": paired(samples, "full", "incremental"),
            "recovery": paired(samples, "restart", "restore")}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path, help="包含 edit-recovery.json 和 fan-out.json 的目录")
    options = parser.parse_args()
    data = json.dumps(summarize(options.directory), ensure_ascii=False, indent=2)
    (options.directory / "summary.json").write_text(data + "\n", encoding="utf-8", newline="\n")
    print(data)
