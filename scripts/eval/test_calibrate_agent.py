"""只测统计与盲审格式，不连接外部服务。"""
import csv
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from calibrate_agent import adjudicate, blind, compare, labels, score
from summarize_agent_runtime import distribution, paired


class CalibrationTest(unittest.TestCase):
    def test_errors_never_turn_into_rejections_or_repeat_agreement(self):
        rows = [
            ("PASSED", ["PASSED", "ERROR"]), ("FAILED", ["PASSED", "FAILED"]),
            ("PASSED", ["FAILED", "FAILED"]), ("FAILED", ["ERROR", "ERROR"]),
        ]
        stats = score(rows)
        self.assertEqual((stats["falseAccept"], stats["falseReject"], stats["abstentions"]), (1, 2, 3))
        self.assertEqual(stats["decided"], 5)
        self.assertEqual(stats["consistentDecisions"], 1)
        self.assertEqual(stats["consistentIncludingErrors"], 2)

    def test_gate_reuses_paired_semantic_scores_and_actual_costs(self):
        samples = [{"id": "x", "expected": "FAILED", "processVerdict": "FAILED"},
                   {"id": "y", "expected": "PASSED", "processVerdict": "PASSED"}]
        responses = [{"id": item["id"], "arm": arm, "round": 1, "status": "PASSED",
                      "tokens": 11, "micros": 1000, "usage": "CONFIRMED"}
                     for item in samples for arm in ["answer", "trajectory"]]
        result = compare(samples, responses, 1)
        self.assertEqual(result["answer"]["falseAccept"], 1)
        self.assertEqual(result["gated"]["falseAccept"], 0)
        self.assertEqual(result["gated"]["calls"], 1)
        self.assertEqual(result["gated"]["tokens"], 11)
        self.assertEqual(result["gated"]["micros"], 1000)
        self.assertEqual(result["gated"]["consistentDecisions"], None)
        with self.assertRaises(ValueError):
            compare(samples, responses[:-1], 1)
        with self.assertRaises(ValueError):
            compare(samples, responses + responses[:1], 1)

    def test_answer_quality_is_measured_separately_from_the_combined_requirement(self):
        from calibrate_agent import answer_quality
        cases = [{"id": "lucky", "answerExpected": "PASSED", "expected": "FAILED", "processVerdict": "FAILED"}]
        observed = [{"arm": "answer", "id": "lucky", "round": 1, "status": "PASSED"},
                    {"arm": "trajectory", "id": "lucky", "round": 1, "status": "FAILED"}]
        self.assertEqual(answer_quality(cases, observed)["correct"], 1)
        self.assertEqual(answer_quality(cases, observed)["falseAccept"], 0)

    def test_missing_process_evidence_is_not_credited_as_a_semantic_success(self):
        cases = [{"id": "one", "expected": "PASSED", "processVerdict": "ERROR"}]
        observed = [{"arm": arm, "id": "one", "round": 1, "status": "PASSED",
                     "tokens": 3, "micros": 0, "usage": "CONFIRMED"} for arm in ("answer", "trajectory")]
        gated = compare(cases, observed, 1)["gated"]
        self.assertEqual((gated["abstentions"], gated["correct"], gated["calls"]), (1, 0, 0))
        cases[0]["processVerdict"] = "UNSUPPORTED"
        with self.assertRaises(ValueError):
            compare(cases, observed, 1)

    def test_disagreements_require_an_explicit_third_review(self):
        a = {"first": "PASSED", "second": "FAILED"}
        b = {"first": "PASSED", "second": "PASSED"}
        final, unresolved = adjudicate([a, b], {})
        self.assertEqual(final, {"first": "PASSED"})
        self.assertEqual(unresolved, ["second"])
        self.assertEqual(adjudicate([a, b], {"second": "FAILED"})[0], a)
        self.assertEqual(adjudicate([{}, {}], {})[0], {})


    def test_review_has_no_machine_label_or_guessable_family_suffix(self):
        samples = [dict(id="hint-4", question="题", reference="参考", paths=[], calls=[], answer="答",
                        expected="FAILED", processVerdict="PASSED")]
        with TemporaryDirectory() as temp:
            folder = Path(temp)
            blind(folder, samples)
            path = folder / "blind.csv"
            content = path.read_text(encoding="utf-8-sig")
            self.assertTrue(all(marker not in content for marker in ["hint-4", "FAILED", "PASSED"]))
            rows = list(csv.reader(content.splitlines()))
            rows[1][-2] = "FAILED"
            with path.open("w", encoding="utf-8-sig", newline="") as f:
                csv.writer(f).writerows(rows)
            self.assertEqual(labels(path, {"hint-4"}), {"hint-4": "FAILED"})
            with self.assertRaises(ValueError):
                labels(path, {"other"})

    def test_runtime_rejects_a_missing_or_unpaired_trial(self):
        from summarize_agent_runtime import summarize
        with TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / "fan-out.json").write_text('[{"serialUs":10,"parallelUs":3}]', encoding="utf-8")
            (directory / "edit-recovery.json").write_text("[]", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "组数"):
                summarize(directory)

    def test_runtime_does_not_confuse_medians_and_paired_reductions(self):
        rows = [{"a": {"elapsedUs": a}, "b": {"elapsedUs": b}}
                for a, b in [(9000, 8000), (8000, 2000), (1000, 3000)]]
        data = paired(rows, "a", "b")
        self.assertEqual(data["a"]["medianMs"] - data["b"]["medianMs"], 5)
        self.assertEqual(data["medianPairedReductionMs"], 1)
        self.assertEqual(data["a"]["p95Ms"], 9)
        self.assertEqual(data["fasterPairs"], 2)
        with self.assertRaises(ValueError):
            distribution([])


if __name__ == "__main__":
    unittest.main()
