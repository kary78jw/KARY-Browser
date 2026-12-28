package app.kary.browser.gecko;
public class UpdatePolicyTest {
    static int tests;
    private static void check(boolean b) { tests++; if(!b) throw new AssertionError("Case "+tests); }
    private static void reject(Runnable r) {
        tests++;try{r.run();throw new AssertionError("Expected rejection in case "+tests);}
        catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args) {
        check(UpdatePolicy.https("https://example.org/update.json").getHost().equals("example.org"));
        check(UpdatePolicy.https("HTTPS://example.org:443/a?b=c").getPort()==443);
        reject(()->UpdatePolicy.https("http://example.org/a"));
        reject(()->UpdatePolicy.https("https://user:pass@example.org/a"));
        reject(()->UpdatePolicy.https("https://example.org/a#fragment"));
        reject(()->UpdatePolicy.https("file:///data/local/a"));
        reject(()->UpdatePolicy.https("https:///nohost"));
        reject(()->UpdatePolicy.https("https://example.org:99999/a"));
        check(UpdatePolicy.feed("owner/KARY-Browser").equals("https://github.com/owner/KARY-Browser/releases/latest/download/update.json"));
        check(UpdatePolicy.feed("https://github.com/owner/KARY-Browser.git").equals("https://github.com/owner/KARY-Browser/releases/latest/download/update.json"));
        check(UpdatePolicy.feed("https://example.org/update.json").equals("https://example.org/update.json"));
        check(UpdatePolicy.feed("").isEmpty());
        reject(()->UpdatePolicy.feed("owner/.."));
        reject(()->UpdatePolicy.https("https://example.org:0/file"));
        check(UpdatePolicy.newer(8,9));
        check(!UpdatePolicy.newer(9,9));check(!UpdatePolicy.newer(9,8));
        check(!UpdatePolicy.newer(9,2147483648L));check(!UpdatePolicy.newer(9,-1));
        check(UpdatePolicy.validSize(1));check(UpdatePolicy.validSize(UpdatePolicy.MAX_APK_BYTES));
        check(!UpdatePolicy.validSize(0));check(!UpdatePolicy.validSize(UpdatePolicy.MAX_APK_BYTES+1));
        String h="ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789";
        check(UpdatePolicy.hash(h).equals(h.toLowerCase()));
        reject(()->UpdatePolicy.hash("abc"));reject(()->UpdatePolicy.hash(h.replace('A','g')));
        check(UpdatePolicy.validFileName(h.toLowerCase()+".apk"));check(!UpdatePolicy.validFileName("../"+h.toLowerCase()+".apk"));
        check(!UpdatePolicy.validFileName("other.apk"));
        check(UpdatePolicy.hex(new byte[]{0,15,16,-1}).equals("000f10ff"));
        System.out.println(tests+" update policy tests passed");
    }
}
