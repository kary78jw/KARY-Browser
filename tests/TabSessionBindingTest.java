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
        testPullGestures();
        System.out.println("Tab session binding and pull-refresh checks passed");
    }
    private static void testPullGestures(){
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
    static void check(boolean b){if(!b)throw new AssertionError();}
}
