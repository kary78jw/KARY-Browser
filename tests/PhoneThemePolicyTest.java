package app.kary.browser.gecko;

final class PhoneThemePolicyTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        check(PhoneThemePolicy.enabled(360,false,false),"phone");
        check(PhoneThemePolicy.enabled(432,false,false),"landscape phone");
        check(!PhoneThemePolicy.enabled(360,true,false),"expanded window");
        check(!PhoneThemePolicy.enabled(800,false,false),"tablet split-screen");
        check(!PhoneThemePolicy.enabled(600,false,false),"tablet boundary");
        check(!PhoneThemePolicy.enabled(360,false,true),"private stays native");
        check(!PhoneThemePolicy.enabled(0,false,false),"unknown device stays native");
        check(PhoneThemePolicy.parse("#234595")==0xff234595,"blue");
        check(PhoneThemePolicy.parse("#FF9900")==0xffff9900,"orange");
        for(String bad:new String[]{"","#ff0","#ff990080","red","#abcdefg","#12Q456"," #abcdef",null})
            check(PhoneThemePolicy.parse(bad)==null,"reject "+bad);
        check(PhoneThemePolicy.foreground(0xff234595)==PhoneThemePolicy.WHITE,"blue status text");
        check(PhoneThemePolicy.foreground(0xffff9900)==PhoneThemePolicy.BLACK,"orange status text");
        for(int r=0;r<=255;r+=5)for(int g=0;g<=255;g+=5)for(int b=0;b<=255;b+=5){
            int top=0xff000000|(r<<16)|(g<<8)|b,field=PhoneThemePolicy.field(top);
            check(PhoneThemePolicy.contrast(PhoneThemePolicy.foreground(top),top)>=4.5,"status contrast");
            check(PhoneThemePolicy.contrast(PhoneThemePolicy.foreground(field),field)>=4.5,"address contrast");
            check(PhoneThemePolicy.contrast(PhoneThemePolicy.accessible(0xffa35b25,field,4.5),field)>=4.5,"security contrast");
        }
        System.out.println("PhoneThemePolicyTest passed");
    }
}
