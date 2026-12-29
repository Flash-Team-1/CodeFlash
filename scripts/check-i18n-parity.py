#!/usr/bin/env python3
"""EN/AR string-resource parity for every composeResources module.

English (`values/strings.xml`) is the primary/default language and Arabic
(`values-ar/strings.xml`) is the full second language: every English key must
have an Arabic entry, Arabic must carry no key English lacks, and the format
arguments (`%1$s`, `%2$d`, plurals' quantities) must match. Exits non-zero and
lists every problem when they drift.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FORMAT_ARG = re.compile(r"%(?:(\d+)\$)?([a-zA-Z%])")


def entries(path: Path) -> dict:
    out = {}
    for el in ET.parse(path).getroot():
        name = el.get("name")
        if not name:
            continue
        if el.tag == "plurals":
            out[name] = ("plurals", {item.get("quantity"): "".join(item.itertext()) for item in el})
        elif el.tag == "string-array":
            out[name] = ("array", ["".join(item.itertext()) for item in el])
        else:
            out[name] = (el.tag, "".join(el.itertext()))
    return out


def format_args(text: str) -> list:
    return sorted((m.group(1) or "", m.group(2)) for m in FORMAT_ARG.finditer(text) if m.group(2) != "%")


def texts(value) -> list:
    kind, body = value
    if kind == "plurals":
        return list(body.values())
    if kind == "array":
        return body
    return [body]


def main() -> int:
    problems = []
    modules = sorted(ROOT.glob("**/composeResources/values/strings.xml"))
    modules = [m for m in modules if "build" not in m.parts]
    for en_path in modules:
        ar_path = en_path.parent.parent / "values-ar" / "strings.xml"
        rel = en_path.parent.parent.relative_to(ROOT)
        if not ar_path.exists():
            problems.append(f"{rel}: no values-ar/strings.xml")
            continue
        en, ar = entries(en_path), entries(ar_path)
        print(f"{rel}: EN {len(en)} AR {len(ar)}")
        for key in sorted(set(en) - set(ar)):
            problems.append(f"{rel}: missing Arabic for {key}")
        for key in sorted(set(ar) - set(en)):
            problems.append(f"{rel}: Arabic-only key {key}")
        for key in sorted(set(en) & set(ar)):
            if en[key][0] != ar[key][0]:
                problems.append(f"{rel}: {key} kind {en[key][0]} vs Arabic {ar[key][0]}")
                continue
            # Arabic has up to six plural categories where English has two, and its
            # "one"/"two" forms may spell the number out instead of formatting it.
            # What must match: an "other" form on both sides, and the set of format
            # arguments each side can consume.
            if en[key][0] == "plurals" and ("other" not in en[key][1] or "other" not in ar[key][1]):
                problems.append(f"{rel}: {key} plural quantities {sorted(en[key][1])} vs {sorted(ar[key][1])} (both need 'other')")
            en_args = sorted({a for t in texts(en[key]) for a in format_args(t)})
            ar_args = sorted({a for t in texts(ar[key]) for a in format_args(t)})
            if en[key][0] == "plurals":
                if not set(ar_args) <= set(en_args):
                    problems.append(f"{rel}: {key} format args {en_args} vs Arabic {ar_args}")
            elif en_args != ar_args or any(
                format_args(a) != format_args(b) for a, b in zip(texts(en[key]), texts(ar[key]))
            ):
                problems.append(f"{rel}: {key} format args {en_args} vs Arabic {ar_args}")
            if any(not t.strip() for t in texts(ar[key])):
                problems.append(f"{rel}: {key} has an empty Arabic value")
    if problems:
        print("\n".join(problems))
        print(f"FAIL: {len(problems)} parity problem(s)")
        return 1
    # Japanese, where present, must cover every English key with matching format args
    # (its plurals carry only "other", which the plural check above already allows).
    for en_path in modules:
        ja_path = en_path.parent.parent / "values-ja" / "strings.xml"
        if not ja_path.exists():
            continue
        rel = en_path.parent.parent.relative_to(ROOT)
        en, ja = entries(en_path), entries(ja_path)
        print(f"{rel}: EN {len(en)} JA {len(ja)}")
        for key in sorted(set(en) - set(ja)):
            problems.append(f"{rel}: missing Japanese for {key}")
        for key in sorted(set(ja) - set(en)):
            problems.append(f"{rel}: Japanese-only key {key}")
        for key in sorted(set(en) & set(ja)):
            en_args = sorted({a for x in texts(en[key]) for a in format_args(x)})
            ja_args = sorted({a for x in texts(ja[key]) for a in format_args(x)})
            if en_args != ja_args:
                problems.append(f"{rel}: {key} format args {en_args} vs Japanese {ja_args}")
    if problems:
        print("\n".join(problems))
        print(f"FAIL: {len(problems)} parity problem(s)")
        return 1
    print("OK: EN/AR parity in every module")
    return 0


if __name__ == "__main__":
    sys.exit(main())
