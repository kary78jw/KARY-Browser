package app.kary.browser.gecko;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.WebExtension;
import java.util.IdentityHashMap;
import java.util.UUID;
import java.util.function.Consumer;

/** Per-session native port. Page data is accepted only in response to an explicit Save action. */
final class OfflineCapture {
    static final String ID="offline-capture@kary.browser", APP="kary_offline";
    static final int MAX_CHARS=16*1024*1024;
    static final class Result {
        final String html,title;final int missing;
        Result(String html,int missing,String title){this.html=html;this.missing=missing;this.title=title;}
    }
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final IdentityHashMap<GeckoSession,WebExtension.Port> ports=new IdentityHashMap<>();
    private WebExtension extension;
    private boolean closed;
    private Pending pending;
    private static final class Pending {
        final String id=UUID.randomUUID().toString(),url;
        final GeckoSession session;final WebExtension.Port port;
        final Consumer<Result> success;final Consumer<String> error;
        final StringBuilder html=new StringBuilder();int index;
        Pending(GeckoSession session,WebExtension.Port port,String url,Consumer<Result> success,Consumer<String> error){
            this.session=session;this.port=port;this.url=url;this.success=success;this.error=error;
        }
    }
    void setExtension(WebExtension e){if(!closed)extension=e;}
    void bind(GeckoSession session){
        if(closed||extension==null)return;
        session.getWebExtensionController().setMessageDelegate(extension,new WebExtension.MessageDelegate(){
            @Override public void onConnect(WebExtension.Port port){
                if(closed||port.sender.session!=session||!port.sender.isTopLevel()||!BrowserRules.webUrl(port.sender.url)){port.disconnect();return;}
                WebExtension.Port old=ports.put(session,port);
                if(old!=null&&old!=port){if(pending!=null&&pending.port==old)fail(pending,"저장 중 페이지가 변경되었습니다.");old.disconnect();}
                port.setDelegate(new WebExtension.PortDelegate(){
                    @Override public void onPortMessage(Object value,WebExtension.Port source){receive(value,source);}
                    @Override public void onDisconnect(WebExtension.Port source){
                        if(ports.get(session)==source)ports.remove(session);
                        if(pending!=null&&pending.port==source)fail(pending,"저장 중 페이지가 닫혔습니다.");
                    }
                });
            }
        },APP);
    }
    void request(GeckoSession session,String url,Consumer<Result> success,Consumer<String> error){
        if(closed||extension==null){error.accept("원본 저장 기능이 준비되지 않았습니다.");return;}
        if(pending!=null){error.accept("페이지 저장 중입니다.");return;}
        WebExtension.Port port=ports.get(session);
        if(port==null){error.accept("페이지가 완전히 열린 후 다시 저장해 주세요.");return;}
        Pending p=new Pending(session,port,url,success,error);pending=p;
        try{JSONObject msg=new JSONObject();msg.put("command","capture");msg.put("id",p.id);msg.put("url",url);port.postMessage(msg);}
        catch(Exception ex){fail(p,"페이지 저장 요청에 실패했습니다.");return;}
        handler.postDelayed(()->{if(pending==p)fail(p,"원본 저장 시간 또는 크기 한도를 초과했습니다.");},65000);
    }
    private void receive(Object value,WebExtension.Port source){
        Pending p=pending;if(closed||p==null||p.port!=source||!(value instanceof JSONObject))return;
        JSONObject j=(JSONObject)value;if(!p.id.equals(j.optString("id")))return;
        String type=j.optString("type");
        if("chunk".equals(type)){
            String chunk=j.optString("data","");
            if(j.optInt("index",-1)!=p.index||chunk.isEmpty()||chunk.length()>65536||p.html.length()+(long)chunk.length()>MAX_CHARS){fail(p,"원본 저장 크기 한도를 초과했습니다.");return;}
            p.html.append(chunk);p.index++;
        }else if("done".equals(type)){
            if(!p.url.equals(j.optString("url"))||p.html.length()==0){fail(p,"저장 중 페이지가 변경되었습니다.");return;}
            int missing=Math.max(0,j.optInt("missing",0));pending=null;handler.removeCallbacksAndMessages(null);
            p.success.accept(new Result(p.html.toString(),missing,j.optString("title","")));
        }else if("error".equals(type))fail(p,"현재 페이지 원본을 저장할 수 없습니다. 다시 시도해 주세요.");
    }
    private void fail(Pending p,String message){if(pending!=p)return;pending=null;handler.removeCallbacksAndMessages(null);if(!closed)p.error.accept(message);}
    void forget(GeckoSession session){WebExtension.Port p=ports.remove(session);if(p!=null){if(pending!=null&&pending.port==p)fail(pending,"저장 중 탭이 닫혔습니다.");p.disconnect();}}
    void close(){closed=true;pending=null;handler.removeCallbacksAndMessages(null);for(WebExtension.Port p:ports.values().toArray(new WebExtension.Port[0]))p.disconnect();ports.clear();}
}
