"""离线复算随仓库保存的实验。不需要密钥、服务或本地编译产物。"""
import hashlib
import unittest

import calibrate_agent as grades
import summarize_agent_runtime as runtime


RECORDS = grades.ROOT / "docs/verification/agent-runtime"


class PublishedEvidenceTest(unittest.TestCase):
    def test_both_runtime_trials_match_the_raw_paired_samples(self):
        for folder in (RECORDS, RECORDS / "replication"):
            with self.subTest(trial=folder.name):
                self.assertEqual(runtime.summarize(folder), grades.read(folder / "summary.json"))

    def test_judge_reports_match_their_fixtures_and_paired_scores(self):
        for split, (name, _) in grades.SETS.items():
            with self.subTest(split=split):
                folder = RECORDS / split
                data = grades.read(folder / "dataset.json")
                self.assertEqual(data["split"], split)
                # 记录生成于 LF 工作区，Windows 检出变更行尾不等于换题。
                source = grades.LAB / f"src/test/resources/{name}.json"
                digest = hashlib.sha256(source.read_text(encoding="utf-8").encode("utf-8")).hexdigest()
                self.assertEqual(digest, data["fixtureSHA256"])
                ids = {item["id"] for item in data["samples"]}
                self.assertEqual(grades.labels(folder / "blind.csv", ids), dict.fromkeys(ids, ""))
                self.assertEqual(grades.compute_report(folder), grades.read(folder / "report.json"))

    def test_recorded_usage_covers_every_decision_and_local_read(self):
        # 这里锁定文档里的这批实测值，不对下一次模型采样规定相同的用量或回答。
        live = grades.read(RECORDS / "live.json")
        grade = live["submission"]["assertions"]["agentGrading"]
        ledger = grade["ledger"]
        self.assertEqual(len(ledger), 11)
        self.assertTrue(all(row["state"] == "CONFIRMED" for row in ledger))
        self.assertEqual(sum(row["lane"] == "GRADING" for row in ledger),
                         grade["hiddenDecisions"] + grade["semanticCalls"])
        self.assertEqual(sum(row["tokens"] for row in ledger), 2387)
        self.assertEqual(sum(row["micros"] for row in ledger), 395360)

        cases = [live["context"]["assertions"]["agentContext"],
                 *live["contextExtensions"]["assertions"]["agentContext"].values()]
        self.assertEqual(len(cases), 4)
        for case in cases:
            self.assertEqual(case["full"]["answer"], case["bounded"]["answer"])
            self.assertLessEqual(max(case["bounded"]["inputBytes"]), 4096)
            for arm in ("full", "bounded"):
                row = case[arm]
                self.assertEqual(row["toolCalls"], 1)
                self.assertEqual(row["reads"], len(row["readOffsets"]))
                self.assertEqual(row["modelCalls"], len(row["inputBytes"]))
        for arm, tokens, decisions in [("full", 8601, 8), ("bounded", 4542, 12)]:
            self.assertEqual(sum(case[arm]["totalTokens"] for case in cases), tokens)
            self.assertEqual(sum(case[arm]["modelCalls"] for case in cases), decisions)
