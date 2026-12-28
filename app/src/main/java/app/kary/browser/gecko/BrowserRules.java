package app.kary.browser.gecko;
import java.net.URI;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
final class BrowserRules {
 private static final Set<String> AD_DOMAINS=new HashSet<>(Arrays.asList(
 "doubleclick.net","googlesyndication.com","googleadservices.com","googletagservices.com","adservice.google.com",
 "adnxs.com","adsrvr.org","rubiconproject.com","openx.net","pubmatic.com","indexww.com","casalemedia.com",
 "criteo.com","criteo.net","taboola.com","outbrain.com","advertising.com","adform.net","adroll.com",
 "bidswitch.net","smartadserver.com","sharethrough.com","yieldmo.com","media.net","inmobi.com",
 "moatads.com","scorecardresearch.com","quantserve.com","adsafeprotected.com","adition.com","adgrx.com",
 "adcolony.com","unityads.unity3d.com","vungle.com","applovin.com","adfit.kakao.com",
 "ad.naver.com","adcr.naver.com","adimg.daumcdn.net","ad.daum.net","ads.yahoo.com","ads.twitter.com",
 "analytics.google.com","google-analytics.com","clustrmaps.com","chartbeat.com","hotjar.com"));
 static boolean blocked(String host) {
  if(host==null)return false;String h=host.toLowerCase(Locale.ROOT);
  while(h.endsWith("."))h=h.substring(0,h.length()-1);
  while(!h.isEmpty()){if(AD_DOMAINS.contains(h))return true;int i=h.indexOf('.');if(i<0)break;h=h.substring(i+1);}
  return false;
 }
 static boolean youtubeHost(String host){
  if(host==null)return false;
  String h=host.toLowerCase(Locale.ROOT);
  while(h.endsWith("."))h=h.substring(0,h.length()-1);
  return h.equals("youtube.com")||h.endsWith(".youtube.com")||h.equals("youtube-nocookie.com")||h.endsWith(".youtube-nocookie.com");
 }
 static boolean blockedRequest(String host,String path){
  if(blocked(host))return true;
  if(!youtubeHost(host)||path==null)return false;
  // Known advertisement-only requests. Do not block googlevideo.com, media segments or the player API.
  return path.equals("/pagead")||path.startsWith("/pagead/")||path.equals("/api/stats/ads")||path.startsWith("/api/stats/ads/");
 }
 static boolean webUrl(String value){
  try{URI u=new URI(value);String s=u.getScheme();return ("http".equalsIgnoreCase(s)||"https".equalsIgnoreCase(s))&&u.getRawAuthority()!=null&&!u.getRawAuthority().isEmpty()&&u.getRawUserInfo()==null;}catch(Exception e){return false;}
 }
 static String destination(String raw){
  String s=raw==null?"":raw.trim();
  if(s.isEmpty())return "";
  if(s.matches("(?i)^https?://.*")&&webUrl(s))return s;
  if(!s.matches(".*\\s.*")&&s.matches("(?iu)^(?:localhost|(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]*[\\p{L}\\p{N}])?\\.)+[\\p{L}\\p{N}-]+)(?::[0-9]+)?(?:[/?#].*)?$")){
   if(webUrl("https://"+s))return "https://"+s;
  }
  try{return "https://www.google.com/search?q="+URLEncoder.encode(s,"UTF-8");}catch(Exception e){return "https://www.google.com/";}
 }
 static String safeName(String raw){String r=raw==null?"download":raw.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_").trim();if(r.isEmpty()||r.equals(".")||r.equals(".."))r="download";return r.length()>140?r.substring(0,140):r;}
}
