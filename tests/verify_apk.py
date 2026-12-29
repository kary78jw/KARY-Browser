#!/usr/bin/env python3
"""Static integrity check: Gecko and all bundled add-on files are actually in APK."""
import hashlib, json, sys
from pathlib import Path
from zipfile import ZipFile
root=Path(__file__).resolve().parents[1]/'app/src/main/assets'
with ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None, 'corrupt zip member'
    names=set(z.namelist())
    assert not any(n.startswith('assets/chzzk-filter/') for n in names), 'retired CHZZK extension bundled'
    for name in ('assets/omni.ja','lib/arm64-v8a/libxul.so','lib/arm64-v8a/libmozglue.so','classes.dex'):
        assert name in names, 'missing '+name
    for extension in ('ublock','background-play','offline-capture'):
        files=[p for p in (root/extension).rglob('*') if p.is_file()]
        for p in files:
            n='assets/'+p.relative_to(root).as_posix()
            assert n in names, 'missing '+n
            assert hashlib.sha256(z.read(n)).digest()==hashlib.sha256(p.read_bytes()).digest(), 'changed '+n
        m=json.loads(z.read('assets/'+extension+'/manifest.json'))
        print(extension, m['version'], len(files), 'exactly matched files')
    for name in ('THIRD_PARTY.txt','Apache-2.0','MPL-2.0','VideoBackgroundPlayFix-LICENSE.txt'):
        assert 'assets/licenses/'+name in names, 'missing license '+name
print('APK resource integrity OK')
