"""离线汇总知识问答评分复跑。标准输出只含聚合指标和样本指纹。"""

import argparse
import hashlib
import json
from collections import Counter
from pathlib import Path
from xml.etree.ElementTree import ParseError
from zipfile import BadZipFile

CRITERIA = ("CORRECTNESS", "COMPLETENESS", "GROUNDEDNESS")
DECISIONS = ("PASSED", "FAILED")
REVIEW = "REVIEW_REQUIRED"
RESPONSES = ("VALID", "INVALID_RESPONSE", "UNAVAILABLE")
TEACHER_LABELS = {"通过": "PASSED", "未通过": "FAILED", "证据不足": "INSUFFICIENT", None: "MISSING", "": "MISSING"}


class InvalidEvidence(ValueError):
    pass


def require(condition, message):
    if not condition:
        raise InvalidEvidence(message)


def read_samples(path):
    raw = path.read_bytes()
    data = json.loads(raw.decode("utf-8-sig"))
    require(data["schemaVersion"] == 1, "不支持的样本版本")
    samples = {item["id"]: item for item in data["samples"]}
    require(samples and len(samples) == len(data["samples"]), "样本为空或有重复编号")
    require(all(isinstance(key, str) and key for key in samples), "样本编号无效")
    return samples, hashlib.sha256(raw).hexdigest()


def read_journal(path, samples, digest):
    with path.open(encoding="utf-8-sig") as stream:
        manifest = json.loads(stream.readline())
        require(
            manifest["type"] == "manifest" and manifest["schemaVersion"] == 1
            and manifest["samplesSha256"] == digest and manifest["sampleCount"] == len(samples),
            "复跑日志的样本版本、指纹或数量与样本文件不一致",
        )
        attempts = manifest["attemptsPerSample"]
        require(type(attempts) is int and attempts >= 2, "一致性比较至少需要两次计划复跑")
        started, results = set(), {}
        for line in stream:
            row = json.loads(line)
            kind, sample_id, attempt = row["type"], row["sampleId"], row["attempt"]
            require(
                sample_id in samples and row["scenario"] == samples[sample_id]["scenario"]
                and type(attempt) is int and 1 <= attempt <= attempts,
                "复跑日志包含未知样本、不同场景或超出计划的轮次",
            )
            key = (sample_id, attempt)
            if kind == "started":
                require(key not in started, "复跑日志包含重复的开跑记录")
                started.add(key)
                continue
            require(kind == "result" and key in started and key not in results,
                    "复跑日志包含重复结果、无开跑记录的结果或未知记录")
            require(row["responseStatus"] in RESPONSES, "未知回包状态")
            judgments = {item["code"]: item["status"] for item in row["judgments"]}
            require(
                len(row["judgments"]) == len(CRITERIA) and judgments.keys() == set(CRITERIA)
                and all(value in (*DECISIONS, REVIEW) for value in judgments.values()),
                "复跑结果缺失评分维度、包含重复评分或未知评分状态",
            )
            results[key] = (row["responseStatus"], judgments)
    return attempts, started, results


def read_teacher_workbook(path, samples):
    try:
        from openpyxl import load_workbook
        from openpyxl.utils.exceptions import InvalidFileException
    except ImportError as error:
        raise InvalidEvidence("读取盲评工作簿需要 openpyxl") from error

    try:
        workbook = load_workbook(path, read_only=True)
    except InvalidFileException as error:
        raise InvalidEvidence("盲评输入必须是可读取的 Excel 工作簿") from error
    try:
        rows = workbook["教师盲评"].iter_rows(min_row=9, max_col=7, values_only=True)
        require(next(rows)[4:] == ("答案正确", "要点完整", "依据充分"), "盲评工作簿表头不匹配")
        labels = {}
        for sample_id, question, answer, evidence, *values in rows:
            if all(value is None for value in (sample_id, question, answer, evidence, *values)):
                continue
            require(sample_id in samples and sample_id not in labels, "盲评工作簿含未知或重复样本")
            sample = samples[sample_id]
            # 盲评旧模板无版本号，以生成模板时展示的题目、答卷和证据逐项绑定。
            citation = sample["requiredCitation"]
            expected_question = sample["question"] + "\n预期要点 " + "\n".join(sample["expectedFacts"])
            if citation:
                expected_question += "\n要求引用 [" + citation + "]"
            expected_evidence = "\n\n".join(
                ("引用标识 [" + hit["citation"] + "]\n" if hit.get("citation") else "") + hit["text"]
                for hit in sample["evidence"]
            ) or "（未返回检索片段）"
            require(
                (question, answer, evidence) == (expected_question, sample["answer"], expected_evidence),
                "盲评工作簿内容不匹配当前样本版本",
            )
            require(all(value in TEACHER_LABELS for value in values), "盲评工作簿含未知标注")
            labels[sample_id] = dict(zip(CRITERIA, (TEACHER_LABELS[value] for value in values)))
        require(labels.keys() == samples.keys(), "盲评工作簿缺少样本行")
        return labels
    finally:
        workbook.close()


def rate(numerator, denominator):
    return {"numerator": numerator, "denominator": denominator,
            "rate": round(numerator / denominator, 6) if denominator else None}


def teacher_metrics(valid, labels, criteria):
    annotations = Counter(row[code] for row in labels.values() for code in criteria)
    comparisons = Counter(
        (labels[sample_id][code], judgments[code])
        for (sample_id, _), judgments in valid.items()
        for code in criteria
        if labels[sample_id][code] in DECISIONS
    )
    negative = sum(comparisons["FAILED", auto] for auto in DECISIONS)
    positive = sum(comparisons["PASSED", auto] for auto in DECISIONS)
    deferred = sum(comparisons[teacher, REVIEW] for teacher in DECISIONS)
    return {
        "annotations": {name: annotations[name] for name in (*DECISIONS, "INSUFFICIENT", "MISSING")},
        "deferredOnLabeledValid": rate(deferred, negative + positive + deferred),
        "falseAcceptance": rate(comparisons["FAILED", "PASSED"], negative),
        "falseRejection": rate(comparisons["PASSED", "FAILED"], positive),
    }


def summarize(samples, digest, attempts, started, results, labels=None):
    valid = {key: decisions for key, (status, decisions) in results.items() if status == "VALID"}
    statuses = Counter(status for status, _ in results.values())
    expected = len(samples) * attempts
    complete_valid = [
        [valid[sample_id, attempt] for attempt in range(1, attempts + 1)]
        for sample_id in samples
        if all((sample_id, attempt) in valid for attempt in range(1, attempts + 1))
    ]

    def criteria_metrics(codes):
        vectors = [
            [tuple(judgments[code] for code in codes) for judgments in rounds]
            for rounds in complete_valid
        ]
        decisive = [rows for rows in vectors if all(value in DECISIONS for row in rows for value in row)]
        return {
            "stable": rate(sum(len(set(rows)) == 1 for rows in vectors), len(vectors)),
            "stableAmongDecisive": rate(sum(len(set(rows)) == 1 for rows in decisive), len(decisive)),
            "reviewAmongValidJudgments": rate(
                sum(row[code] == REVIEW for row in valid.values() for code in codes), len(valid) * len(codes)),
            "teacher": None if labels is None else teacher_metrics(valid, labels, codes),
        }

    return {
        "schemaVersion": 1,
        "samplesSha256": digest,
        "samples": len(samples),
        "attemptsPerSample": attempts,
        "expectedAttempts": expected,
        "unstartedAttempts": expected - len(started),
        "unconfirmedAttempts": len(started) - len(results),
        "complete": len(results) == expected,
        "responseCounts": {status: statuses[status] for status in RESPONSES},
        "samplesWithAllValidAttempts": len(complete_valid),
        "reviewAmongValidAttempts": rate(sum(REVIEW in row.values() for row in valid.values()), len(valid)),
        "reviewAmongRecordedAttempts": rate(
            sum(REVIEW in row.values() for _, row in results.values()), len(results)),
        "allCriteria": criteria_metrics(CRITERIA),
        "byCriterion": {code: criteria_metrics((code,)) for code in CRITERIA},
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--samples", type=Path, required=True)
    parser.add_argument("--journal", type=Path, required=True)
    parser.add_argument("--teacher-workbook", type=Path)
    args = parser.parse_args()
    try:
        samples, digest = read_samples(args.samples)
        attempts, started, results = read_journal(args.journal, samples, digest)
        labels = read_teacher_workbook(args.teacher_workbook, samples) if args.teacher_workbook else None
    except InvalidEvidence as error:
        parser.error(str(error))
    except (OSError, KeyError, TypeError, StopIteration, ValueError, BadZipFile, ParseError):
        parser.error("输入无法读取或缺少必需字段")
    print(json.dumps(summarize(samples, digest, attempts, started, results, labels), indent=2))


if __name__ == "__main__":
    main()
