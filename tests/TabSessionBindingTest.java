package app.kary.browser.gecko;
import java.util.*;
public class TabSessionBindingTest {
    public static void main(String[] args){
        Object a=new Object(),b=new Object();List<String> calls=new ArrayList<>();
        Runnable release=()->calls.add("release");
        java.util.function.Consumer<Object> attach=x->calls.add(x==a?"A":"B");
        check(!TabSessionBinding.switchTo(a,a,release,attach)&&calls.isEmpty());
        check(TabSessionBinding.switchTo(a,b,release,attach)&&calls.equals(Arrays.asList("release","B")));
        calls.clear();check(TabSessionBinding.switchTo(b,a,release,attach)&&calls.equals(Arrays.asList("release","A")));
        calls.clear();check(TabSessionBinding.switchTo(a,null,release,attach)&&calls.equals(Arrays.asList("release")));
        calls.clear();check(!TabSessionBinding.switchTo(null,null,release,attach)&&calls.isEmpty());
        check(TabSessionBinding.switchTo(null,a,release,attach)&&calls.equals(Arrays.asList("A")));
        System.out.println("Tab session binding: 6 checks passed");
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
}
