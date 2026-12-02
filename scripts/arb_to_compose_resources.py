#!/usr/bin/env python3
"""
Convert the Flutter app's 21 ARB files into Compose Multiplatform string resources.

    python3 ntsapp-kmp/scripts/arb_to_compose_resources.py

Output: ntsapp-kmp/composeApp/src/commonMain/composeResources/values*/strings.xml

Locale mapping: app_en.arb -> values/, app_de.arb -> values-de/, ...
Placeholders: ARB `{name}` plus its metadata type become positional `%1$s`
or `%1$d`. Metadata keys (`@key`, `@@locale`) are skipped.
"""
from __future__ import annotations

import json
import os
import re
import sys
import xml.sax.saxutils as sax

HERE = os.path.dirname(os.path.abspath(__file__))
KMP_ROOT = os.path.dirname(HERE)
REPO_ROOT = os.path.dirname(KMP_ROOT)
ARB_DIR = os.path.join(REPO_ROOT, "lib", "l10n")
OUT_DIR = os.path.join(
    KMP_ROOT, "composeApp", "src", "commonMain", "composeResources"
)
DEFAULT_LOCALE = "en"

PLACEHOLDER = re.compile(r"\{([A-Za-z0-9_]+)\}")


def resource_dir(locale: str) -> str:
    if locale == DEFAULT_LOCALE:
        return "values"
    # Compose uses values-<lang> for simple language tags.
    return f"values-{locale}"


def format_spec(type_name: str) -> str:
    return {
        "int": "d",
        "double": "f",
        "num": "d",
    }.get(type_name, "s")


def convert_value(key: str, value: str, meta: dict) -> str:
    placeholders = meta.get("placeholders") or {}
    order = list(placeholders.keys())

    def repl(match: re.Match[str]) -> str:
        name = match.group(1)
        if name not in placeholders:
            return match.group(0)
        pos = order.index(name) + 1
        spec = format_spec(placeholders[name].get("type", "String"))
        return f"%{pos}${spec}"

    text = PLACEHOLDER.sub(repl, value)
    # Escape XML first, then apply Compose/Android string escapes once.
    text = sax.escape(text)
    text = text.replace("\\", "\\\\")
    text = text.replace("\n", "\\n").replace("\t", "\\t")
    text = text.replace("'", "\\'")
    return text


def convert_file(path: str) -> tuple[str, dict[str, str]]:
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    locale = data.get("@@locale") or os.path.basename(path)[4:-4]
    strings: dict[str, str] = {}
    for key, value in data.items():
        if key.startswith("@"):
            continue
        if not isinstance(value, str):
            continue
        meta_key = "@" + key
        meta = data.get(meta_key) if isinstance(data.get(meta_key), dict) else {}
        strings[key] = convert_value(key, value, meta)
    return locale, strings


def write_strings(locale: str, strings: dict[str, str]) -> str:
    directory = os.path.join(OUT_DIR, resource_dir(locale))
    os.makedirs(directory, exist_ok=True)
    out_path = os.path.join(directory, "strings.xml")
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>"]
    for key in strings:
        lines.append(f'    <string name="{key}">{strings[key]}</string>')
    lines.append("</resources>")
    with open(out_path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    return out_path


def main() -> int:
    if not os.path.isdir(ARB_DIR):
        print(f"ARB directory not found: {ARB_DIR}", file=sys.stderr)
        return 1

    files = sorted(
        os.path.join(ARB_DIR, name)
        for name in os.listdir(ARB_DIR)
        if name.startswith("app_") and name.endswith(".arb")
    )
    if not files:
        print("No ARB files found", file=sys.stderr)
        return 1

    total = 0
    for path in files:
        locale, strings = convert_file(path)
        out = write_strings(locale, strings)
        total += len(strings)
        print(f"{os.path.basename(path):14s} -> {os.path.relpath(out, KMP_ROOT):60s} ({len(strings)} strings)")
    print(f"\nWrote {total} strings across {len(files)} locales.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
