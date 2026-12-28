#!/usr/bin/env python3
"""Read GeckoView's exact build ID and source revision from its optimized omni.ja."""
import argparse, io, pathlib, re, struct, zipfile, zlib

def omni_member(data, wanted="modules/AppConstants.sys.mjs"):
    # Mozilla's optimized JAR has its central directory at byte 4; normal ZIPs work too.
    try:
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            return z.read(wanted)
    except (zipfile.BadZipFile, KeyError):
        pass
    pos=4
    while data[pos:pos+4]==b"PK\x01\x02":
        v=struct.unpack_from("<4s6H3I5H2I",data,pos)
        n,x,c=v[10:13]; name=data[pos+46:pos+46+n].decode("utf-8")
        if name==wanted:
            offset=v[-1]
            h=struct.unpack_from("<4s5H3I2H",data,offset)
            if h[0]!=b"PK\x03\x04" or v[9]>2*1024*1024:
                raise ValueError("Invalid Gecko optimized JAR member")
            start=offset+30+h[-2]+h[-1]
            compressed=data[start:start+v[8]]
            if v[4] not in (0,8):raise ValueError("Unknown Gecko compression")
            raw=zlib.decompress(compressed,-15) if v[4]==8 else compressed
            if len(raw)!=v[9] or zlib.crc32(raw)!=v[7]:
                raise ValueError("Gecko JAR member checksum mismatch")
            return raw
        pos+=46+n+x+c
    raise ValueError("Cannot find Gecko AppConstants")

def engine_info(path):
    with zipfile.ZipFile(path) as z:
        info=z.getinfo("assets/omni.ja")
        if info.file_size>100*1024*1024:raise ValueError("Unexpected Gecko omni.ja size")
        data=omni_member(z.read(info)).decode("utf-8")
    bid=re.search(r'MOZ_BUILDID:\s*"([0-9]{14})"',data)
    src=re.search(r'SOURCE_REVISION_URL:\s*"([^"]+)"',data)
    ver=re.search(r'MOZ_APP_VERSION:\s*"([^"]+)"',data)
    if not (bid and src and ver):raise ValueError("Gecko source/build identity not found")
    source=src[1]
    if not re.fullmatch(r"https://(?:hg\.mozilla\.org/[A-Za-z0-9/_-]+/rev/[0-9a-f]{12,64}|github\.com/mozilla(?:-firefox)?/firefox/(?:commit|tree)/[0-9a-f]{7,64})",source):
        raise ValueError("Unknown Gecko source URL; review required")
    return {"buildId":bid[1],"sourceUrl":source,"engineVersion":ver[1]}

def main():
    p=argparse.ArgumentParser();p.add_argument("archive",type=pathlib.Path);p.add_argument("--expected")
    a=p.parse_args();result=engine_info(a.archive)
    if a.expected and not a.expected.endswith("."+result["buildId"]):
        raise SystemExit("Gecko build ID differs from the pinned Maven version")
    print(result)
if __name__=="__main__":main()
