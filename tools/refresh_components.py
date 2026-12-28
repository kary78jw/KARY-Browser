#!/usr/bin/env python3
"""Refresh only stable GeckoView and public, hash-verified Mozilla add-ons.
Unexpected permissions, versions, license/source details, or network failures stop release.
No signing credentials are needed. Run from the repository root.
"""
import argparse, hashlib, io, json, pathlib, re, shutil, stat, tempfile, urllib.parse, urllib.request, xml.etree.ElementTree as ET, zipfile, tarfile
from engine_info import engine_info

ROOT=pathlib.Path(__file__).resolve().parents[1]
ASSETS=ROOT/"app/src/main/assets"
VERSIONS=ASSETS/"kary-engine-versions.json"
GRADLE=ROOT/"app/build.gradle"
NOTICES=ASSETS/"licenses/THIRD_PARTY.txt"
MAVEN="https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-arm64-v8a"
AMO="https://addons.mozilla.org/api/v5/addons/addon/"
EXTENSIONS=(
    ("uBlockOrigin","ublock","ublock-origin","uBlock0@raymondhill.net"),
    ("videoBackgroundPlayFix","background-play","video-background-play-fix","video-bg-play@timdream.org"),
)
HOSTS={"maven.mozilla.org","addons.mozilla.org","addons.cdn.mozilla.net","addons.cdn.mozilla.org","github.com","codeload.github.com","objects.githubusercontent.com"}
def checked_url(raw):
    u=urllib.parse.urlsplit(raw)
    if u.scheme!="https" or u.hostname not in HOSTS or u.username or u.password or u.fragment or u.port not in (None,443):
        raise ValueError("Unexpected upstream URL")
    return raw
class Redirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,request,fp,code,msg,headers,newurl):
        return super().redirect_request(request,fp,code,msg,headers,checked_url(newurl))
OPENER=urllib.request.build_opener(Redirect())
def download(url, limit, output=None):
    request=urllib.request.Request(checked_url(url),headers={"User-Agent":"KARY-Browser-Release/1.0","Accept-Encoding":"identity"})
    buf=io.BytesIO() if output is None else open(output,"wb")
    try:
        with OPENER.open(request,timeout=90) as response:
            checked_url(response.geturl());size=0
            while True:
                chunk=response.read(128*1024)
                if not chunk:break
                size+=len(chunk)
                if size>limit:raise ValueError("Upstream file exceeds size limit")
                buf.write(chunk)
        if not size:raise ValueError("Empty upstream response")
        return buf.getvalue() if output is None else size
    finally:buf.close()
def numeric_version(raw,gecko=False):
    if not isinstance(raw,str):raise ValueError("Invalid version type")
    pattern=r"[0-9]+\.[0-9]+\.[0-9]{14}" if gecko else r"[0-9]+(?:\.[0-9]+){1,3}"
    if not re.fullmatch(pattern,raw):raise ValueError("Nonstable or unexpected version: "+str(raw))
    parts=tuple(map(int,raw.split(".")))
    return parts+(0,)*(4-len(parts))
def latest_gecko(metadata):
    root=ET.fromstring(metadata)
    values=[]
    for el in root.findall("./versioning/versions/version"):
        v=(el.text or "").strip()
        try:values.append((numeric_version(v,True),v))
        except ValueError:continue
    if not values:raise ValueError("No stable GeckoView release in Maven metadata")
    return max(values)[1]
def parse_manifest(path):
    return json.loads(path.read_text(encoding="utf-8"))
def gecko_settings(m):
    return (m.get("browser_specific_settings") or m.get("applications") or {}).get("gecko",{})
def security_review(old,new,guid):
    if gecko_settings(new).get("id")!=guid:raise ValueError("Extension ID differs")
    if new.get("manifest_version")!=old.get("manifest_version"):raise ValueError("Manifest version changed; review required")
    for key in ("permissions","host_permissions","optional_permissions","optional_host_permissions"):
        if not set(new.get(key,[])).issubset(set(old.get(key,[]))):
            raise ValueError("New extension permission: "+key+"; review required")
    old_matches={v for s in old.get("content_scripts",[]) for v in s.get("matches",[])}
    new_matches={v for s in new.get("content_scripts",[]) for v in s.get("matches",[])}
    if not new_matches.issubset(old_matches):raise ValueError("New content script scope; review required")
    if old.get("externally_connectable")!=new.get("externally_connectable"):
        raise ValueError("External messaging scope changed; review required")
    old_collection=gecko_settings(old).get("data_collection_permissions",{})
    new_collection=gecko_settings(new).get("data_collection_permissions",{})
    if new_collection!=old_collection:raise ValueError("Data collection permissions changed; review required")
def check_compat(minver,maximum,engine):
    def major(s):
        m=re.match(r"^([0-9]+)",str(s));return int(m[1]) if m else None
    target=major(engine);low=major(minver);high=major(maximum)
    if low is not None and low>target or high is not None and high<target:
        raise ValueError("Extension is incompatible with the selected GeckoView")
def extract_xpi(data,destination):
    destination.mkdir()
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        items=z.infolist()
        if len(items)>10000 or sum(x.file_size for x in items)>128*1024*1024:
            raise ValueError("Extension archive exceeds limits")
        seen=set()
        for item in items:
            name=item.filename
            p=pathlib.PurePosixPath(name)
            if not name or p.is_absolute() or ".." in p.parts or "\\" in name or ":" in name or stat.S_ISLNK(item.external_attr>>16):
                raise ValueError("Unsafe extension archive path")
            if p in seen:raise ValueError("Duplicate extension archive entry")
            seen.add(p)
            dest=destination.joinpath(*p.parts)
            if item.is_dir():dest.mkdir(parents=True,exist_ok=True)
            else:
                dest.parent.mkdir(parents=True,exist_ok=True)
                with z.open(item) as src,dest.open("wb") as out:shutil.copyfileobj(src,out)
    if not (destination/"manifest.json").is_file() or not (destination/"META-INF").is_dir():
        raise ValueError("Expected signed XPI manifest/META-INF")
    return parse_manifest(destination/"manifest.json")
def require_amo(data,guid):
    if data.get("guid")!=guid or data.get("is_disabled") or data.get("is_disabled_by_mozilla") or data.get("type") not in (None,"extension"):
        raise ValueError("Unexpected or disabled Mozilla extension")
    v=data["current_version"];f=v["file"]
    if f.get("status")!="public":raise ValueError("AMO file is not approved")
    if not re.fullmatch(r"sha256:[a-fA-F0-9]{64}",f.get("hash","")):
        raise ValueError("Missing AMO SHA-256")
    return v,f
def source_archive(key,version,tmp):
    repo="gorhill/uBlock" if key=="uBlockOrigin" else "mozilla/video-bg-play"
    # Official exact source tag (not a mutable main-branch snapshot).
    urls=[f"https://codeload.github.com/{repo}/tar.gz/refs/tags/{version}",f"https://codeload.github.com/{repo}/tar.gz/refs/tags/v{version}"]
    outfile=tmp/f"{key}-{version}-source.tar.gz"
    last=None
    for url in urls:
        try:
            download(url,64*1024*1024,outfile)
            with tarfile.open(outfile,"r:gz") as tf:
                names=tf.getnames()
                if not names or not any(re.search(r"(^|/)(LICENSE(?:\.txt|\.md)?|COPYING)$",n,re.I) for n in names):
                    raise ValueError("Source archive does not contain a license")
            return outfile
        except Exception as exc:last=exc
    raise ValueError("Could not retrieve exact extension source tag: "+str(last))
def change_notice(text,old,new):
    if old not in text:raise ValueError("License notice is out of sync")
    return text.replace(old,new,1)
def refresh(include_extensions=True):
    versions=json.loads(VERSIONS.read_text());gradle=GRADLE.read_text();notices=NOTICES.read_text()
    changes=[];replacements=[];sources=[]
    with tempfile.TemporaryDirectory(prefix="kary-upstream-") as temp:
        tmp=pathlib.Path(temp)
        current=versions["geckoView"]
        candidate=latest_gecko(download(MAVEN+"/maven-metadata.xml",10*1024*1024))
        if numeric_version(candidate,True)>numeric_version(current,True):
            aar=tmp/"gecko.aar";download(f"{MAVEN}/{candidate}/geckoview-arm64-v8a-{candidate}.aar",512*1024*1024,aar)
            info=engine_info(aar)
            if not candidate.endswith("."+info["buildId"]):raise ValueError("Unexpected Gecko build ID")
            expected="org.mozilla.geckoview:geckoview-arm64-v8a:"+current
            if gradle.count(expected)!=1:raise ValueError("Gecko dependency differs from version metadata")
            gradle=gradle.replace(expected,"org.mozilla.geckoview:geckoview-arm64-v8a:"+candidate)
            notices=change_notice(notices,"GeckoView "+current+" —","GeckoView "+candidate+" —")
            notices,count=re.subn(r"(?m)^https://(?:hg\.mozilla\.org/[^\s]+/rev/[a-f0-9]+|github\.com/mozilla(?:-firefox)?/firefox/(?:commit|tree)/[a-f0-9]+)$",info["sourceUrl"],notices,count=1)
            if count!=1:raise ValueError("Gecko source notice not found")
            versions["geckoView"]=candidate;changes.append("GeckoView "+current+" → "+candidate)
        if include_extensions:
            for key,folder,slug,guid in EXTENSIONS:
                oldver=versions[key]
                v,f=require_amo(json.loads(download(AMO+slug+"/",4*1024*1024)),guid)
                newver=v["version"]
                if numeric_version(newver)<=numeric_version(oldver):continue
                compat=v.get("compatibility",{}).get("android") or v.get("compatibility",{}).get("firefox") or {}
                check_compat(compat.get("min"),compat.get("max"),versions["geckoView"])
                data=download(f["url"],64*1024*1024)
                if hashlib.sha256(data).hexdigest()!=f["hash"].split(":",1)[1].lower():raise ValueError("AMO SHA-256 mismatch")
                dest=tmp/folder
                new=extract_xpi(data,dest);old=parse_manifest(ASSETS/folder/"manifest.json")
                if old.get("version")!=oldver or new.get("version")!=newver:raise ValueError("Extension version mismatch")
                security_review(old,new,guid)
                settings=gecko_settings(new);check_compat(settings.get("strict_min_version"),settings.get("strict_max_version"),versions["geckoView"])
                android_settings=(new.get("browser_specific_settings") or {}).get("gecko_android",{})
                check_compat(android_settings.get("strict_min_version"),android_settings.get("strict_max_version"),versions["geckoView"])
                name="uBlock Origin" if key=="uBlockOrigin" else "Video Background Play Fix"
                if key=="uBlockOrigin":
                    if not (dest/"LICENSE.txt").exists():raise ValueError("uBlock license disappeared")
                    archive=source_archive(key,newver,tmp)
                    sources.append((archive,ROOT/"upstream"/f"uBlock-Origin-{newver}-source.tar.gz"))
                    notices=change_notice(notices,f"https://github.com/gorhill/uBlock/tree/{oldver}",f"https://github.com/gorhill/uBlock/tree/{newver}")
                else:
                    archive=source_archive(key,newver,tmp)
                    sources.append((archive,ROOT/"upstream"/f"Video-Background-Play-Fix-{newver}-source.tar.gz"))
                notices=change_notice(notices,f"{name} {oldver} —",f"{name} {newver} —")
                versions[key]=newver;changes.append(f"{name} {oldver} → {newver}");replacements.append((dest,ASSETS/folder))
        # Do not change any tracked file until all upstream checks succeed.
        for source,dest in replacements:
            shutil.rmtree(dest);shutil.copytree(source,dest)
        for source,dest in sources:
            dest.parent.mkdir(exist_ok=True);shutil.copyfile(source,dest)
        if changes:
            GRADLE.write_text(gradle);NOTICES.write_text(notices);VERSIONS.write_text(json.dumps(versions,indent=2)+"\n")
            # Keep only the matching extension source tarballs in the working tree.
            for p in (ROOT/"upstream").glob("uBlock-Origin-*-source.tar.gz"):
                if p.name!=f"uBlock-Origin-{versions['uBlockOrigin']}-source.tar.gz":p.unlink()
            for p in (ROOT/"upstream").glob("Video-Background-Play-Fix-*-source.tar.gz"):
                if p.name!=f"Video-Background-Play-Fix-{versions['videoBackgroundPlayFix']}-source.tar.gz":p.unlink()
    return changes
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--gecko-only",action="store_true",help="Leave bundled extensions pinned")
    p.add_argument("--report",type=pathlib.Path,required=True)
    args=p.parse_args()
    changes=refresh(not args.gecko_only)
    args.report.write_text(json.dumps(changes,ensure_ascii=False,indent=2)+"\n")
    print("\n".join(changes) if changes else "All components already current")
if __name__=="__main__":main()
