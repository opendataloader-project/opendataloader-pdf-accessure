"""Compare two output trees, byte for byte, then after removing the run-dependent parts.

    python3 -I compare.py <tree-a> <tree-b> [--skip-html]

Run-dependent parts (found by running one jar twice on the same input):
  - JSON: keys "performance", "generated_at" and timing keys at any depth
  - PDF: the trailer /ID, dates, stream lengths and xref offsets; Flate streams are compared
    inflated; the layers of an annotated PDF (/OCGs, /Order, /ON, /OFF) are compared sorted,
    since core writes them in no fixed order
HTML: an <img> is rewritten to one form (src, alt, style), so that an image without a
description compares equal whether it has alt="" (core, accessure) or no alt (the formatted-html
branch of opendataloader-pdf).

--skip-html leaves the .html files out, to compare the other outputs of a run with formatted HTML
against a run with core's HTML.

Prints a table per file kind and the first differences that remain; exits 1 if any remain.
"""
import collections
import json
import os
import re
import sys

VOLATILE_KEYS = {"performance", "generated_at", "generatedAt", "durationMs"}
PDF_ID = re.compile(rb"/ID\s*\[\s*<[0-9A-Fa-f]*>\s*<[0-9A-Fa-f]*>\s*\]")
PDF_STREAM = re.compile(rb"(<<(?:(?!>>).)*?/Filter\s*/FlateDecode(?:(?!>>).)*?>>\s*stream\r?\n)(.*?)(\r?\nendstream)", re.S)
PDF_LENGTH = re.compile(rb"/Length\s+\d+")
PDF_DATE = re.compile(rb"\(D:\d{4,14}[^)]*\)")
HTML_VOLATILE = [
    re.compile(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(\.\d+)?Z"),                 # generated_at
    re.compile(r"(?i)\d{1,3}(,\d{3})*(\.\d+)?(\s*)(ms|s|pages?/s(ec)?)\b"),  # timings
    re.compile(r"width:\d+(\.\d+)?%"),                                       # stage bar: share of the run time
    re.compile(r'(class="stagebar-(value|pct)[^"]*">)[^<]*'),                # stage bar: time and share
]


def normalize_pdf(data):
    """Inflate the Flate streams, then drop what a save changes on its own: /ID, dates, stream lengths."""
    import zlib

    def inflate(m):
        try:
            body = zlib.decompress(m.group(2))
        except zlib.error:
            body = m.group(2)
        if b"/XRef" in m.group(1):
            body = b""   # byte offsets of the objects: they move when a stream before them changes size
        return m.group(1) + body + m.group(3)
    data = PDF_STREAM.sub(inflate, data)
    data = re.sub(rb"startxref\s+\d+", b"startxref 0", data)
    data = PDF_ID.sub(b"/ID[<0><0>]", data)
    data = PDF_DATE.sub(b"(D:0)", data)
    data = PDF_OCGS.sub(sort_ocgs, data)   # core's annotated PDF writes the layers in no fixed order
    return PDF_LENGTH.sub(b"/Length 0", data)


VOLATILE_KEY = re.compile(r"(Ms|_ms|MsPerPage|ms_per_page|pages_per_sec)$")
PDF_OCGS = re.compile(rb"/(OCGs|Order|ON|OFF)\s*\[([^\]]*)\]")
HTML_VOLATILE.append(re.compile(r'(class="stagebar-seg[^"]*" style="#" title=")[^"]*'))  # segment title: stage and its time


def sort_ocgs(m):
    refs = re.findall(rb"\d+\s+\d+\s+R", m.group(2))
    return b"/" + m.group(1) + b" [" + b" ".join(sorted(refs)) + b"]"


def strip_keys(value):
    if isinstance(value, dict):
        return {k: strip_keys(v) for k, v in value.items()
                if k not in VOLATILE_KEYS and not VOLATILE_KEY.search(k)}
    if isinstance(value, list):
        return [strip_keys(v) for v in value]
    return value


IMG = re.compile(rb'<img src="([^"]*)"\s*(?:alt="([^"]*)")?\s*(style="[^"]*")?\s*>')


def canonical_img(m):
    out = b'<img src="' + m.group(1) + b'" alt="' + (m.group(2) or b"") + b'"'
    if m.group(3):
        out += b" " + m.group(3)
    return out + b">"


def normalize(path, data):
    name = os.path.basename(path)
    if name.endswith(".html") and name != "evidence-report.html":
        return IMG.sub(canonical_img, data)
    if name.endswith(".json"):
        try:
            return json.dumps(strip_keys(json.loads(data)), sort_keys=True).encode()
        except ValueError:
            return data
    if name.endswith(".pdf"):
        return normalize_pdf(data)
    if name == "evidence-report.html":
        text = data.decode("utf-8", "replace")
        for pattern in HTML_VOLATILE:
            text = pattern.sub(lambda m: (m.group(1) if m.group(0).startswith("class=") else "") + "#", text)
        return text.encode()
    if name == "MANIFEST.sha256":
        keep = [line for line in data.decode().splitlines()
                if not re.search(r"(evidence-report\.(json|html)|\.pdf)$", line)]
        return "\n".join(keep).encode()
    return data


SKIP_HTML = False


def files(root):
    out = set()
    for d, _, names in os.walk(root):
        for n in names:
            if SKIP_HTML and n.endswith(".html"):
                continue
            out.add(os.path.relpath(os.path.join(d, n), root))
    return out


def kind(rel):
    base = os.path.basename(rel)
    if base in ("evidence-report.json", "evidence-report.html", "MANIFEST.sha256", "report.json"):
        return base
    return os.path.splitext(base)[1] or base


def first_diff(a, b):
    i = next((i for i, (x, y) in enumerate(zip(a, b)) if x != y), min(len(a), len(b)))
    return i, a[max(0, i - 60):i + 60], b[max(0, i - 60):i + 60]


def main(a_root, b_root):
    fa, fb = files(a_root), files(b_root)
    table = collections.defaultdict(collections.Counter)
    remaining = []
    for rel in sorted(fa | fb):
        k = kind(rel)
        if rel not in fa or rel not in fb:
            table[k]["only-in-" + ("a" if rel in fa else "b")] += 1
            remaining.append((rel, "missing on one side"))
            continue
        with open(os.path.join(a_root, rel), "rb") as f:
            a = f.read()
        with open(os.path.join(b_root, rel), "rb") as f:
            b = f.read()
        if a == b:
            table[k]["identical"] += 1
        elif normalize(rel, a) == normalize(rel, b):
            table[k]["equal-after-normalize"] += 1
        else:
            table[k]["DIFFERENT"] += 1
            remaining.append((rel, first_diff(normalize(rel, a), normalize(rel, b))))
    print(f"{'kind':<24}{'identical':>10}{'normalized':>12}{'DIFFERENT':>11}{'missing':>9}")
    for k in sorted(table):
        c = table[k]
        print(f"{k:<24}{c['identical']:>10}{c['equal-after-normalize']:>12}{c['DIFFERENT']:>11}"
              f"{c['only-in-a'] + c['only-in-b']:>9}")
    total = collections.Counter()
    for c in table.values():
        total.update(c)
    print(f"{'TOTAL':<24}{total['identical']:>10}{total['equal-after-normalize']:>12}{total['DIFFERENT']:>11}"
          f"{total['only-in-a'] + total['only-in-b']:>9}")
    shown = collections.Counter()
    for rel, info in remaining:
        if shown[kind(rel)] >= 2:
            continue
        shown[kind(rel)] += 1
        print("-", rel, info if isinstance(info, str) else f"@{info[0]}\n    a: {info[1]!r}\n    b: {info[2]!r}")
    return 1 if remaining else 0


if __name__ == "__main__":
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    SKIP_HTML = "--skip-html" in sys.argv[1:]
    sys.exit(main(args[0], args[1]))
