package app.kary.browser.gecko;
import java.util.*;
public class TabSessionBindingTest {
    public static void main(String[] args){
        Object a=new Object(),b=new Object();List<String> calls=new ArrayList<>();
        Runnable discard=()->calls.add("discard old view");
        java.util.function.Consumer<Object> install=x->calls.add(x==null?"blank new view":x==a?"new view A":"new view B");
        check(!TabSessionBinding.switchDisplay(a,a,false,discard,install)&&calls.isEmpty());
        check(TabSessionBinding.switchDisplay(a,b,false,discard,install)&&calls.equals(Arrays.asList("discard old view","new view B")));
        calls.clear();check(TabSessionBinding.switchDisplay(b,a,false,discard,install)&&calls.equals(Arrays.asList("discard old view","new view A")));
        calls.clear();check(TabSessionBinding.switchDisplay(a,null,false,discard,install)&&calls.equals(Arrays.asList("discard old view","blank new view")));
        calls.clear();check(!TabSessionBinding.switchDisplay(null,null,false,discard,install)&&calls.isEmpty());
        check(TabSessionBinding.switchDisplay(null,a,false,discard,install)&&calls.equals(Arrays.asList("discard old view","new view A")));
        calls.clear();check(TabSessionBinding.switchDisplay(a,a,true,discard,install)&&calls.equals(Arrays.asList("discard old view","new view A")));
        calls.clear();check(TabSessionBinding.switchDisplay(null,null,true,discard,install)&&calls.equals(Arrays.asList("discard old view","blank new view")));
        List<Object> tabs=new ArrayList<>();tabs.add(a);
        check(TabSessionBinding.isLive(false,false,tabs,a));
        check(!TabSessionBinding.isLive(false,true,tabs,a));
        check(!TabSessionBinding.isLive(true,false,tabs,a));
        tabs.clear();
        check(!TabSessionBinding.isLive(false,false,tabs,a));
        tabs.add(b);
        check(!TabSessionBinding.isLive(false,false,tabs,a));
        check(TabSessionBinding.isLive(false,false,tabs,b));
        check(!TabSessionBinding.shouldResume(true,"https://example.com/"));
        check(!TabSessionBinding.shouldResume(false,null));
        check(TabSessionBinding.shouldResume(false,"https://example.com/"));
        Object c=new Object(),d=new Object();
        tabs=new ArrayList<>(Arrays.asList(a,b,c,d));
        check(TabSessionBinding.moveTo(tabs,a,c)&&tabs.equals(Arrays.asList(b,c,a,d)));
        check(TabSessionBinding.moveTo(tabs,d,b)&&tabs.equals(Arrays.asList(d,b,c,a)));
        check(!TabSessionBinding.moveTo(tabs,c,c)&&tabs.equals(Arrays.asList(d,b,c,a)));
        check(!TabSessionBinding.moveTo(tabs,new Object(),a));
        check(!TabSessionBinding.moveTo(tabs,a,null));
        check(tabs.get(2)==c&&tabs.get(3)==a);
        // Bookmarks are kept in reverse display order. Reorder whole existing
        // objects, retaining each object's metadata and icon identity.
        List<Object> storedBookmarks=new ArrayList<>(Arrays.asList(c,b,a));
        check(TabSessionBinding.moveTo(storedBookmarks,a,c));
        List<Object> visibleBookmarks=new ArrayList<>(storedBookmarks);Collections.reverse(visibleBookmarks);
        check(visibleBookmarks.equals(Arrays.asList(b,c,a))&&visibleBookmarks.get(2)==a);
        check(TabSessionBinding.moveTo(storedBookmarks,a,b));Collections.reverse(storedBookmarks);
        check(storedBookmarks.equals(Arrays.asList(a,b,c)));
        int[] frame=new int[64];Arrays.fill(frame,0xff000000);
        check(TabSessionBinding.nearlyBlack(frame));
        frame[0]=0xffeeeeee;check(TabSessionBinding.nearlyBlack(frame));
        frame[1]=0xffeeeeee;check(!TabSessionBinding.nearlyBlack(frame));
        check(!TabSessionBinding.nearlyBlack(new int[]{0xff282828}));
        check(TabSessionBinding.nearlyBlack(new int[]{0x00000000}));
        check(!TabSessionBinding.nearlyBlack(new int[]{}));
        check(TabSessionBinding.suspectDisplay(true,false,false));
        check(TabSessionBinding.suspectDisplay(false,true,true));
        check(!TabSessionBinding.suspectDisplay(false,true,false));
        check(!TabSessionBinding.suspectDisplay(false,false,true));
        testLinkedReturns();
        testPullGestures();
        testChromeScroll();
        testChromeMotion();
        testChromeTapHold();
        testForegroundRecovery();
        testRestoreWatchdog();
        System.out.println("Tab session binding, pull-refresh, scroll chrome and foreground recovery checks passed");
    }
    private static void testLinkedReturns(){
        Object source=new Object(),linked=new Object(),other=new Object(),nested=new Object();
        List<Object> tabs=new ArrayList<>(Arrays.asList(source,other,linked,nested));
        check(TabSessionBinding.closeTarget(tabs,linked,source)==source);
        check(TabSessionBinding.moveTo(tabs,source,nested));
        check(TabSessionBinding.closeTarget(tabs,linked,source)==source);
        check(TabSessionBinding.closeTarget(tabs,nested,linked)==linked);
        tabs.remove(source);check(TabSessionBinding.closeTarget(tabs,linked,source)==nested);
        check(TabSessionBinding.closeTarget(Arrays.asList(other),other,null)==null);
        check(TabSessionBinding.closeTarget(Arrays.asList(other,linked),other,null)==linked);
        List<String> history=Arrays.asList("https://origin.test/a","https://origin.test/a","https://bridge.test/redirect","https://app.test/link");
        check(TabSessionBinding.previousHistoryIndex(history,3,0,"https://origin.test/a")==0);
        check(TabSessionBinding.previousHistoryIndex(history,3,-1,"https://origin.test/a")==1);
        check(TabSessionBinding.previousHistoryIndex(history,3,2,"https://origin.test/a")==1);
        check(TabSessionBinding.previousHistoryIndex(history,3,1,"https://elsewhere.test/")==-1);
        check(TabSessionBinding.previousHistoryIndex(history,0,0,"https://origin.test/a")==-1);
        // A -> new linked B -> C -> D must step D -> C -> B -> A.
        List<String> linkedHistory=Arrays.asList("about:blank","https://link.test/b","https://link.test/c","https://link.test/d");
        check(TabSessionBinding.backAction(true,true,linkedHistory,3)==TabSessionBinding.BackAction.HISTORY);
        check(TabSessionBinding.backAction(true,true,linkedHistory,2)==TabSessionBinding.BackAction.HISTORY);
        check(TabSessionBinding.backAction(true,true,linkedHistory,1)==TabSessionBinding.BackAction.OPENER);
        check(TabSessionBinding.backAction(false,true,null,-1)==TabSessionBinding.BackAction.OPENER);
        // Stale state must not cause a premature close, and independent tabs
        // keep native history (including about:blank).
        check(TabSessionBinding.backAction(true,true,null,-1)==TabSessionBinding.BackAction.HISTORY);
        check(TabSessionBinding.backAction(true,true,linkedHistory,0)==TabSessionBinding.BackAction.HISTORY);
        check(TabSessionBinding.backAction(true,false,linkedHistory,1)==TabSessionBinding.BackAction.HISTORY);
        check(TabSessionBinding.backAction(false,false,null,-1)==TabSessionBinding.BackAction.DEFAULT);
        check(TabSessionBinding.backAction(true,true,Arrays.asList("https://link.test/b","about:blank","https://link.test/c"),2)==TabSessionBinding.BackAction.HISTORY);
    }
    private static void testPullGestures(){
        // Use the input result from the actual touched scroll chain, even when
        // the previous root scroll callback or page progress has not caught up.
        check(TabSessionBinding.PullGesture.allowsOverscrollTop(true,false,false,true));
        check(!TabSessionBinding.PullGesture.allowsOverscrollTop(true,false,true,true));
        check(!TabSessionBinding.PullGesture.allowsOverscrollTop(true,false,false,false));
        check(TabSessionBinding.PullGesture.allowsOverscrollTop(false,true,true,true));
        check(TabSessionBinding.PullGesture.allowsOverscrollTop(false,true,false,true));
        check(!TabSessionBinding.PullGesture.allowsOverscrollTop(false,true,false,false));
        check(!TabSessionBinding.PullGesture.allowsOverscrollTop(false,false,false,true));
        TabSessionBinding.PullGesture g=new TabSessionBinding.PullGesture(20,30,88,8);
        g.move(23,130);g.resolve(true);check(!g.ready());g.release();check(g.ready());
        g=new TabSessionBinding.PullGesture(20,30,88,8);g.move(22,130);g.release();check(!g.ready());g.resolve(true);check(g.ready());
        g=new TabSessionBinding.PullGesture(20,30,88,8);g.move(22,130);g.resolve(false);g.release();check(!g.ready());
        g=new TabSessionBinding.PullGesture(20,30,88,8);g.move(22,100);g.resolve(true);g.release();check(!g.ready());
        g=new TabSessionBinding.PullGesture(20,30,88,8);g.move(150,38);g.move(20,140);g.resolve(true);g.release();check(!g.ready());
        g=new TabSessionBinding.PullGesture(20,30,88,8);g.move(20,5);g.move(20,140);g.resolve(true);g.release();check(!g.ready());
        g=new TabSessionBinding.PullGesture(20,30,88,8);g.move(20,150);g.move(20,60);g.resolve(true);g.release();check(!g.ready());
        // Indicator only follows an approved, predominantly downward gesture.
        g=new TabSessionBinding.PullGesture(20,30,88,8);
        g.move(20,74);check(g.visualFraction()==0f);
        g.resolve(true);check(g.visualFraction()==.5f);
        g.move(20,118);check(g.visualFraction()==1f);
        g.move(20,200);check(g.visualFraction()==1f);
        g.move(20,35);check(g.visualFraction()==0f);
        g=new TabSessionBinding.PullGesture(20,30,88,8);
        g.resolve(false);g.move(20,150);check(g.visualFraction()==0f);
        g=new TabSessionBinding.PullGesture(20,30,88,8);
        g.resolve(true);g.move(150,50);check(g.visualFraction()==0f);
        g.move(20,150);check(g.visualFraction()==0f);

    }
    private static void testChromeScroll(){
        TabSessionBinding.ChromeScroll chrome=new TabSessionBinding.ChromeScroll();
        // Programmatic scrolling or restoring a tab cannot hide the controls.
        check(!chrome.update(100,true,100)&&!chrome.hidden());
        chrome.begin(100,200);chrome.move(101,197,8);
        check(!chrome.update(112,true,110)&&!chrome.hidden());
        chrome.move(102,171,8);
        check(!chrome.update(130,true,125)&&!chrome.hidden());
        check(chrome.update(142,true,140)&&chrome.hidden());
        // Any viewport relayout after hiding may change scroll offset, but it
        // cannot reverse the user's current gesture and reveal the controls.
        check(!chrome.update(130,true,150)&&chrome.hidden());
        chrome.move(102,174,8);check(!chrome.update(125,true,155)&&chrome.hidden());
        chrome.move(103,191,8);
        check(!chrome.update(120,true,160)&&chrome.hidden());
        check(chrome.update(111,true,170)&&!chrome.hidden());
        // Fling continues the same scroll direction after the finger is lifted.
        chrome.begin(100,200);chrome.move(100,170,8);chrome.end(200);
        check(chrome.update(160,true,800)&&chrome.hidden());
        check(chrome.update(0,true,900)&&!chrome.hidden());
        chrome.reset(0);chrome.begin(100,200);chrome.move(100,150,8);chrome.end(1000);
        check(!chrome.update(100,true,2201)&&!chrome.hidden());
        // Horizontal swipe and multitouch cancellation do not affect chrome.
        chrome.begin(100,200);chrome.move(140,197,8);chrome.move(140,120,8);
        check(!chrome.update(140,true,2210)&&!chrome.hidden());
        chrome.begin(100,200);chrome.move(100,160,8);chrome.cancelGesture();
        check(!chrome.update(200,true,2220)&&!chrome.hidden());
        // New tabs, new documents, fullscreen, and keyboard focus restore bars.
        chrome.begin(100,200);chrome.move(100,160,8);
        check(chrome.update(250,true,2230)&&chrome.hidden());
        check(chrome.reset(70)&&!chrome.hidden());
        check(!chrome.update(300,true,2240)&&!chrome.hidden());
        chrome.begin(100,200);chrome.move(100,150,8);
        check(chrome.update(340,true,2250)&&chrome.hidden());
        check(chrome.update(350,false,2260)&&!chrome.hidden());
        check(!chrome.update(400,true,2270)&&!chrome.hidden());
        // Tiny reversals and zero-delta layout callbacks are ignored.
        chrome.begin(100,200);chrome.move(100,170,8);
        check(chrome.update(440,true,2280)&&chrome.hidden());
        chrome.move(100,174,8);check(!chrome.update(436,true,2290)&&chrome.hidden());
        check(!chrome.update(436,true,2291)&&chrome.hidden());
        check(chrome.update(0,true,2300)&&!chrome.hidden());
        // A renewed upward gesture at the page top can hide chrome again;
        // the top callback does not cancel the actual vertical gesture.
        chrome.begin(100,200);chrome.move(100,150,8);
        check(!chrome.update(0,true,2310));
        check(chrome.update(32,true,2320)&&chrome.hidden());
        check(chrome.reset(32)&&!chrome.hidden());
    }
    private static void testChromeMotion(){
        check(TabSessionBinding.ChromeMotion.visiblePixels(60,0f)==0);
        check(TabSessionBinding.ChromeMotion.visiblePixels(60,.5f)==30);
        check(TabSessionBinding.ChromeMotion.visiblePixels(60,1f)==60);
        check(TabSessionBinding.ChromeMotion.visiblePixels(60,-1f)==0);
        check(TabSessionBinding.ChromeMotion.visiblePixels(60,2f)==60);
        check(TabSessionBinding.ChromeMotion.visiblePixels(0,.5f)==0);
        check(TabSessionBinding.ChromeMotion.durationMs(0f,1f)==300);
        check(TabSessionBinding.ChromeMotion.durationMs(1f,0f)==340);
        check(TabSessionBinding.ChromeMotion.durationMs(.5f,1f)==150);
        check(TabSessionBinding.ChromeMotion.durationMs(.9f,1f)==110);
        // The dynamic compositor viewport stays stable, including the fully shown/hidden endpoints.
        for(int i=0;i<=100;i++){
            float f=i/100f;
            TabSessionBinding.ChromeMotion.Geometry g=TabSessionBinding.ChromeMotion.geometry(60,56,f,true);
            check(g.topMargin==0&&g.bottomMargin==0&&Math.abs(g.pageTranslation-60*f)<.001f);
            check(g.topVisible==Math.round(60*f)&&g.bottomVisible==Math.round(56*f));
            check(Math.abs(g.topTranslation+60*(1-f))<.001f);
            check(Math.abs(g.bottomTranslation-56*(1-f))<.001f);
            check(g.dynamicToolbarMax==116&&g.bottomClipping>=-116&&g.bottomClipping<=0);
            // Gecko reserves the maximum at zero clip. A fixed web footer's
            // screen edge includes the page translation and this baseline.
            check(Math.abs(g.pageTranslation-g.dynamicToolbarMax-g.bottomClipping+56*f)<=.501f);
        }
        TabSessionBinding.ChromeMotion.Geometry shown=TabSessionBinding.ChromeMotion.geometry(60,56,1f,true);
        check(shown.topMargin==0&&shown.bottomMargin==0&&shown.pageTranslation==60&&shown.bottomClipping==0);
        TabSessionBinding.ChromeMotion.Geometry hidden=TabSessionBinding.ChromeMotion.geometry(60,56,0f,true);
        check(hidden.topMargin==0&&hidden.bottomMargin==0&&hidden.pageTranslation==0&&hidden.bottomClipping==-116);
        check(shown.dynamicToolbarMax==hidden.dynamicToolbarMax);
        TabSessionBinding.ChromeMotion.Geometry staticShown=TabSessionBinding.ChromeMotion.geometry(60,56,1f,false);
        check(staticShown.topMargin==60&&staticShown.bottomMargin==56&&staticShown.pageTranslation==0);
        check(staticShown.dynamicToolbarMax==0&&staticShown.bottomClipping==0);
        TabSessionBinding.ChromeMotion.Geometry fullscreen=TabSessionBinding.ChromeMotion.geometry(60,56,0f,false);
        check(fullscreen.topMargin==0&&fullscreen.bottomMargin==0&&fullscreen.bottomClipping==0);
        TabSessionBinding.ChromeMotion.Geometry tablet=TabSessionBinding.ChromeMotion.geometry(72,0,.5f,true);
        check(tablet.topVisible==36&&tablet.bottomVisible==0&&tablet.pageTranslation==36);
        check(shown.topTranslation==0&&shown.bottomTranslation==0);
        check(hidden.topTranslation==-60&&hidden.bottomTranslation==56);
        check(tablet.bottomTranslation==0&&tablet.bottomClipping==-36&&tablet.dynamicToolbarMax==72);
        // Phone and tablet sizes at different pixel densities and reversed motion.
        for(int[] sizes:new int[][]{{60,60},{180,180},{50,0},{150,0},{113,121},{65,0},{0,59},{0,0}}){
            for(int i=100;i>=0;i--){
                float f=i/100f;
                TabSessionBinding.ChromeMotion.Geometry g=TabSessionBinding.ChromeMotion.geometry(sizes[0],sizes[1],f,true);
                check(g.topMargin==0&&g.bottomMargin==0&&g.dynamicToolbarMax==sizes[0]+sizes[1]);
                check(g.bottomClipping>=-g.dynamicToolbarMax&&g.bottomClipping<=0);
                check(Math.abs(g.pageTranslation-g.dynamicToolbarMax-g.bottomClipping+sizes[1]*f)<=.501f);
            }
        }
        // Native Gecko's allowed clipping interval includes -1; it must not be
        // mistaken for an unconfigured clip or clamped back to zero.
        check(TabSessionBinding.ChromeMotion.clampBottomClipping(116,7)==0);
        check(TabSessionBinding.ChromeMotion.clampBottomClipping(116,-1)==-1);
        check(TabSessionBinding.ChromeMotion.clampBottomClipping(116,-117)==-116);
        check(TabSessionBinding.ChromeMotion.clampBottomClipping(0,-7)==0);
        // Regression: near-rest movement exposes only one pixel, never a full bar.
        check(TabSessionBinding.ChromeMotion.geometry(60,56,115f/116f,true).bottomClipping==-1);
        // Subpixel motion must not stick at rounded-pixel boundaries.
        TabSessionBinding.ChromeMotion.Geometry a=TabSessionBinding.ChromeMotion.geometry(60,60,.501f,true);
        TabSessionBinding.ChromeMotion.Geometry b=TabSessionBinding.ChromeMotion.geometry(60,60,.502f,true);
        check(a.topVisible==b.topVisible&&a.bottomVisible==b.bottomVisible);
        check(a.topTranslation<b.topTranslation&&a.bottomTranslation>b.bottomTranslation);
        check(a.pageTranslation<b.pageTranslation);
    }
    private static void testChromeTapHold(){
        TabSessionBinding.ChromeTapHold hold=new TabSessionBinding.ChromeTapHold();
        check(!hold.held()&&!hold.defer());
        // Tap a bottom-fixed web control while the browser toolbar is sliding.
        hold.begin(200,950);
        check(hold.held()&&!hold.moved(203,949,8));
        check(hold.defer()&&hold.defer());
        check(hold.finish()&&!hold.held()&&!hold.defer());
        // A stationary tap with no pending target just resumes the paused animator.
        hold.begin(200,950);
        check(!hold.moved(200,950,8));
        check(!hold.finish()&&!hold.held());
        // Swiping in either direction or horizontally must release the hold
        // after touch slop, rather than waiting until the finger is lifted.
        for(float[] p:new float[][]{{200,941},{200,959},{209,950},{191,950}}){
            hold.begin(200,950);
            check(!hold.moved(200,942,8)&&hold.moved(p[0],p[1],8));
            check(!hold.finish()&&!hold.moved(p[0],p[1],8)&&!hold.defer());
        }
        // Cancel, window focus loss, and display replacement clear pending motion.
        hold.begin(200,950);check(hold.defer());check(hold.finish());
        check(!hold.finish()&&!hold.held()&&!hold.defer());
    }
    private static void testForegroundRecovery(){
        TabSessionBinding.ForegroundDisplay resume=new TabSessionBinding.ForegroundDisplay();
        // Initial launch and ordinary dialog focus changes do not recreate an active view.
        resume.resume();check(!resume.take(true,true,false));
        check(!resume.ready(true,false,false));check(!resume.take(true,true,false));
        resume.pause();check(!resume.take(true,true,false));
        resume.resume();
        // Resume and window focus can arrive in either order; an open overview delays recovery.
        check(!resume.take(false,true,false));check(!resume.take(true,false,false));check(!resume.take(true,true,true));
        check(resume.take(true,true,false));check(!resume.take(true,true,false));
        // A second pause (including quick switch away and return) requests another fresh display.
        resume.pause();resume.pause();resume.resume();check(resume.take(true,true,false));
        check(!resume.take(true,true,false));
        TabSessionBinding.EngineRecovery engine=new TabSessionBinding.EngineRecovery();
        check(!engine.begin(100,false)); // live sessions are never reopened
        engine.markLost();check(engine.lost());check(engine.begin(100,false));
        engine.opened();check(!engine.lost());check(!engine.begin(101,false));
        engine.markLost();check(!engine.begin(999,false)); // no rapid crash loop
        check(engine.begin(1000,true)); // explicit retry is allowed
        engine.opened();engine.markLost();check(!engine.begin(30999,false));
        check(engine.begin(31000,false));engine.opened();check(!engine.lost());
    }
    private static void testRestoreWatchdog(){
        TabSessionBinding.RestoreWatchdog w=new TabSessionBinding.RestoreWatchdog();
        check(w.arm()==0);
        w.begin(true);int a=w.arm();check(a!=0&&w.arm()==0);
        w.disarm();int b=w.arm();check(b!=a);
        check(w.timeout(a)==TabSessionBinding.RestoreWatchdog.Result.NONE);
        check(w.timeout(b)==TabSessionBinding.RestoreWatchdog.Result.FALLBACK);
        int c=w.arm();check(c!=0&&c!=b);
        check(w.timeout(b)==TabSessionBinding.RestoreWatchdog.Result.NONE);
        check(w.timeout(c)==TabSessionBinding.RestoreWatchdog.Result.FAILED);
        check(w.arm()==0);
        w.begin(false);int d=w.arm();
        check(w.timeout(d)==TabSessionBinding.RestoreWatchdog.Result.FAILED);
        w.begin(true);int e=w.arm();w.finish();
        check(w.timeout(e)==TabSessionBinding.RestoreWatchdog.Result.NONE&&w.arm()==0);
        w.begin(true);int f=w.arm();w.begin(false);int g=w.arm();
        check(w.timeout(f)==TabSessionBinding.RestoreWatchdog.Result.NONE);
        check(w.timeout(g)==TabSessionBinding.RestoreWatchdog.Result.FAILED);
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
}
