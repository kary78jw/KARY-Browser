package app.kary.browser.gecko;
import java.util.Map;
final class PrivacyRulesTest {
    private static int count;
    private static void check(boolean ok){if(!ok)throw new AssertionError("privacy check "+(++count));count++;}
    public static void main(String[] args){
        check(PrivacyRules.origin("https://Example.COM:443/path?q=secret").equals("https://example.com"));
        check(PrivacyRules.origin("https://example.com:8443/").equals("https://example.com:8443"));
        check(PrivacyRules.origin("https://user@example.com/").isEmpty());
        check(PrivacyRules.origin("file:///secret").isEmpty());
        check(PrivacyRules.origin("https://example.com:99999/").isEmpty());
        check(PrivacyRules.sameSecureOrigin("https://example.com/a","https://EXAMPLE.com:443/b"));
        check(!PrivacyRules.sameSecureOrigin("https://example.com","http://example.com"));
        check(!PrivacyRules.sameSecureOrigin("https://example.com","https://example.com.evil.test"));
        check(!PrivacyRules.sameSecureOrigin("https://example.com","https://example.com:8443"));
        check(!PrivacyRules.sameSecureOrigin("http://example.com","http://example.com"));
        check(PrivacyRules.connectionIcon(false,true,true,false)==PrivacyRules.ConnectionIcon.LOCK);
        check(PrivacyRules.connectionIcon(false,true,false,false)==PrivacyRules.ConnectionIcon.WARNING);
        check(PrivacyRules.connectionIcon(false,false,true,false)==PrivacyRules.ConnectionIcon.HIDDEN);
        check(PrivacyRules.connectionIcon(true,true,true,false)==PrivacyRules.ConnectionIcon.HIDDEN);
        check(PrivacyRules.connectionIcon(true,true,true,true)==PrivacyRules.ConnectionIcon.HIDDEN);
        check(PrivacyRules.connectionIcon(false,true,true,true)==PrivacyRules.ConnectionIcon.PRIVATE_LOCK);
        check(PrivacyRules.connectionIcon(false,true,false,true)==PrivacyRules.ConnectionIcon.PRIVATE_WARNING);
        check(PrivacyRules.connectionIcon(false,false,true,true)==PrivacyRules.ConnectionIcon.PRIVATE_ONLY);
        for(PrivacyRules.ConnectionIcon icon:PrivacyRules.ConnectionIcon.values()){
            check(icon.secure()==(icon==PrivacyRules.ConnectionIcon.LOCK||icon==PrivacyRules.ConnectionIcon.PRIVATE_LOCK));
            check(icon.privateMode()==(icon==PrivacyRules.ConnectionIcon.PRIVATE_ONLY||icon==PrivacyRules.ConnectionIcon.PRIVATE_LOCK||icon==PrivacyRules.ConnectionIcon.PRIVATE_WARNING));
        }
        check(PrivacyRules.fileName("attachment; filename*=UTF-8''%ED%95%9C%EA%B8%80.pdf","https://example.com/").equals("한글.pdf"));
        check(PrivacyRules.fileName("attachment; filename=\"../../evil.apk\"","https://example.com/").equals(".._.._evil.apk"));
        check(PrivacyRules.fileName("", "https://example.com/file.zip?session=secret").equals("file.zip"));
        check(PrivacyRules.fileName("attachment; filename=\"..\"","https://example.com/").equals("download"));
        check(PrivacyRules.header(Map.of("content-TYPE","image/png"),"Content-Type").equals("image/png"));
        check(PrivacyRules.mime("application/pdf; charset=utf-8").equals("application/pdf"));
        check(PrivacyRules.mime("malformed").equals("application/octet-stream"));
        System.out.println("Privacy rules: "+count+" checks passed");
    }
}
