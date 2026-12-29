package app.kary.browser.gecko;

import java.net.URI;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.util.Map;
import java.util.regex.*;

/** Origin-scoped permissions and conservative user-facing file names. */
final class PrivacyRules {
    static String origin(String url){
        if(url==null)return "";
        try{
            URI u=new URI(url);String scheme=u.getScheme(),host=u.getHost();
            if(scheme==null||host==null||u.getUserInfo()!=null)return "";
            scheme=scheme.toLowerCase(Locale.ROOT);
            if(!scheme.equals("https")&&!scheme.equals("http"))return "";
            int port=u.getPort();if(port>65535||port==0)return "";
            boolean normal=port==-1||(scheme.equals("https")&&port==443)||(scheme.equals("http")&&port==80);
            return scheme+"://"+host.toLowerCase(Locale.ROOT)+(normal?"":":"+port);
        }catch(Exception e){return "";}
    }
    static boolean sameSecureOrigin(String page,String request){
        String origin=origin(page);return origin.startsWith("https://")&&origin.equals(origin(request));
    }
    enum ConnectionIcon {
        HIDDEN,LOCK,WARNING,PRIVATE_ONLY,PRIVATE_LOCK,PRIVATE_WARNING;
        boolean privateMode(){return this==PRIVATE_ONLY||this==PRIVATE_LOCK||this==PRIVATE_WARNING;}
        boolean secure(){return this==LOCK||this==PRIVATE_LOCK;}
    }
    // An icon describes verified transport security, not the reputation of the site.
    static ConnectionIcon connectionIcon(boolean editing,boolean web,boolean verified,boolean privateMode){
        if(editing||(!web&&!privateMode))return ConnectionIcon.HIDDEN;
        if(!web)return ConnectionIcon.PRIVATE_ONLY;
        if(verified)return privateMode?ConnectionIcon.PRIVATE_LOCK:ConnectionIcon.LOCK;
        return privateMode?ConnectionIcon.PRIVATE_WARNING:ConnectionIcon.WARNING;
    }
    static String header(Map<String,String> headers,String name){
        if(headers!=null)for(Map.Entry<String,String> h:headers.entrySet())if(name.equalsIgnoreCase(h.getKey()))return h.getValue()==null?"":h.getValue();
        return "";
    }
    static String fileName(String disposition,String url){
        String name="";
        Matcher encoded=Pattern.compile("(?i)(?:^|;)\\s*filename\\*\\s*=\\s*UTF-8''([^;]+)").matcher(disposition==null?"":disposition);
        if(encoded.find())try{name=URLDecoder.decode(encoded.group(1).trim().replace("+","%2B"),StandardCharsets.UTF_8.name());}catch(Exception ignored){}
        if(name.isEmpty()){
            Matcher plain=Pattern.compile("(?i)(?:^|;)\\s*filename\\s*=\\s*(?:\"([^\"]*)\"|([^;]*))").matcher(disposition==null?"":disposition);
            if(plain.find())name=plain.group(1)!=null?plain.group(1):plain.group(2).trim();
        }
        if(name.isEmpty())try{String path=new URI(url).getPath();if(path!=null)name=path.substring(path.lastIndexOf('/')+1);}catch(Exception ignored){}
        name=name.replaceAll("[\\p{Cf}]","");return BrowserRules.safeName(name);
    }
    static String mime(String raw){
        String type=raw==null?"":raw.split(";",2)[0].trim().toLowerCase(Locale.ROOT);
        return type.matches("[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+*-]+")?type:"application/octet-stream";
    }
}
