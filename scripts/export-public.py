#!/usr/bin/env python3
"""Export a clean, redistributable copy of Piano Link for the public repository.

The working tree holds material that must never be published: the extracted Roland
APK and REA evidence (artifacts/), raw third-party corpora (data/), scores saved from
MuseScore for personal use (imports/musescore and the matching library entries), and
local device notes. This script copies only what is safe and rewrites the catalog so
the exported app still builds and runs.

Usage: python3 scripts/export-public.py <output-dir>

Kept library entries are those whose license allows redistribution:
CC BY-NC-SA 4.0 (Sapp Humdrum editions) and Public Domain (Mutopia MIDI).
"""
import json
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ALLOWED_LICENSES = {"CC BY-NC-SA 4.0", "Public Domain"}

# Paths copied as-is, relative to ROOT.
COPY = [
    "build.gradle", "settings.gradle", "gradle.properties", "gradlew", "gradlew.bat", "gradle",
    "app/build.gradle", "app/src/main/AndroidManifest.xml", "app/src/main/java", "app/src/main/res",
    "app/src/main/assets/web", "app/src/main/assets/demo.mid",
    "app/src/main/assets/library/learn", "app/src/main/assets/library/midi",
    "tools/score-pipeline", "tools/score-probe/probe.mjs", "tools/score-probe/fixture.mei",
    "tools/score-probe/package.json", "tools/score-probe/package-lock.json",
    "README.md", "README.en.md", "LICENSE", "CONTRIBUTING.md", "THIRD_PARTY_NOTICES.md", ".gitignore",
    "tests", "docs", "scripts/generate_demo.py", "scripts/export-public.py", "demo/demo.mid",
]
SKIP_NAMES = {"node_modules", "build", ".gradle", ".kotlin", ".DS_Store", "evidence", "local.properties"}
# Files whose text carries private identifiers; scrubbed after copying.
SCRUB = [
    (re.compile(r"\(Pixel 10 Pro XL, `[0-9.]+:\d+`\)"), "(Pixel 10 Pro XL)"),
]


def ignore(_dir, names):
    return [n for n in names if n in SKIP_NAMES or n.endswith((".apk", ".log"))]


def copy(rel, out):
    src = ROOT / rel
    dst = out / rel
    if not src.exists():
        print(f"skip (missing): {rel}")
        return
    dst.parent.mkdir(parents=True, exist_ok=True)
    if src.is_dir():
        shutil.copytree(src, dst, ignore=ignore, dirs_exist_ok=True)
    else:
        shutil.copy2(src, dst)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    out = Path(sys.argv[1]).resolve()
    if out == ROOT or ROOT in out.parents:
        sys.exit("output must be outside the working tree")
    out.mkdir(parents=True, exist_ok=True)

    for rel in COPY:
        copy(rel, out)

    # Library: filter catalog by license and copy only the matching payload files.
    lib_src = ROOT / "app/src/main/assets/library"
    lib_dst = out / "app/src/main/assets/library"
    catalog = json.loads((lib_src / "catalog.json").read_text(encoding="utf-8"))
    kept, dropped = [], 0
    for entry in catalog["entries"]:
        if entry.get("license") not in ALLOWED_LICENSES or entry.get("personalUse"):
            dropped += 1
            continue
        kept.append(entry)
        for key in ("score", "notes", "midi"):
            ref = entry.get(key)
            if ref:
                target = lib_dst / ref["path"]
                target.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(lib_src / ref["path"], target)
    catalog["entries"] = kept
    (lib_dst / "catalog.json").write_text(json.dumps(catalog, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")

    # Curriculum lessons that point at a dropped piece are hidden by Curriculum.available()
    # at runtime; report them so the docs can state the exact count.
    curriculum = (lib_dst / "learn/curriculum.json").read_text(encoding="utf-8")
    kept_ids = {e["id"] for e in kept}
    refs = re.findall(r'"libraryId"\s*:\s*"([a-z0-9-]+)"', curriculum)
    hidden = sorted(i for i in refs if i not in kept_ids)
    print(f"course library pieces: {len(refs)}, hidden because not redistributable: {len(hidden)} {hidden}")

    # Drop MuseScore automation sections (third-party terms) from the exported lessons.
    lessons = out / "docs/LESSONS.md"
    parts = re.split(r"(?m)^(?=## )", lessons.read_text(encoding="utf-8"))
    parts = [p for p in parts if not re.search(r"musescore", p.splitlines()[0], re.I)]
    lessons.write_text("".join(parts), encoding="utf-8")

    # Scrub private identifiers.
    for path in out.rglob("*.md"):
        text = path.read_text(encoding="utf-8")
        new = text
        for pattern, repl in SCRUB:
            new = pattern.sub(repl, new)
        if new != text:
            path.write_text(new, encoding="utf-8")

    print(f"exported to {out}: kept {len(kept)} library entries, dropped {dropped}")


if __name__ == "__main__":
    main()
