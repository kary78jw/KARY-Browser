#!/usr/bin/env python3
"""Restore exact bundled binaries from the one-time repository transfer archive."""
from pathlib import Path, PurePosixPath
import hashlib
import json
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "release/initial-binary-assets.zip"

def restore():
    if not PACK.exists():
        print("Initial binary assets already restored.")
        return
    with zipfile.ZipFile(PACK) as z:
        manifest = json.loads(z.read("manifest.json"))
        if len(z.namelist()) != len(set(z.namelist())) or set(z.namelist()) != set(manifest) | {"manifest.json"}:
            raise ValueError("Invalid asset archive member list")
        verified = []
        for name, spec in manifest.items():
            p = PurePosixPath(name)
            if p.is_absolute() or ".." in p.parts or p.parts[:4] != ("app", "src", "main", "assets"):
                raise ValueError(f"Unsafe asset path: {name}")
            content = z.read(name)
            if len(content) != spec["size"] or hashlib.sha256(content).hexdigest() != spec["sha256"]:
                raise ValueError(f"Asset checksum mismatch: {name}")
            target = ROOT / p
            if target.resolve().is_relative_to(ROOT) is False:
                raise ValueError(f"Unsafe target: {name}")
            if target.exists() and target.read_bytes() != content:
                raise ValueError(f"Refusing to overwrite modified asset: {name}")
            verified.append((target, content))
        for target, content in verified:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(content)
    print(f"Restored and verified {len(verified)} binary assets.")

if __name__ == "__main__":
    restore()
