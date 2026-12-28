package app.kary.browser.gecko;

import java.net.URI;
import java.util.Locale;

/** The optional site-specific rule set follows the global ad-block switch. */
final class ChzzkFilterPolicy {
    private ChzzkFilterPolicy(){}
    static boolean target(boolean masterRequested,boolean masterBusy,boolean masterEnabled,boolean siteRequested){
        return masterRequested&&siteRequested&&(masterBusy||masterEnabled);
    }
    static boolean isChzzkPage(String url){
        if(!BrowserRules.webUrl(url))return false;
        try{
            String host=new URI(url).getHost();
            if(host==null)return false;
            host=host.toLowerCase(Locale.ROOT);
            return host.equals("chzzk.naver.com")||host.endsWith(".chzzk.naver.com");
        }catch(Exception e){return false;}
    }
    static boolean canToggle(boolean masterBusy,boolean masterEnabled,boolean siteEnabled){
        // A failed disable remains visible and can be retried even with the master off.
        return !masterBusy&&(masterEnabled||siteEnabled);
    }
}
