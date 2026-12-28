package app.kary.browser.gecko;

final class ChzzkFilterPolicyTest {
    public static void main(String[] args){
        check(ChzzkFilterPolicy.target(true,true,false,true));
        check(ChzzkFilterPolicy.target(true,false,true,true));
        check(!ChzzkFilterPolicy.target(false,true,true,true));
        check(!ChzzkFilterPolicy.target(false,false,true,true));
        check(!ChzzkFilterPolicy.target(true,false,false,true));
        check(!ChzzkFilterPolicy.target(true,false,true,false));
        check(ChzzkFilterPolicy.canToggle(false,true,false));
        check(!ChzzkFilterPolicy.canToggle(false,false,false));
        check(!ChzzkFilterPolicy.canToggle(true,true,true));
        check(ChzzkFilterPolicy.canToggle(false,false,true));
        check(ChzzkFilterPolicy.isChzzkPage("https://chzzk.naver.com/live/channel"));
        check(ChzzkFilterPolicy.isChzzkPage("https://m.chzzk.naver.com/"));
        check(!ChzzkFilterPolicy.isChzzkPage("https://www.naver.com/"));
        check(!ChzzkFilterPolicy.isChzzkPage("https://chzzk.naver.com.example.com/"));
        check(!ChzzkFilterPolicy.isChzzkPage("https://notchzzk.naver.com/"));
        check(!ChzzkFilterPolicy.isChzzkPage("about:blank"));
        System.out.println("CHZZK extension policy: 16 checks passed");
    }
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
}
