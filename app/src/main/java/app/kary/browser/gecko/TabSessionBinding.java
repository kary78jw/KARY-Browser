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
        void resolve(boolean allow){decided=true;allowed=allow;}
        void release(){released=true;}
        float visualFraction(){
            if(!decided||!allowed||cancelled||dy<=slop||Math.abs(dx)>dy*.75f)return 0f;
            return Math.min(1f,dy/threshold);
        }
        boolean ready(){return released&&decided&&allowed&&!cancelled&&dy>=threshold&&Math.abs(dx)<=dy*.75f;}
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
