"""使用部署时构建的解析镜像，实测段落、表格、文字层和扫描页。"""

import os
from pathlib import Path
import sys
import unittest
from uuid import uuid4

from execution import Executor, JobError
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts/runtime"))
from native_document_fixtures import pdf, picture, word


@unittest.skipUnless(os.environ.get("RUNNER_DOCUMENT_IMAGE"), "需本机 Docker 和固定的文档镜像 ID")
class DocumentTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.executor = Executor("test-" + uuid4().hex, {"document": os.environ["RUNNER_DOCUMENT_IMAGE"]}, "")

    def test_paragraph_table_and_invalid_input(self):
        doc, = self.executor.run("docx", word())["pages"]
        self.assertEqual(doc["method"], "docx")
        self.assertEqual(doc["text"].split(), ["天文实验室", "木星", "四号展厅", "预约时间为周四"])
        for kind, data in (("docx", word("<invalid/>")), ("pdf", b"%PDF-truncated"),
                           ("png", picture("JPEG")), ("jpeg", b"not an image")):
            with self.subTest(kind=kind), self.assertRaises(JobError):
                self.executor.run(kind, data)

    def test_mixed_pdf(self):
        first, second = self.executor.run("pdf", pdf())["pages"]
        self.assertEqual((first["page"], first["method"], first["text"]), (1, "text", "Library opens Monday"))
        self.assertEqual((second["page"], second["method"]), (2, "ocr"))
        self.assertIn("MOON426", "".join(second["text"].split()))

    def test_both_image_formats(self):
        for fmt in ["PNG", "JPEG"]:
            page, = self.executor.run(fmt.lower(), picture(fmt))["pages"]
            self.assertEqual(page["method"], "ocr")
            self.assertIn("PLAN2026", "".join(page["text"].split()))

    @unittest.skipUnless(os.environ.get("TEST_CHINESE_FONT"), "中文 OCR 样本需要本机中文字体")
    def test_chinese(self):
        raw = picture("PNG", "中文教学计划", os.environ["TEST_CHINESE_FONT"])
        result, = self.executor.run("png", raw)["pages"]
        self.assertIn("中文教学计划", "".join(result["text"].split()))


if __name__ == "__main__":
    unittest.main()
