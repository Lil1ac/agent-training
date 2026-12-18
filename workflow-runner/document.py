"""在无网络、只读的解析容器内提取正文。仅读取标准输入，不接受外部路径或目标地址。"""

from io import BytesIO
import json
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile

from defusedxml import ElementTree
from PIL import Image, ImageOps

MAX_BYTES = 10 * 1024 * 1024
MAX_PAGES = 32
MAX_OCR = 12
MAX_CHARS = 256000
MAX_PIXELS = 16_000_000
Image.MAX_IMAGE_PIXELS = MAX_PIXELS


def require(value):
    if not value:
        raise ValueError("invalid document")


def docx(raw):
    # 不解压到文件系统，不加载宏、嵌入对象或关系引用的其他资源。
    with ZipFile(BytesIO(raw)) as parts:
        items = parts.infolist()
        require(0 < len(items) <= 2048 and sum(p.file_size for p in items) <= 32 * 1024 * 1024)
        require(len({p.filename for p in items}) == len(items))
        require("[Content_Types].xml" in parts.namelist())
        require(not any(p.flag_bits & 1 or p.filename.lower().endswith("vbaproject.bin") for p in items))
        xml = parts.getinfo("word/document.xml")
        require(0 < xml.file_size <= 8 * 1024 * 1024)
        with parts.open(xml) as content:
            document = ElementTree.fromstring(content.read(xml.file_size + 1), forbid_dtd=True)
    spaces = ("{http://schemas.openxmlformats.org/wordprocessingml/2006/main}",
              "{http://purl.oclc.org/ooxml/wordprocessingml/main}")
    namespace = next(prefix for prefix in spaces if document.tag == prefix + "document")
    body = document.find(namespace + "body")
    require(body is not None)
    # 按原始顺序读取正文和表格中的段落，避免父段落与嵌套文本框重复遍历。
    result = []
    length = 0
    for node in body.iter():
        if node.tag == namespace + "t":
            text = node.text or ""
        elif node.tag in (namespace + "p", namespace + "br", namespace + "cr"):
            text = "\n"
        elif node.tag == namespace + "tab":
            text = "\t"
        else:
            continue
        length += len(text)
        require(length <= MAX_CHARS)
        result.append(text)
    return [{"page": 1, "method": "docx", "text": "".join(result).strip()}]


def command(args, seconds=10):
    return subprocess.run(args, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                          check=True, timeout=seconds).stdout.decode("utf8", errors="strict")


def ocr(path):
    return command(["tesseract", str(path), "stdout", "-l", "eng+chi_sim", "--psm", "6"], 20).strip()


def image(raw, kind):
    with Image.open(BytesIO(raw), formats=["PNG", "JPEG"]) as source:
        require(source.format.lower() == kind and source.width * source.height <= MAX_PIXELS
                and max(source.size) <= 12000 and getattr(source, "n_frames", 1) == 1)
        source.thumbnail((2400, 2400))
        normalized = ImageOps.exif_transpose(source).convert("RGBA")
        paper = Image.new("RGB", normalized.size, "white")
        paper.paste(normalized, mask=normalized.getchannel("A"))
        paper.convert("L").save("/tmp/scan.png")
    return [{"page": 1, "method": "ocr", "text": ocr("/tmp/scan.png")}]


def pdf(raw):
    source = Path("/tmp/source.pdf")
    source.write_bytes(raw)
    info = command(["pdfinfo", str(source)])
    count = int(re.search(r"(?m)^Pages:\s*(\d+)", info).group(1))
    require(1 <= count <= MAX_PAGES and not re.search(r"(?m)^Encrypted:\s*yes", info))
    pages = []
    scans, size = 0, 0
    for number in range(1, count + 1):
        page = str(number)
        # 单页处理使空白页不影响后续页码。只渲染缺少可读文字层的页面。
        args = ["-f", page, "-l", page]
        extracted = Path("/tmp/layer.txt")
        command(["pdftotext", *args, "-enc", "UTF-8", "-nopgbrk", str(source), str(extracted)])
        require(extracted.stat().st_size <= MAX_CHARS * 4)
        text = extracted.read_text(encoding="utf8").strip()
        method = "text"
        if not text:
            scans += 1
            require(scans <= MAX_OCR)
            command(["pdftoppm", *args, "-singlefile", "-scale-to", "2200", "-gray", "-png",
                     str(source), "/tmp/scan"])
            text = ocr("/tmp/scan.png")
            method = "ocr"
        size += len(text)
        require(size <= MAX_CHARS)
        pages.append({"page": number, "method": method, "text": text})
    return pages


def main():
    raw = sys.stdin.buffer.read(MAX_BYTES + 1)
    require(0 < len(raw) <= MAX_BYTES)
    kind = sys.argv[1]
    if kind == "pdf":
        pages = pdf(raw)
    elif kind == "docx":
        pages = docx(raw)
    else:
        pages = image(raw, kind)
    require(any(page["text"] for page in pages))
    require(sum(len(p["text"]) for p in pages) <= MAX_CHARS)
    require(not any("\x00" in p["text"] for p in pages))
    sys.stdout.buffer.write(json.dumps({"pages": pages}, ensure_ascii=False).encode("utf8"))


if __name__ == "__main__":
    main()
