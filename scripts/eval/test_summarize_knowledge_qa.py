import io
import json
import unittest
from unittest.mock import Mock

from summarize_knowledge_qa import CRITERIA, REVIEW, InvalidEvidence, read_journal, summarize


class KnowledgeQaSummaryTest(unittest.TestCase):
    def setUp(self):
        self.samples = {key: {"scenario": "fixture", "answer": "private-example"} for key in ("a", "b")}
        self.digest = "a" * 64
        self.passed = dict.fromkeys(CRITERIA, "PASSED")
        self.review = dict.fromkeys(CRITERIA, REVIEW)
        self.manifest = {
            "type": "manifest", "schemaVersion": 1, "sampleCount": 2,
            "attemptsPerSample": 3, "samplesSha256": self.digest,
        }
        self.started = {"type": "started", "sampleId": "a", "attempt": 1, "scenario": "fixture"}
        self.result = {
            **self.started, "type": "result", "responseStatus": "VALID",
            "judgments": [{"code": code, "status": status} for code, status in self.passed.items()],
        }

    def parse(self, *rows, digest=None):
        path = Mock()
        path.open.return_value = io.StringIO("".join(json.dumps(row) + "\n" for row in (self.manifest, *rows)))
        return read_journal(path, self.samples, digest or self.digest)

    def test_parses_partial_journal_and_keeps_missing_attempts_visible(self):
        attempts, started, results = self.parse(self.started, self.result, {**self.started, "attempt": 2})
        metrics = summarize(self.samples, self.digest, attempts, started, results)
        self.assertFalse(metrics["complete"])
        self.assertEqual(metrics["unstartedAttempts"], 4)
        self.assertEqual(metrics["unconfirmedAttempts"], 1)
        self.assertIsNone(metrics["allCriteria"]["stable"]["rate"])
        self.assertNotIn("private-example", json.dumps(metrics))

    def test_rejects_duplicate_attempt_and_different_sample_version(self):
        with self.assertRaisesRegex(InvalidEvidence, "重复结果"):
            self.parse(self.started, self.result, self.result)
        with self.assertRaisesRegex(InvalidEvidence, "重复的开跑"):
            self.parse(self.started, self.started)
        with self.assertRaisesRegex(InvalidEvidence, "指纹"):
            self.parse(self.started, self.result, digest="b" * 64)
        with self.assertRaisesRegex(InvalidEvidence, "未知样本"):
            self.parse({**self.started, "sampleId": "unknown"})

    def test_invalid_responses_are_counted_but_excluded_from_stability(self):
        results = {("a", attempt): ("INVALID_RESPONSE", self.review) for attempt in (1, 2, 3)}
        results.update({("b", attempt): ("VALID", self.passed) for attempt in (1, 2, 3)})
        metrics = summarize(self.samples, self.digest, 3, set(results), results)
        self.assertTrue(metrics["complete"])
        self.assertEqual(metrics["allCriteria"]["stable"]["denominator"], 1)
        self.assertEqual(metrics["reviewAmongValidAttempts"]["numerator"], 0)
        self.assertEqual(metrics["reviewAmongRecordedAttempts"]["numerator"], 3)

    def test_teacher_rates_use_decisive_labels_and_keep_deferrals(self):
        labels = {
            "a": dict(zip(CRITERIA, ("FAILED", "PASSED", "MISSING"))),
            "b": dict(zip(CRITERIA, ("INSUFFICIENT", "PASSED", "MISSING"))),
        }
        results = {
            ("a", 1): ("VALID", dict(zip(CRITERIA, ("PASSED", "FAILED", "PASSED")))),
            ("b", 1): ("VALID", self.review),
            ("b", 2): ("UNAVAILABLE", self.review),
        }
        metrics = summarize(self.samples, self.digest, 3, set(results), results, labels)["allCriteria"]["teacher"]
        self.assertEqual(metrics["falseAcceptance"], {"numerator": 1, "denominator": 1, "rate": 1.0})
        self.assertEqual(metrics["falseRejection"], {"numerator": 1, "denominator": 1, "rate": 1.0})
        self.assertEqual(metrics["deferredOnLabeledValid"]["denominator"], 3)
        self.assertEqual(metrics["deferredOnLabeledValid"]["numerator"], 1)
        self.assertEqual(metrics["annotations"]["MISSING"], 2)
        self.assertEqual(metrics["annotations"]["INSUFFICIENT"], 1)

    def test_blank_annotations_have_no_rate(self):
        labels = {sample_id: dict.fromkeys(CRITERIA, "MISSING") for sample_id in self.samples}
        results = {("a", 1): ("VALID", self.passed)}
        metrics = summarize(self.samples, self.digest, 3, set(results), results, labels)["allCriteria"]["teacher"]
        self.assertEqual(metrics["falseAcceptance"], {"numerator": 0, "denominator": 0, "rate": None})
        self.assertIsNone(metrics["falseRejection"]["rate"])


if __name__ == "__main__":
    unittest.main()
