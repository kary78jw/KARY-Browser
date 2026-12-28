package app.kary.browser.gecko;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Pure policy checks shared by the updater and its host-side test. */
final class UpdatePolicy {
    static final long MAX_APK_BYTES = 512L * 1024 * 1024;
    static final int MAX_FEED_BYTES = 256 * 1024;
    private static final Pattern HASH = Pattern.compile("[a-fA-F0-9]{64}");
    private UpdatePolicy() {}
    static URI https(String raw) {
        if (raw == null || raw.length() > 4096) throw new IllegalArgumentException("HTTPS 주소를 확인하세요.");
        URI u = URI.create(raw.trim());
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null ||
                u.getUserInfo() != null || u.getFragment() != null ||
                u.getPort() < -1 || u.getPort() == 0 || u.getPort() > 65535)
            throw new IllegalArgumentException("인증 정보가 없는 HTTPS 주소만 사용할 수 있습니다.");
        return u;
    }
    /** Accept an ordinary HTTPS feed or a GitHub repository shorthand. */
    static String feed(String raw) {
        String value=raw==null?"":raw.trim();if(value.isEmpty())return "";
        String repo=value;
        if(value.toLowerCase(Locale.ROOT).startsWith("https://github.com/")){
            URI uri=https(value);
            if("github.com".equalsIgnoreCase(uri.getHost())&&uri.getPort()==-1&&uri.getRawQuery()==null){
                repo=uri.getPath().replaceAll("^/|/$","");
                if(repo.endsWith(".git"))repo=repo.substring(0,repo.length()-4);
            }
        }
        if(repo.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}")&&!repo.endsWith("/.")&&!repo.endsWith("/.."))
            return "https://github.com/"+repo+"/releases/latest/download/update.json";
        return https(value).toString();
    }
    static String hash(String s) {
        if (s == null || !HASH.matcher(s).matches()) throw new IllegalArgumentException("SHA-256 값이 올바르지 않습니다.");
        return s.toLowerCase(Locale.ROOT);
    }
    static boolean newer(long installed, long candidate) {
        return installed >= 0 && candidate > installed && candidate <= Integer.MAX_VALUE;
    }
    static boolean validSize(long n) { return n > 0 && n <= MAX_APK_BYTES; }
    static boolean validFileName(String name) {
        return name != null && name.matches("[a-f0-9]{64}\\.apk");
    }
    static String hex(byte[] bytes) {
        char[] chars = "0123456789abcdef".toCharArray();
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 255; result[i*2] = chars[b >>> 4]; result[i*2+1] = chars[b & 15];
        }
        return new String(result);
    }
}
