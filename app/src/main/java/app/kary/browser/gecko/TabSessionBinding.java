package app.kary.browser.gecko;

import java.util.function.Consumer;
import java.util.Collection;

/** Identity-based display handoff. Never navigates, reloads or closes a live tab. */
final class TabSessionBinding {
    private TabSessionBinding() {}
    // Late callbacks from a removed tab must not restore its data after a reset.
    static <T> boolean isLive(boolean closing,boolean resetting,Collection<T> tabs,T tab) {
        return !closing&&!resetting&&tab!=null&&tabs.contains(tab);
    }
    static boolean shouldResume(boolean deferred,String pendingUrl){return !deferred&&pendingUrl!=null;}
    static <S> boolean switchTo(S displayed,S target,Runnable release,Consumer<S> attach) {
        if(displayed==target)return false;
        if(displayed!=null)release.run();
        if(target!=null)attach.accept(target);
        return true;
    }
}
