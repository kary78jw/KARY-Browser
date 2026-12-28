#!/usr/bin/env python3
"""Plan a monotonic KARY release based on the last published release and detected changes."""
import argparse,json,pathlib,re

ROOT=pathlib.Path(__file__).resolve().parents[1]
GRADLE=ROOT/"app/build.gradle"
VERSIONS=ROOT/"app/src/main/assets/kary-engine-versions.json"
CHANNEL=ROOT/"app/src/main/assets/kary-release-channel.txt"
def semver(value):
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+",value):raise ValueError("Expected stable X.Y.Z version")
    return tuple(map(int,value.split(".")))
def plan(code,name,components,previous,changes,force):
    ver=semver(name)
    if not 0<code<=2147483647:raise ValueError("Invalid Android versionCode")
    if previous is None:return True,code,name
    if previous.get("schema")!=1 or previous.get("packageName")!="app.kary.browser.gecko":
        raise ValueError("Previous published update.json is not a KARY release")
    last_code=previous["versionCode"];last_name=previous["versionName"];last_ver=semver(last_name)
    if not isinstance(last_code,int) or not 0<last_code<=2147483647:raise ValueError("Invalid published version code")
    if code<last_code or ver<last_ver:raise ValueError("Repository source is older than published release; restore matching source")
    if (code==last_code)!=(ver==last_ver):raise ValueError("Version name/code must both increase")
    if code>last_code and ver>last_ver:return True,code,name
    if not (changes or force or components!=previous.get("components")):return False,code,name
    if code==2147483647:raise ValueError("Version code limit reached")
    return True,code+1,f"{ver[0]}.{ver[1]}.{ver[2]+1}"
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--previous",type=pathlib.Path)
    p.add_argument("--changes",type=pathlib.Path,required=True);p.add_argument("--force",action="store_true")
    p.add_argument("--repository",required=True);p.add_argument("--output",type=pathlib.Path,required=True)
    p.add_argument("--notes",type=pathlib.Path,required=True);a=p.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]+",a.repository):
        raise ValueError("Invalid GitHub repository")
    previous=json.loads(a.previous.read_text()) if a.previous else None
    text=GRADLE.read_text();code=int(re.search(r"(?m)^\s*versionCode\s+(\d+)\s*$",text)[1]);name=re.search(r"(?m)^\s*versionName\s+'([^']+)'\s*$",text)[1]
    components=json.loads(VERSIONS.read_text());changes=json.loads(a.changes.read_text())
    publish,code,name=plan(code,name,components,previous,changes,a.force)
    if publish:
        text=re.sub(r"(?m)^(\s*versionCode\s+)\d+(\s*)$",lambda m:m[1]+str(code)+m[2],text)
        text=re.sub(r"(?m)^(\s*versionName\s+)'[^']+'(\s*)$",lambda m:m[1]+"'"+name+"'"+m[2],text)
        GRADLE.write_text(text)
        CHANNEL.write_text(f"https://github.com/{a.repository}/releases/latest/download/update.json\n")
    a.output.write_text(f"publish={str(publish).lower()}\nversion={name}\ncode={code}\ntag=v{name}\n")
    notes=["KARY-CI managed release",f"KARY Browser {name} ({code})",*changes]
    if not changes:notes.append("앱 기능 및 검증된 릴리스 빌드")
    notes.append("설치된 KARY 앱과 동일한 서명 인증서, APK SHA-256 및 버전 검증 적용.")
    a.notes.write_text("\n".join(notes)+"\n")
    print(f"Publish={publish}, version={name}, versionCode={code}")
if __name__=="__main__":main()
