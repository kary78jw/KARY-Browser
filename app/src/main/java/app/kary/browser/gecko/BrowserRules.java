package app.kary.browser.gecko;
import java.net.URI;
import java.net.URLEncoder;
import java.net.URLDecoder;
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
 // Keep browser URLs separate from Android app links. Do not pass internal
 // Gecko, filesystem, content-provider or script schemes to Android.
 private static final Set<String> NON_APP_SCHEMES=new HashSet<>(Arrays.asList(
  "http","https","about","moz-extension","data","blob","file","content","javascript","resource",
  "chrome","jar","view-source","moz-safe-about","moz-icon","moz","wyciwyg","ws","wss","ftp",
  "android-app","android.resource","filesystem"));
 static String scheme(String value){
  if(value==null||value.length()>16384)return "";
  // Android Intent URI extras follow Android's grammar, not java.net.URI.
  // Only recognize the structured wrapper; the Activity parses and sanitizes it.
  if(value.startsWith("intent:")&&value.indexOf("#Intent;")>7&&value.endsWith(";end")
    &&!value.matches("(?s).*\\p{Cntrl}.*"))return "intent";
  try{
   URI u=new URI(value);String scheme=u.getScheme();
   if(scheme==null||u.getRawSchemeSpecificPart()==null||u.getRawSchemeSpecificPart().isEmpty())return "";
   return scheme.toLowerCase(Locale.ROOT);
  }catch(Exception e){return "";}
 }
 static boolean engineUrl(String value){
  return value!=null&&(webUrl(value)||value.regionMatches(true,0,"about:",0,6)||value.regionMatches(true,0,"moz-extension:",0,14)||value.regionMatches(true,0,"data:",0,5)||value.regionMatches(true,0,"blob:",0,5));
 }
 static boolean externalLink(String value){
  String s=scheme(value);return !s.isEmpty()&&!s.startsWith("moz-")&&!NON_APP_SCHEMES.contains(s);
 }
 static boolean safeIntentData(String value,boolean explicitPackage){
  String s=scheme(value);
  return (externalLink(value)&&!s.equals("intent"))||(explicitPackage&&webUrl(value));
 }
 // Only clean HTTPS URLs can be offered to Android's default app-link resolver.
 static boolean httpsAppLink(String url){
  try{URI u=new URI(url);return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null
    &&u.getRawUserInfo()==null&&u.getPort()<=65535&&url.length()<=16384;}catch(Exception e){return false;}
 }
 static String bridgeHost(String url){
  if(!httpsAppLink(url))return "";
  try{String h=new URI(url).getHost().toLowerCase(Locale.ROOT);
   return h.endsWith(".airbridge.io")?h:"";}catch(Exception e){return "";}
 }
 // Exact known Toss entry hosts; never grant privileges to lookalike domains.
 static boolean tossHost(String url){
  if(!httpsAppLink(url))return false;
  try{URI u=new URI(url);int port=u.getPort();if(port!=-1&&port!=443)return false;
   String h=u.getHost().toLowerCase(Locale.ROOT);
   return h.equals("toss.shopping")||h.equals("www.toss.shopping")||h.equals("toss.onelink.me")
    ||h.equals("toss.im")||h.equals("ul.toss.im")||h.equals("minion.toss.im")||h.equals("service.toss.im");
  }catch(Exception e){return false;}
 }
 static boolean tossScheme(String url){return "supertoss".equals(scheme(url));}
 // OneLink may contain the exact native destination. Use it only if the link
 // is from Toss and the in-app content value does not contradict the fallback.
 // No invented routes, nested decoding, or arbitrary web/app redirect targets.
 static String tossOneLinkDestination(String url){
  if(!tossHost(url))return "";
  try{
   URI u=new URI(url);if(!"toss.onelink.me".equalsIgnoreCase(u.getHost())||u.getRawQuery()==null)return "";
   String dp=null,content=null;
   for(String param:u.getRawQuery().split("&")){
    int pos=param.indexOf('=');if(pos<0)continue;
    String key=URLDecoder.decode(param.substring(0,pos),"UTF-8");
    if(!key.equals("af_dp")&&!key.equals("deep_link_value"))continue;
    String value=URLDecoder.decode(param.substring(pos+1),"UTF-8");
    if(key.equals("af_dp")){if(dp!=null)return "";dp=value;}
    else{if(content!=null)return "";content=value;}
   }
   if(dp==null||!tossScheme(dp)||(content!=null&&!content.equals(dp)))return "";
   URI target=new URI(dp);
   return target.getRawAuthority()!=null&&!target.getRawAuthority().isEmpty()&&target.getRawAuthority().indexOf('@')<0?dp:"";
  }catch(Exception e){return "";}
 }
 // One genuine gesture authorizes a bounded navigation chain and at most one app.
 // Airbridge's delayed script redirects get a longer, origin-bound window.
 static final class AppLinkGesture {
  private long tap=-1,lastRequest=-1,redirectUntil=-1,bridgeUntil=-1,newWindowUntil=-1,tossUntil=-1;
  private String bridge="",newWindow="";
  void tapped(long now){tapped(now,"");}
  void tapped(long now,String origin){clear();tap=now;if(tossHost(origin))tossUntil=now+15000L;}
  void clear(){tap=-1;redirectUntil=-1;bridgeUntil=-1;tossUntil=-1;bridge="";newWindow="";newWindowUntil=-1;}
  private boolean recentlyTapped(long now){return tap>=0&&now>=tap&&now-tap<=5000L;}
  private boolean within(long deadline,long now){return deadline>=0&&now>=0&&now<=deadline;}
  private boolean ready(long now){return lastRequest<0||now<lastRequest||now-lastRequest>=1200L;}
  private boolean fromBridge(String origin,long now){return within(bridgeUntil,now)&&!bridge.isEmpty()&&bridge.equals(bridgeHost(origin));}
  boolean allowWeb(String uri,String origin,boolean gesture,boolean redirect,long now){
   if(!httpsAppLink(uri)||!ready(now))return false;
   boolean fresh=gesture||recentlyTapped(now);
   boolean continued=redirect&&within(redirectUntil,now);
   boolean bridgeContinuation=fromBridge(origin,now);
   boolean tossContinuation=within(tossUntil,now)&&tossHost(origin)&&tossHost(uri);
   if(!fresh&&!continued&&!bridgeContinuation&&!tossContinuation)return false;
   if(fresh&&!within(redirectUntil,now))redirectUntil=now+10000L;
   if((fresh||continued)&&(tossHost(origin)||tossHost(uri))&&!within(tossUntil,now))tossUntil=now+15000L;
   String h=bridgeHost(uri);
   if(!h.isEmpty()&&(fresh||continued)&&!within(bridgeUntil,now)){bridge=h;bridgeUntil=now+15000L;}
   return true;
  }
  void rememberNewWindow(String uri,long now){newWindow=uri;newWindowUntil=now+5000L;}
  void transferTo(AppLinkGesture child,String uri,long now){
   if(!httpsAppLink(uri)||!ready(now))return;
   boolean fresh=recentlyTapped(now);
   boolean pending=uri.equals(newWindow)&&within(newWindowUntil,now);
   if(!fresh&&!pending)return;
   child.tap=fresh?tap:now;
   child.redirectUntil=within(redirectUntil,now)?redirectUntil:now+10000L;
   if(tossHost(uri))child.tossUntil=within(tossUntil,now)?tossUntil:now+15000L;
   String h=bridgeHost(uri);
   if(!h.isEmpty()){child.bridge=h;child.bridgeUntil=h.equals(bridge)&&within(bridgeUntil,now)?bridgeUntil:now+15000L;}
   clear();
  }
  void launched(long now){clear();lastRequest=now;}
  boolean claim(String uri,boolean userGesture,long now){return claim(uri,"",userGesture,now);}
  boolean claim(String uri,String origin,boolean userGesture,long now){
   boolean tossContinuation=tossScheme(uri)&&tossHost(origin)&&within(tossUntil,now);
   if(!externalLink(uri)||!ready(now)||(!userGesture&&!recentlyTapped(now)&&!fromBridge(origin,now)
     &&!tossContinuation))return false;
   launched(now);return true;
  }
 }
 // Compact address display only. Never use this value to navigate or persist tabs.
 static String displayAddress(String value){
  if(value==null||value.isEmpty())return "";
  try{
   URI u=new URI(value);String scheme=u.getScheme();
   boolean secure="https".equalsIgnoreCase(scheme);
   if(!secure&&!"http".equalsIgnoreCase(scheme))return value;
   String authority=u.getRawAuthority();if(authority==null||authority.indexOf('@')>=0)return value;
   String host=u.getHost();int port=u.getPort();
   // java.net.URI does not parse Unicode DNS names into getHost(). Display their ASCII form.
   if(host==null){
    String name=authority;int colon=name.lastIndexOf(':');
    if(colon>=0){String tail=name.substring(colon+1);if(!tail.matches("[0-9]+"))return value;port=Integer.parseInt(tail);name=name.substring(0,colon);}
    host=java.net.IDN.toASCII(name,java.net.IDN.USE_STD3_ASCII_RULES);
    if(host.isEmpty()||new URI("https://"+host).getHost()==null)return value;
   }
   if(port>65535)return value;
   host=host.toLowerCase(Locale.ROOT);
   // Omit only the conventional www prefix; keep meaningful subdomains and explicit ports.
   if(host.startsWith("www.")&&host.substring(4).contains("."))host=host.substring(4);
   return (secure?"":"http://")+host+(port>=0?":"+port:"");
  }catch(Exception e){return value;}
 }
 // Site labels are display-only; stored URLs stay intact.
 static String siteName(String url,String title){
  String host="";
  try{String h=new URI(url).getHost();if(h!=null)host=h.toLowerCase(Locale.ROOT);}catch(Exception ignored){}
  String[] domains={"cafe.naver.com","quasarzone.com","algumon.com","naver.com","youtube.com","youtu.be","ppomppu.co.kr","google.com","google.co.kr","daum.net","kakao.com","kakao.co.kr","coupang.com","instagram.com","facebook.com","github.com","namu.wiki","tistory.com","reddit.com","x.com","twitter.com"};
  String[] names={"네이버 카페","퀘이사존","알구몬","네이버","유튜브","유튜브","뽐뿌","Google","Google","다음","카카오","카카오","쿠팡","Instagram","Facebook","GitHub","나무위키","티스토리","Reddit","X","X"};
  for(int i=0;i<domains.length;i++)if(host.equals(domains[i])||host.endsWith("."+domains[i]))return names[i];
  String clean=title==null?"":title.trim();
  if(!clean.isEmpty()&&!clean.equalsIgnoreCase(url)&&!clean.equalsIgnoreCase(host)&&!clean.equalsIgnoreCase(displayAddress(url))&&!clean.matches("(?is)^[a-z][a-z0-9+.-]*://.*"))return clean;
  if(host.isEmpty()||host.matches("[0-9.]+")||host.contains(":"))return "웹사이트";
  String[] labels=host.split("\\.");
  int i=labels.length-2;if(i>0&&labels[labels.length-1].length()==2&&(labels[i].equals("co")||labels[i].equals("com")||labels[i].equals("org")||labels[i].equals("net")))i--;
  String label=java.net.IDN.toUnicode(labels[Math.max(0,i)]);
  return label.isEmpty()?"웹사이트":label.substring(0,1).toUpperCase(Locale.ROOT)+label.substring(1);
 }
 // A user-defined bookmark name takes precedence even for well-known sites.
 static String bookmarkName(String custom,String url,String title){
  String value=custom==null?"":custom.trim();
  return value.isEmpty()?siteName(url,title):value;
 }
 static String articleTitle(String captured,String fallback,String url){
  for(String v:new String[]{captured,fallback}){
   String t=v==null?"":v.trim();if(!t.isEmpty()&&!t.equalsIgnoreCase(url)&&!t.equalsIgnoreCase(displayAddress(url))&&!t.matches("(?is)^[a-z][a-z0-9+.-]*://.*"))return t.length()>300?t.substring(0,300):t;
  }
  return siteName(url,"");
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
