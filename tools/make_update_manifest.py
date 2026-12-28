#!/usr/bin/env python3
"""Generate a KARY update.json for a signed universal/ARM64 release APK.
Requires Android SDK build-tools aapt and apksigner in PATH (or explicit paths).
Does not upload anything or need the private signing key.
"""
import argparse
import hashlib
import json
import pathlib
import re
import subprocess
import urllib.parse
import zipfile

PACKAGE = "app.kary.browser.gecko"
# Release 2.0.7's public signing certificate fingerprint, NOT a private key.
SIGNER = "b053a578108fde93c380eb34532e2ad40564af469fe447ee1d725644d9a86fb3"
MAX_BYTES = 512 * 1024 * 1024

def valid_https(url):
    u = urllib.parse.urlsplit(url)
    if u.scheme.lower() != "https" or not u.hostname or u.username is not None or u.password is not None or u.fragment:
        raise ValueError("APK URL must be HTTPS and must not contain credentials or a fragment")
    if u.port is not None and not (0 < u.port <= 65535):
        raise ValueError("Invalid port")
    return url

def make(apk, url, notes, aapt="aapt", apksigner="apksigner"):
    url = valid_https(url)
    metadata = subprocess.check_output([aapt, "dump", "badging", str(apk)], text=True)
    match = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", metadata)
    if not match or match[1] != PACKAGE:
        raise ValueError("Not a KARY Browser APK")
    code = int(match[2])
    if not 0 < code <= 2147483647:
        raise ValueError("Invalid version code")
    signed = subprocess.check_output([apksigner, "verify", "--print-certs", str(apk)], text=True)
    certs = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]+)", signed)
    if [x.lower() for x in certs] != [SIGNER]:
        raise ValueError("APK is not signed by the KARY 2.0.7 release key")
    with zipfile.ZipFile(apk) as z:
        components = json.loads(z.read("assets/kary-engine-versions.json"))
        for field in ("geckoView", "uBlockOrigin", "videoBackgroundPlayFix"):
            if not isinstance(components.get(field), str) or not components[field]:
                raise ValueError("Missing component: "+field)
        # Both extension versions must match the actual packaged manifests.
        for field, path in (("uBlockOrigin","ublock"),("videoBackgroundPlayFix","background-play")):
            actual = json.loads(z.read("assets/"+path+"/manifest.json"))["version"]
            if components[field] != actual:
                raise ValueError("Component version asset is stale: "+field)
    size = apk.stat().st_size
    if not 0 < size <= MAX_BYTES:
        raise ValueError("APK exceeds allowed size")
    with apk.open("rb") as f:
        checksum = hashlib.file_digest(f, "sha256").hexdigest()
    return dict(schema=1,packageName=PACKAGE,versionCode=code,versionName=match[3],
                apkUrl=url,sha256=checksum,sizeBytes=size,components=components,releaseNotes=notes[:2000])

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("apk", type=pathlib.Path)
    p.add_argument("apk_url", help="Final HTTPS download URL of this signed APK")
    p.add_argument("-o","--output", type=pathlib.Path, default=pathlib.Path("update.json"))
    p.add_argument("--notes", default="")
    p.add_argument("--aapt", default="aapt")
    p.add_argument("--apksigner", default="apksigner")
    a = p.parse_args()
    data = make(a.apk,a.apk_url,a.notes,a.aapt,a.apksigner)
    a.output.write_text(json.dumps(data,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(f"{a.output}: {data['versionName']} ({data['versionCode']}) {data['sizeBytes']} bytes")
if __name__ == "__main__":
    main()
