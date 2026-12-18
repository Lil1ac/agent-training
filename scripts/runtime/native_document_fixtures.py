"""独立解析验收使用的合成资料。内存生成，无需网络、办公软件或用户原件。"""

from io import BytesIO
from zipfile import ZipFile, ZIP_DEFLATED
from zlib import compress


def word(xml=None):
    out = BytesIO()
    with ZipFile(out, "w", ZIP_DEFLATED) as archive:
        archive.writestr("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Override PartName="/word/document.xml"
          ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
        archive.writestr("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument"
          Target="word/document.xml"/></Relationships>""")
        archive.writestr("word/document.xml", xml or """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
          <w:body><w:p><w:r><w:t>天文实验室</w:t></w:r></w:p>
          <w:tbl><w:tr><w:tc><w:p><w:r><w:t>木星</w:t></w:r></w:p></w:tc>
          <w:tc><w:p><w:r><w:t>四号展厅</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
          <w:p><w:r><w:t>预约时间为周四</w:t></w:r></w:p></w:body></w:document>""")
    return out.getvalue()


def word_lines(text):
    from xml.sax.saxutils import escape
    paragraphs = "".join("<w:p><w:r><w:t>" + escape(line) + "</w:t></w:r></w:p>" for line in text.splitlines())
    return word('<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
                '<w:body>' + paragraphs + '</w:body></w:document>')


def sheet(text="PLAN 2026", font=None):
    from PIL import Image, ImageDraw, ImageFont
    from pathlib import Path

    image = Image.new("L", (1200, 360), 255)
    fonts = [font] if font else ["C:/Windows/Fonts/arial.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"]
    selected = next((p for p in fonts if Path(p).is_file()), "DejaVuSans.ttf")
    ImageDraw.Draw(image).text((90, 90), text, fill=0, font=ImageFont.truetype(selected, 96))
    return image


def picture(fmt, text="PLAN 2026", font=None):
    out = BytesIO()
    sheet(text, font).save(out, format=fmt, quality=95)
    return out.getvalue()


def pdf(scanned=True):
    """第一张带文字层，第二张只嵌入扫描像素。"""
    def stream(data, params=b""):
        return b"<< " + params + b" /Length %d >>\nstream\n" % len(data) + data + b"\nendstream"

    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R 6 0 R] /Count 2 >>" if scanned
        else b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 180] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        stream(b"BT /F1 27 Tf 60 90 Td (Library opens Monday) Tj ET"),
    ]
    if scanned:
        image = sheet("MOON 426")
        objects.extend([
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 180] /Resources << /XObject << /P 7 0 R >> >> /Contents 8 0 R >>",
            stream(compress(image.tobytes()), b"/Type /XObject /Subtype /Image /Width 1200 /Height 360 "
                                             b"/BitsPerComponent 8 /ColorSpace /DeviceGray /Filter /FlateDecode"),
            stream(b"q 600 0 0 180 0 0 cm /P Do Q"),
        ])
    raw = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = []
    for i, body in enumerate(objects, 1):
        offsets.append(len(raw))
        raw += b"%d 0 obj\n" % i + body + b"\nendobj\n"
    start = len(raw)
    raw += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objects) + 1)
    for offset in offsets:
        raw += b"%010d 00000 n \n" % offset
    raw += b"trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objects) + 1, start)
    return bytes(raw)
