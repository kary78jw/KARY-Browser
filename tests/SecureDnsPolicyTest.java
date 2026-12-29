package app.kary.browser.gecko;

import static app.kary.browser.gecko.SecureDnsPolicy.Provider.*;

final class SecureDnsPolicyTest {
    private static final String URL="https://example.com/a";
    private static int checks;
    public static void main(String[] args){
        SecureDnsPolicy p=new SecureDnsPolicy(true,true,CLOUDFLARE);
        check(p.enabled&&p.automatic&&p.active==CLOUDFLARE);
        check(p.mode()==SecureDnsPolicy.Mode.FALLBACK);p.strict=true;check(p.mode()==SecureDnsPolicy.Mode.STRICT);
        p.configure(false,true,CLOUDFLARE);check(p.mode()==SecureDnsPolicy.Mode.DISABLED);p.configure(true,true,CLOUDFLARE);check(p.mode()==SecureDnsPolicy.Mode.STRICT);
        check(p.retryProvider(CLOUDFLARE)==GOOGLE);
        p.active=GOOGLE;check(p.retryProvider(CLOUDFLARE)==GOOGLE);
        check(p.retryProvider(GOOGLE)==CLOUDFLARE);
        p.configure(false,true,GOOGLE);check(p.retryProvider(GOOGLE)==null);
        p.configure(true,false,GOOGLE);check(p.retryProvider(GOOGLE)==null);
        p.configure(true,true,CLOUDFLARE);
        check(SecureDnsPolicy.Provider.parse("GOOGLE")==GOOGLE);
        check(SecureDnsPolicy.Provider.parse("invalid")==CLOUDFLARE);
        check(SecureDnsPolicy.publicDnsName(URL));
        check(SecureDnsPolicy.publicDnsName("http://example.org:8080/"));
        check(!SecureDnsPolicy.publicDnsName("http://localhost/"));
        check(!SecureDnsPolicy.publicDnsName("http://192.168.0.1/"));
        check(!SecureDnsPolicy.publicDnsName("http://[::1]/"));
        check(!SecureDnsPolicy.publicDnsName("http://printer.local/"));
        check(!SecureDnsPolicy.publicDnsName("http://router.home.arpa/"));
        check(!SecureDnsPolicy.publicDnsName("http://foo.onion/"));
        check(!SecureDnsPolicy.publicDnsName("https://user:password@example.com/"));
        check(!SecureDnsPolicy.publicDnsName("moz-extension://abc/"));
        check(SecureDnsPolicy.sameUri(URL,URL+"#section"));
        check(SecureDnsPolicy.sameUri("https://EXAMPLE.com","https://example.com:443/"));
        check(!SecureDnsPolicy.sameUri("https://example.com/a","http://example.com/a"));
        check(!SecureDnsPolicy.sameUri(URL,URL+"?different=1"));
        SecureDnsPolicy.Attempt a=new SecureDnsPolicy.Attempt();
        a.begin(URL,CLOUDFLARE,true);a.requested(URL,CLOUDFLARE,false,true,false);a.started(URL,CLOUDFLARE);
        check(a.directGet);check(a.reserve(URL,CLOUDFLARE,true,false));
        long ticket=a.token;
        check(a.pending(ticket));check(!a.reserve(URL,CLOUDFLARE,true,false));
        a.dispatch(ticket,GOOGLE);check(!a.pending(ticket)&&a.dispatched&&a.provider==GOOGLE);
        a.requested(URL,GOOGLE,false,true,false);a.started(URL,GOOGLE);
        check(!a.reserve(URL,GOOGLE,true,false)); // one retry, even when Gecko emits navigation callbacks
        a.requested("https://example.net/",GOOGLE,true,false,false);
        check(!a.reserve("https://example.net/",GOOGLE,true,false)); // redirected retry remains bounded
        a.begin(URL,GOOGLE,true);
        check(a.reserve(URL,GOOGLE,false,true)); // known GET connection failure
        ticket=a.token;
        a.begin("https://example.org/",GOOGLE,true);check(!a.pending(ticket)); // user navigated away
        check(!a.reserve(URL,GOOGLE,true,false)); // late error
        a.begin(URL,GOOGLE,false);check(!a.reserve(URL,GOOGLE,false,true)); // never replay uncertain upload/form
        check(!a.reserve(URL,GOOGLE,false,false)); // cert/security/offline and unrelated errors
        check(a.reserve(URL,GOOGLE,true,false));
        ticket=a.token;a.complete();check(!a.pending(ticket));
        a.begin(URL,CLOUDFLARE,true);check(a.reserve(URL,CLOUDFLARE,true,false)); // fresh navigation
        ticket=a.token;a.cancel(ticket);check(!a.pending(ticket));
        check(!a.reserve(URL,CLOUDFLARE,true,false));
        System.out.println("Secure DNS: "+checks+" checks passed");
    }
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("Check "+checks);}
}
