package app.kary.browser.gecko;

/** Website colors are decorative only: navigation, security state and private mode stay native. */
final class PhoneThemePolicy {
    private PhoneThemePolicy(){}
    static final int WHITE=0xffffffff, BLACK=0xff000000;
    static boolean enabled(int deviceSmallSideDp,boolean expanded,boolean privateMode){
        return deviceSmallSideDp>0&&deviceSmallSideDp<600&&!expanded&&!privateMode;
    }
    static Integer parse(String value){
        if(value==null||value.length()!=7||value.charAt(0)!='#')return null;
        for(int i=1;i<7;i++)if(Character.digit(value.charAt(i),16)<0||value.charAt(i)>127)return null;
        return 0xff000000|Integer.parseInt(value.substring(1),16);
    }
    static int blend(int from,int to,double weight){
        int result=0xff000000;
        for(int s=0;s<=16;s+=8)result|=(int)Math.round(((from>>>s)&255)*(1-weight)+((to>>>s)&255)*weight)<<s;
        return result;
    }
    private static double linear(int v){
        double n=v/255.0;return n<=0.04045?n/12.92:Math.pow((n+0.055)/1.055,2.4);
    }
    static double luminance(int c){
        return .2126*linear((c>>>16)&255)+.7152*linear((c>>>8)&255)+.0722*linear(c&255);
    }
    static double contrast(int a,int b){
        double x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);
    }
    static int foreground(int background){
        return contrast(BLACK,background)>=contrast(WHITE,background)?BLACK:WHITE;
    }
    // A distinct address pill with readable text even for middle-luminance colors.
    static int field(int top){return blend(top,luminance(top)>.80?BLACK:WHITE,.14);}
    static int accessible(int preferred,int background,double ratio){
        int fg=foreground(background);
        if(contrast(preferred,background)>=ratio)return preferred;
        for(int i=1;i<=10;i++){
            int candidate=blend(preferred,fg,i/10.0);
            if(contrast(candidate,background)>=ratio)return candidate;
        }
        return fg;
    }
}
