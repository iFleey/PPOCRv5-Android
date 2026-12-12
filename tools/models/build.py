# Copyright (C) 2026 Fleey
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

# /// script
# requires-python = ">=3.13"
# dependencies = []
# ///
"""Build the app's bundled packs, specific model IDs, or the full release catalog."""

import argparse
import hashlib
import json
import subprocess
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent


def uv(script: str, *args: object) -> None:
    subprocess.run(["uv", "run", "--locked", "--script", str(HERE / script), *map(str, args)], check=True)


def build(pack_id: str, out: Path) -> dict:
    work = out / "work" / pack_id
    fp32, final = work / "model.tflite", work / "model.fp16w.tflite"
    uv("convert.py", pack_id, work)
    uv("quantize.py", fp32, final)
    uv("verify.py", pack_id, fp32, final)
    meta = json.loads((work / "meta.json").read_text(encoding="utf-8"))
    files = {"pack.json": json.dumps({"schema": 1} | meta, indent=2, ensure_ascii=False).encode() + b"\n"}
    files["model.tflite"] = final.read_bytes()
    if meta["kind"] == "rec":
        files["dict.txt"] = (work / "dict.txt").read_bytes()
    archive = out / f"{pack_id}.zip"
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in files.items():
            # ZIP timestamps affect the digest in the catalog.
            z.writestr(zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0)), data, zipfile.ZIP_DEFLATED)
    entry = {k: meta[k] for k in ("id", "kind", "name", "scripts", "text_direction") if k in meta}
    entry["bytes"] = archive.stat().st_size
    entry["sha256"] = hashlib.sha256(archive.read_bytes()).hexdigest()
    return entry


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument("out", type=Path)
    p.add_argument("ids", nargs="*", help="Model IDs to convert (default: bundled packs)")
    p.add_argument("--release-url", help="Build all distribution packs and write their download URLs")
    args = p.parse_args()
    sources = json.loads((HERE / "sources.json").read_text(encoding="utf-8"))
    distribution = sources["distribution"]
    bundled = distribution["bundled"]
    ids = args.ids or bundled
    if args.release_url:
        if args.ids:
            p.error("a release uses the distribution list in sources.json, not individual IDs")
        ids = bundled + distribution["downloadable"]
    if len(ids) != len(set(ids)) or set(ids) - sources["det"].keys() - sources["rec"].keys():
        p.error(f"duplicate or unknown model ID in {ids}")
    args.out.mkdir(parents=True, exist_ok=True)
    packs = [build(pack_id, args.out) for pack_id in ids]
    if args.release_url:
        for entry in packs:
            entry["urls"] = [f"{args.release_url.rstrip('/')}/{entry['id']}.zip"]
    catalog = json.dumps(
        {"schema": 1, "bundled": [i for i in bundled if i in ids], "packs": packs},
        indent=2,
        ensure_ascii=False,
    )
    (args.out / "catalog.json").write_text(catalog + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
