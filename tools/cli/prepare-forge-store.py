"""Keep Forge's portable dependencies and sessions, but never cache the CLI itself."""
import re
import sys
import tempfile
from pathlib import Path

store, runner = (Path(arg).resolve(strict=True) for arg in sys.argv[1:])
if store.parent != runner or store.name != "forge-store":
    raise SystemExit("unexpected Forge store location")
stage = Path(tempfile.mkdtemp(prefix="forge-excluded.", dir=runner))
v2 = store / "v2"
hex_id = re.compile(r"[0-9a-f]{64}").fullmatch
units = v2 / "units"
if not units.is_dir():
    raise SystemExit("no reusable Forge units")
artifacts = set()
templates = 0
manifests = 0
for unit in units.glob("*/*/*"):
    if unit.is_symlink() or not unit.is_file() or not hex_id(unit.name):
        continue
    lines = unit.read_text(encoding="utf-8").splitlines()
    if not lines or lines[0] != "forge-manifest\t2":
        raise SystemExit("unrecognized Forge store manifest")
    manifests += 1
    if "crate\tvantage_headless" not in lines:
        continue
    for line in lines:
        fields = line.split("\t")
        if len(fields) == 5 and fields[0] == "out":
            key = fields[1]
            if not hex_id(key):
                raise SystemExit("unrecognized Forge output key")
            if fields[3] == "1":
                artifacts.add(key)
    unit.rename(stage / f"cli-unit-{templates}")
    templates += 1
if not manifests:
    raise SystemExit("no reusable Forge manifests")
for key in artifacts:
    for name in (key, key + ".zst"):
        blob = v2 / "blobs" / key[:2] / name
        if blob.is_file() and not blob.is_symlink():
            blob.rename(stage / name)
print(f"forge_incremental_sessions={sum(1 for p in (v2 / 'incr').glob('*/*/*') if p.is_file())}")
print(f"forge_reusable_manifests={manifests - templates}; excluded_cli_units={templates}; excluded_cli_blobs={len(artifacts)}")
