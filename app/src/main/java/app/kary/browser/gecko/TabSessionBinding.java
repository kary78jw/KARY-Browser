package app.kary.browser.gecko;

import java.util.function.Consumer;
import java.util.Collection;
import java.util.List;

/** Identity-based display handoff. Never navigates, reloads or closes a live tab. */
final class TabSessionBinding {
    private TabSessionBinding() {}
    // Late callbacks from a removed tab must not restore its data after a reset.
    static <T> boolean isLive(boolean closing,boolean resetting,Collection<T> tabs,T tab) {
        return !closing&&!resetting&&tab!=null&&tabs.contains(tab);
    }
    static boolean shouldResume(boolean deferred,String pendingUrl){return !deferred&&pendingUrl!=null;}
    // The drop target's pre-move index is the final position, in either direction.
    static <T> boolean moveTo(List<T> tabs,T source,T target){
        if(source==null||target==null)return false;
        int from=tabs.indexOf(source),to=tabs.indexOf(target);
        if(from<0||to<0||from==to)return false;
        tabs.add(to,tabs.remove(from));return true;
    }
    // Close a linked tab in favor of its original live opener, regardless of
    // tab-strip reordering. Independent tabs retain the existing adjacent rule.
    static <T> T closeTarget(List<T> tabs,T closing,T opener){
        int i=tabs.indexOf(closing);
        if(i<0||tabs.size()<2)return null;
        if(opener!=null&&opener!=closing&&tabs.contains(opener))return opener;
        return tabs.get(i+1<tabs.size()?i+1:i-1);
    }
    enum BackAction { HISTORY, OPENER, DEFAULT }
    // Native history always wins over closing a child tab. The only exception
    // is a fresh linked window's synthetic leading about:blank entry: there
    // is no real previous page in that window, so return to its live opener.
    static BackAction backAction(boolean canGoBack,boolean hasOpener,List<String> entries,int current){
        if(canGoBack){
            if(!hasOpener||entries==null||current<=0||current>=entries.size())return BackAction.HISTORY;
            for(int i=0;i<current;i++)if(!"about:blank".equalsIgnoreCase(entries.get(i)))return BackAction.HISTORY;
        }
        return hasOpener?BackAction.OPENER:BackAction.DEFAULT;
    }
    // Use the exact captured history entry, never an unrelated neighboring URL.
    static int previousHistoryIndex(List<String> entries,int current,int preferred,String source){
        if(source==null||source.isEmpty()||current<=0||current>=entries.size())return -1;
        if(preferred>=0&&preferred<current&&source.equals(entries.get(preferred)))return preferred;
        for(int i=current-1;i>=0;i--)if(source.equals(entries.get(i)))return i;
        return -1;
    }
    // Uniform black/transparent frames may be a lost surface. Never treat a dark
    // page as a failure solely because of its color when no good prior image exists.
    static boolean nearlyBlack(int[] pixels){
        if(pixels==null||pixels.length==0)return false;
        int dark=0;
        for(int px:pixels)if((px>>>24)<8||(((px>>16)&255)<12&&((px>>8)&255)<12&&(px&255)<12))dark++;
        return (long)dark*100>=98L*pixels.length;
    }
    static boolean suspectDisplay(boolean captureFailed,boolean black,boolean priorContent){
        return captureFailed||(black&&priorContent);
    }
    // A downward single-finger gesture, authorized by Gecko's scroll hit-test.
    static final class PullGesture {
        private final float x,y,threshold,slop;
        private float dx,dy;
        private boolean cancelled,allowed;
        boolean decided,released;
        PullGesture(float x,float y,float threshold,float slop){
            this.x=x;this.y=y;this.threshold=threshold;this.slop=slop;
        }
        void move(float x,float y){
            dx=x-this.x;dy=y-this.y;
            if(dy< -slop||(Math.abs(dx)>slop&&Math.abs(dx)>Math.max(0,dy)*.75f))cancelled=true;
        }
        // Scroll direction flags describe browser-handled input. For unhandled
        // input only the explicit vertical overscroll permission is meaningful.
        // Website-handled and Gecko-internally-consumed input never reloads.
        static boolean allowsOverscrollTop(boolean browserHandled,boolean unhandled,
                                           boolean canScrollTop,boolean verticalOverscroll){
            return (browserHandled||unhandled)&&verticalOverscroll
                &&(!browserHandled||!canScrollTop);
        }
        void resolve(boolean allow){decided=true;allowed=allow;}
        void release(){released=true;}
        float visualFraction(){
            if(!decided||!allowed||cancelled||dy<=slop||Math.abs(dx)>dy*.75f)return 0f;
            return Math.min(1f,dy/threshold);
        }
        boolean ready(){return released&&decided&&allowed&&!cancelled&&dy>=threshold&&Math.abs(dx)<=dy*.75f;}
    }
    // Scroll chrome follows actual root-page scroll only during a vertical touch
    // gesture (or its short inertial continuation). Viewport relayout, navigation,
    // horizontal drags and zoom must not accidentally hide or reveal the bars.
    static final class ChromeScroll {
        private static final int HIDE_DISTANCE=28, SHOW_DISTANCE=14;
        private static final long FLING_WINDOW_MS=1200;
        private boolean hidden,tracking,vertical;
        private int lastY,direction,distance;
        private float startX,startY,lastTouchY,reversal;
        private long flingUntil;
        boolean hidden(){return hidden;}
        boolean reset(int y){
            boolean changed=hidden;hidden=false;lastY=Math.max(0,y);cancelGesture();return changed;
        }
        void cancelGesture(){
            tracking=false;vertical=false;direction=0;distance=0;reversal=0;flingUntil=0;
        }
        void begin(float x,float y){
            cancelGesture();tracking=true;startX=x;startY=y;lastTouchY=y;
        }
        void move(float x,float y,float slop){
            if(!tracking)return;
            float dy=y-lastTouchY;lastTouchY=y;
            if(!vertical){
                float ax=Math.abs(x-startX),ay=Math.abs(y-startY);
                if(ax>slop&&ax>ay){cancelGesture();return;}
                if(ay<=slop||ay<=ax)return;
                vertical=true;direction=y<startY?1:-1;return;
            }
            if(dy==0)return;
            int next=dy<0?1:-1;
            if(next==direction){reversal=0;return;}
            reversal+=Math.abs(dy);
            if(reversal>=slop){direction=next;distance=0;reversal=0;}
        }
        void end(long now){
            if(!tracking)return;
            tracking=false;flingUntil=now+FLING_WINDOW_MS;
        }
        // y is Gecko's root page offset, not the touch point or view height.
        boolean update(int y,boolean eligible,long now){
            if(!eligible)return reset(y);
            int next=Math.max(0,y),delta=next-lastY;lastY=next;
            if(next==0){boolean changed=hidden;hidden=false;distance=0;return changed;}
            if(delta==0)return false;
            if(direction==0||(!tracking&&now>flingUntil)||Integer.signum(delta)!=direction){
                distance=0;return false;
            }
            if(hidden==(direction>0))return false;
            int threshold=hidden?SHOW_DISTANCE:HIDE_DISTANCE;
            distance=(int)Math.min(threshold,(long)distance+Math.abs((long)delta));
            if(distance<threshold)return false;
            hidden=direction>0;distance=0;return true;
        }
    }
    // A possible click must not have its surface moved underneath it by toolbar
    // animation. As soon as the finger really moves, normal scroll motion resumes.
    // Use raw screen coordinates, not coordinates inside the moving GeckoView.
    static final class ChromeTapHold {
        private boolean held,deferred;
        private float x,y;
        void begin(float x,float y){this.x=x;this.y=y;held=true;}
        boolean held(){return held;}
        boolean moved(float x,float y,float slop){
            return held&&(Math.abs(x-this.x)>slop||Math.abs(y-this.y)>slop);
        }
        boolean defer(){
            if(!held)return false;
            deferred=true;return true;
        }
        boolean finish(){
            boolean pending=deferred;held=false;deferred=false;return pending;
        }
    }
    // Motion and geometry are independent of the Gecko session lifecycle.
    static final class ChromeMotion {
        static float clamp(float fraction){return Math.max(0f,Math.min(1f,fraction));}
        static int visiblePixels(int naturalPixels,float fraction){
            return Math.round(Math.max(0,naturalPixels)*clamp(fraction));
        }
        // Gecko's zero clip already accounts for the maximum toolbar height.
        // Hidden toolbar pixels are expressed as a non-positive displacement.
        static int clampBottomClipping(int max,int clip){
            return Math.max(-Math.max(0,max),Math.min(0,clip));
        }
        static final class Geometry {
            final int topVisible,bottomVisible,topMargin,bottomMargin,dynamicToolbarMax,bottomClipping;
            final float topTranslation,bottomTranslation,pageTranslation;
            Geometry(int top,int bottom,float fraction,boolean dynamicViewport){
                float f=clamp(fraction);
                top=Math.max(0,top);bottom=Math.max(0,bottom);
                float topShown=top*f,bottomShown=bottom*f;
                topVisible=Math.round(topShown);bottomVisible=Math.round(bottomShown);
                // Dynamic web pages stay full-height even when both toolbars have settled.
                // Native panels and keyboard/fullscreen flows keep their measured bounds.
                topMargin=dynamicViewport?0:topVisible;bottomMargin=dynamicViewport?0:bottomVisible;
                topTranslation=topShown-top;bottomTranslation=bottom-bottomShown;pageTranslation=dynamicViewport?topShown:0f;
                dynamicToolbarMax=dynamicViewport?top+bottom:0;
                // Gecko already reserves dynamicToolbarMax at zero clipping.
                // Reveal only the hidden pixels; positive clipping would double-count
                // the visible bars and lift fixed web footers into the page.
                bottomClipping=dynamicViewport?clampBottomClipping(dynamicToolbarMax,
                    Math.round(topShown+bottomShown)-dynamicToolbarMax):0;
            }
        }
        static Geometry geometry(int top,int bottom,float fraction,boolean dynamicViewport){
            return new Geometry(top,bottom,fraction,dynamicViewport);
        }
        static long durationMs(float from,float to){
            return Math.max(110L,Math.round((to<from?340f:300f)*Math.abs(clamp(to)-clamp(from))));
        }
    }
    // A real Activity pause/resume (not a dialog focus change) requests exactly
    // one fresh display. Wait until both the Activity and its window are ready.
    static final class ForegroundDisplay {
        private boolean resumed,pending;
        void resume(){resumed=true;}
        void pause(){if(resumed)pending=true;resumed=false;}
        boolean ready(boolean foreground,boolean focused,boolean overview){
            return resumed&&foreground&&focused&&!overview;
        }
        boolean take(boolean foreground,boolean focused,boolean overview){
            if(!pending||!ready(foreground,focused,overview))return false;
            pending=false;return true;
        }
    }
    // Gecko closes the content session before onKill/onCrash. Reopen only
    // a lost session, with one automatic attempt per 30s; never spin on a crash.
    static final class EngineRecovery {
        private boolean lost,attempted;
        private long attemptedAt;
        boolean lost(){return lost;}
        void markLost(){lost=true;}
        boolean begin(long now,boolean manual){
            if(!lost||(!manual&&attempted&&now-attemptedAt<30000L))return false;
            attempted=true;attemptedAt=now;return true;
        }
        void opened(){lost=false;}
    }
    // A single fallback applies only while a reopened engine has not navigated.
    // Tickets invalidate stale callbacks on backgrounding, switching, or navigation.
    static final class RestoreWatchdog {
        enum Result { NONE, FALLBACK, FAILED }
        private boolean waiting,fromState,armed;
        private int generation;
        void begin(boolean fromState){finish();waiting=true;this.fromState=fromState;}
        int arm(){if(!waiting||armed)return 0;armed=true;return ++generation;}
        void disarm(){armed=false;generation++;}
        void finish(){waiting=false;disarm();}
        Result timeout(int ticket){
            if(!waiting||!armed||ticket!=generation)return Result.NONE;
            disarm();
            if(fromState){fromState=false;return Result.FALLBACK;}
            finish();return Result.FAILED;
        }
    }
    // Native display surfaces are never recycled across session boundaries.
    // A forced rebind also replaces the surface for an already-selected tab.
    static <S> boolean switchDisplay(S displayed,S target,boolean force,Runnable discard,Consumer<S> install) {
        if(!force&&displayed==target)return false;
        discard.run();
        install.accept(target);
        return true;
    }
}
