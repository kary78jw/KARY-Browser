package app.kary.browser.gecko;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;

/** Browser-wide DNS preference and a bounded, per-navigation resolver retry. */
final class SecureDnsPolicy {
    enum Provider {
        CLOUDFLARE("Cloudflare","https://cloudflare-dns.com/dns-query"),
        GOOGLE("Google","https://dns.google/dns-query");
        final String label,endpoint;
        Provider(String label,String endpoint){this.label=label;this.endpoint=endpoint;}
        Provider other(){return this==CLOUDFLARE?GOOGLE:CLOUDFLARE;}
        static Provider parse(String value){return "GOOGLE".equals(value)?GOOGLE:CLOUDFLARE;}
    }
    enum Mode { DISABLED, FALLBACK, STRICT }
    boolean enabled,automatic,strict;
    Mode mode(){return !enabled?Mode.DISABLED:strict?Mode.STRICT:Mode.FALLBACK;}
    Provider preferred,active;
    long revision;
    SecureDnsPolicy(boolean enabled,boolean automatic,Provider preferred){
        configure(enabled,automatic,preferred);
    }
    void configure(boolean enabled,boolean automatic,Provider preferred){
        this.enabled=enabled;this.automatic=automatic;this.preferred=preferred;active=preferred;revision++;
    }
    Provider retryProvider(Provider attempted){
        if(!enabled||!automatic||attempted==null)return null;
        // Multiple tabs that failed on the same server can use the one already switched to.
        return active==attempted?attempted.other():active;
    }
    static boolean publicDnsName(String url){
        if(!BrowserRules.webUrl(url))return false;
        try{
            String h=new URI(url).getHost();
            if(h==null)return false;
            h=h.toLowerCase(Locale.ROOT);
            while(h.endsWith("."))h=h.substring(0,h.length()-1);
            return h.contains(".")&&!h.contains(":")&&!h.matches("[0-9.]+")
                &&!h.endsWith(".local")&&!h.endsWith(".localhost")&&!h.endsWith(".lan")
                &&!h.endsWith(".internal")&&!h.endsWith(".home.arpa")
                &&!h.equals("home.arpa")&&!h.endsWith(".onion");
        }catch(Exception e){return false;}
    }
    static boolean sameUri(String a,String b){
        if(a==null||b==null)return false;
        // Gecko can canonicalize the initial address (including an empty path).
        // Fragments are not part of a DNS/HTTP request.
        if(Objects.equals(a.split("#",2)[0],b.split("#",2)[0]))return true;
        if(!BrowserRules.webUrl(a)||!BrowserRules.webUrl(b))return false;
        try{
            URI x=new URI(a),y=new URI(b);
            if(x.getHost()==null||y.getHost()==null)return false;
            return x.getScheme().equalsIgnoreCase(y.getScheme())&&x.getHost().equalsIgnoreCase(y.getHost())
                &&port(x)==port(y)&&path(x).equals(path(y))&&Objects.equals(x.getRawQuery(),y.getRawQuery());
        }catch(Exception e){return false;}
    }
    private static int port(URI uri){return uri.getPort()!=-1?uri.getPort():"https".equalsIgnoreCase(uri.getScheme())?443:80;}
    private static String path(URI uri){String path=uri.getRawPath();return path==null||path.isEmpty()?"/":path;
    }

    static final class Attempt {
        long token;
        String uri;
        Provider provider;
        boolean directGet,used,pending,dispatched;
        void begin(String url,Provider p,boolean get){
            token++;uri=url;provider=p;directGet=get;used=false;pending=false;dispatched=false;
        }
        void requested(String url,Provider p,boolean redirect,boolean direct,boolean gesture){
            if(redirect&&uri!=null){
                if(pending){begin(url,p,false);return;}
                uri=url;directGet=false;return;
            }
            // A delegate callback for an app-issued initial GET or its own retry
            // must not reset the retry budget.
            if(sameUri(uri,url)&&((direct&&(directGet||dispatched))||(used&&!gesture)))return;
            begin(url,p,false);
        }
        void started(String url,Provider p){
            if(!BrowserRules.webUrl(url))return;
            if(pending||uri==null){begin(url,p,false);return;}
            if(!sameUri(uri,url)){uri=url;directGet=false;}
        }
        boolean reserve(String url,Provider current,boolean dnsError,boolean connectionError){
            if(!publicDnsName(url))return false;
            if(uri==null)begin(url,current,false);
            if(!sameUri(uri,url)||used||(!dnsError&&!(connectionError&&directGet)))return false;
            used=true;pending=true;return true;
        }
        boolean pending(long ticket){return ticket==token&&pending;}
        void dispatch(long ticket,Provider p){
            if(!pending(ticket))return;
            provider=p;pending=false;dispatched=true;directGet=true;
        }
        void cancel(long ticket){if(ticket==token)pending=false;}
        void complete(){token++;uri=null;provider=null;directGet=false;used=false;pending=false;dispatched=false;}
    }
}
