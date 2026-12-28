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
    static <S> boolean switchTo(S displayed,S target,Runnable release,Consumer<S> attach) {
        if(displayed==target)return false;
        if(displayed!=null)release.run();
        if(target!=null)attach.accept(target);
        return true;
    }
}
