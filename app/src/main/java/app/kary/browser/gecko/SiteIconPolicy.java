package app.kary.browser.gecko;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;

/** Scope favicon messages to the current top-level web document; accept a tiny raster only. */
final class SiteIconPolicy {
    static final int MAX_BASE64=24576, MAX_BYTES=18432, MAX_SIDE=48;
    private SiteIconPolicy(){}
    private static URI parse(String url){
        if(url==null||url.length()>32768)return null;
        try{
            URI u=new URI(url);
            String scheme=u.getScheme();
            if(scheme==null||(!scheme.equalsIgnoreCase("http")&&!scheme.equalsIgnoreCase("https"))
                    ||u.getHost()==null||u.getUserInfo()!=null)return null;
            return u;
        }catch(Exception e){return null;}
    }
    private static int port(URI u){
        return u.getPort()==-1?(u.getScheme().equalsIgnoreCase("https")?443:80):u.getPort();
    }
    private static boolean origin(URI a,URI b){
        return a!=null&&b!=null&&a.getScheme().equalsIgnoreCase(b.getScheme())
            &&a.getHost().toLowerCase(Locale.ROOT).equals(b.getHost().toLowerCase(Locale.ROOT))&&port(a)==port(b);
    }
    static boolean sameOrigin(String a,String b){return origin(parse(a),parse(b));}
    private static String path(URI u){String p=u.getRawPath();return p==null||p.isEmpty()?"/":p;}
    static boolean sameDocument(String a,String b){
        URI x=parse(a),y=parse(b);return origin(x,y)&&path(x).equals(path(y))&&Objects.equals(x.getRawQuery(),y.getRawQuery());
    }
    // A same-origin icon fills an empty slot; a known exact document wins.
    static boolean shouldReplaceBookmarkIcon(String bookmark,boolean hasStored,String candidate){
        return sameOrigin(bookmark,candidate)&&(!hasStored||sameDocument(bookmark,candidate));
    }
    private static long uint(byte[] b,int i){
        return ((long)(b[i]&255)<<24)|((long)(b[i+1]&255)<<16)|((long)(b[i+2]&255)<<8)|(b[i+3]&255);
    }
    static boolean validPng(byte[] b){
        if(b==null||b.length<33||b.length>MAX_BYTES)return false;
        int[] sig={137,80,78,71,13,10,26,10};
        for(int i=0;i<sig.length;i++)if((b[i]&255)!=sig[i])return false;
        if(uint(b,8)!=13||b[12]!='I'||b[13]!='H'||b[14]!='D'||b[15]!='R')return false;
        long w=uint(b,16),h=uint(b,20);return w>0&&h>0&&w<=MAX_SIDE&&h<=MAX_SIDE;
    }
}
