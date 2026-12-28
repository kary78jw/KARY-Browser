package app.kary.browser.gecko;

import java.util.function.Consumer;

/** Identity-based display handoff. Never navigates, reloads or closes a live tab. */
final class TabSessionBinding {
    private TabSessionBinding() {}
    static <S> boolean switchTo(S displayed,S target,Runnable release,Consumer<S> attach) {
        if(displayed==target)return false;
        if(displayed!=null)release.run();
        if(target!=null)attach.accept(target);
        return true;
    }
}
