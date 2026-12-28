#!/usr/bin/env python3
"""Offline unit tests for the CI planning, upstream validation and archive safety."""
import hashlib,io,json,pathlib,sys,tempfile,unittest,zipfile
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"tools"))
from prepare_release import plan
from refresh_components import latest_gecko,numeric_version,security_review,extract_xpi,checked_url,require_amo,check_compat
class AutomationTest(unittest.TestCase):
    def setUp(self):
        self.components={"geckoView":"162.0.20261218144139","uBlockOrigin":"1.78.2"}
        self.prev={"schema":1,"packageName":"app.kary.browser.gecko","versionCode":10,"versionName":"2.0.9","components":self.components}
    def test_stable_selection(self):
        xml=b'<metadata><versioning><versions><version>162.0.20261218144139</version><version>163.0.20261221102000</version><version>164.0a1.20261224102000</version></versions></versioning></metadata>'
        self.assertEqual(latest_gecko(xml),"163.0.20261221102000")
        with self.assertRaises(ValueError):numeric_version("164.0a1.20261224102000",True)
    def test_no_duplicate_version(self):
        self.assertEqual(plan(10,"2.0.9",self.components,self.prev,[],False),(False,10,"2.0.9"))
        self.assertEqual(plan(10,"2.0.9",self.components,self.prev,["Engine updated"],False),(True,11,"2.0.10"))
        self.assertEqual(plan(10,"2.0.9",self.components,self.prev,[],True),(True,11,"2.0.10"))
        self.assertEqual(plan(10,"2.0.9",self.components,None,[],False),(True,10,"2.0.9"))
        self.assertEqual(plan(11,"2.0.10",self.components,self.prev,[],False),(True,11,"2.0.10"))
        with self.assertRaises(ValueError):plan(9,"2.0.8",self.components,self.prev,[],True)
        with self.assertRaises(ValueError):plan(11,"2.0.9",self.components,self.prev,[],True)
    def test_safe_upstream(self):
        self.assertEqual(checked_url("https://addons.mozilla.org/api/v5/"),"https://addons.mozilla.org/api/v5/")
        for url in ("http://addons.mozilla.org/a","https://bad.example/a","https://a:b@addons.mozilla.org/a","https://addons.mozilla.org:999/a"):
            with self.assertRaises(ValueError):checked_url(url)
    def test_permissions(self):
        base={"manifest_version":2,"applications":{"gecko":{"id":"ext"}},"permissions":["tabs"],"content_scripts":[{"matches":["https://example.org/*"]}]}
        security_review(base,dict(base),"ext")
        with self.assertRaises(ValueError):security_review(base,dict(base,permissions=["tabs","nativeMessaging"]),"ext")
        with self.assertRaises(ValueError):security_review(base,dict(base,content_scripts=[{"matches":["<all_urls>"]}]),"ext")
        with self.assertRaises(ValueError):security_review(base,dict(base,manifest_version=3),"ext")
    def test_amo_state(self):
        m={"guid":"ext","current_version":{"file":{"status":"public","hash":"sha256:"+"a"*64}}}
        require_amo(m,"ext")
        with self.assertRaises(ValueError):require_amo(m,"other")
        m["current_version"]["file"]["status"]="unreviewed"
        with self.assertRaises(ValueError):require_amo(m,"ext")
        check_compat("128.0","*","162.0.20261218144139")
        with self.assertRaises(ValueError):check_compat("163.0","*","162.0.20261218144139")
    def test_extraction(self):
        with tempfile.TemporaryDirectory() as tmp:
            out=pathlib.Path(tmp)
            b=io.BytesIO()
            with zipfile.ZipFile(b,"w") as z:z.writestr("../escape","bad")
            with self.assertRaises(ValueError):extract_xpi(b.getvalue(),out/"bad")
            self.assertFalse((out/"escape").exists())
            b=io.BytesIO()
            with zipfile.ZipFile(b,"w") as z:
                z.writestr("manifest.json",'{"version":"1.2"}')
                z.writestr("META-INF/mozilla.sf","test")
            self.assertEqual(extract_xpi(b.getvalue(),out/"good")["version"],"1.2")
if __name__=="__main__":unittest.main()
