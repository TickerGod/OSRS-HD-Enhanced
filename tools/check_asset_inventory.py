#!/usr/bin/env python3
"""Fail CI on unexpected tracked PNG/JPEG additions, removals or byte changes.
An inventory is provenance evidence, not a grant of redistribution rights."""
import csv
import hashlib
import pathlib
import subprocess

root = pathlib.Path(__file__).resolve().parents[1]
with (root / "docs/ASSET_BLOB_INVENTORY.tsv").open(newline="", encoding="utf-8") as source:
    rows = list(csv.DictReader(source, delimiter="\t"))
expected = {row["path"]: row for row in rows}
assert len(expected) == len(rows) and expected, "Invalid or duplicate inventory paths"
tracked = subprocess.check_output(["git", "ls-files", "-z"], cwd=root).decode("utf-8").split("\0")
images = {p for p in tracked if pathlib.PurePosixPath(p).suffix.lower() in (".png", ".jpg", ".jpeg")}
assert images == set(expected), ("unexpected images", sorted(images-set(expected)), "missing", sorted(set(expected)-images))
for name, row in expected.items():
    content = (root / name).read_bytes()
    sha = hashlib.sha1(b"blob " + str(len(content)).encode("ascii") + b"\0" + content).hexdigest()
    assert len(content) == int(row["bytes"]) and sha == row["git_blob_sha1"], f"Unexpected asset change: {name}"
print(f"Verified immutable baseline inventory: {len(images)} tracked PNG/JPEG assets")
