package app.kary.browser.gecko;

final class ResponsiveLayoutTest {
    private static int checks;
    public static void main(String[] args){
        ResponsiveLayout phone=new ResponsiveLayout(393,780);
        check(!phone.expanded&&phone.tabColumns==2&&phone.tabCardHeight==225);
        check(phone.topBarHeight==58&&phone.bottomBarHeight==60&&phone.addressWidth==-1&&phone.navWidth==-1);
        check(phone.homeColumns==4&&phone.dialogWidth==-1&&phone.menuWidth==236);
        ResponsiveLayout landscape=new ResponsiveLayout(780,360);
        check(!landscape.expanded&&landscape.tabColumns==3);
        check(landscape.dialogBodyHeight<=210);
        ResponsiveLayout narrow=new ResponsiveLayout(260,700);
        check(narrow.tabColumns==1&&narrow.homeColumns==3);
        ResponsiveLayout smallTablet=new ResponsiveLayout(600,920);
        check(smallTablet.expanded&&smallTablet.tabColumns==3&&smallTablet.homeColumns==5);
        check(smallTablet.addressWidth==340&&smallTablet.navWidth==240);
        check(smallTablet.dialogWidth==552&&smallTablet.readableWidth(840)==568);
        ResponsiveLayout tablet=new ResponsiveLayout(800,1200);
        check(tablet.expanded&&tablet.tabColumns==3&&tablet.homeColumns==6);
        check(tablet.tabCardHeight>=200&&tablet.tabCardHeight<=320);
        ResponsiveLayout wide=new ResponsiveLayout(1200,800);
        check(wide.expanded&&wide.tabColumns==5&&wide.tabCardHeight>=200&&wide.tabCardHeight<=320);
        check(wide.addressWidth==940&&wide.navWidth==240&&wide.homeWidth==840&&wide.dialogWidth==620);
        check(wide.readableWidth(840)==840);
        check(new ResponsiveLayout(900,600).tabColumns==4);
        check(new ResponsiveLayout(2000,1100).tabGridWidth==1440);
        check(new ResponsiveLayout(599,1000).tabColumns==2);
        check(new ResponsiveLayout(600,480).expanded);
        check(!new ResponsiveLayout(600,479).expanded);
        check(new ResponsiveLayout(1200,800).sameWindow(wide));
        check(!new ResponsiveLayout(800,1200).sameWindow(wide));
        check(!tablet.sameGrid(wide));
        check(new ResponsiveLayout(393,760).sameGrid(phone));
        check(new ResponsiveLayout(1,1).menuWidth>=1);
        for(int w:new int[]{240,320,393,600,800,900,1200,1800})for(int h:new int[]{320,480,720,1100}){
            ResponsiveLayout l=new ResponsiveLayout(w,h);
            check(l.tabColumns>=1&&l.tabColumns<=5);
            int grid=l.tabGridWidth==-1?w:l.tabGridWidth;
            check(grid-2*l.tabGridPadding-2*l.tabMargin*l.tabColumns>0);
            check(l.addressWidth==-1||l.addressWidth<w);
            check(l.navWidth==-1||l.navWidth<w);
            check(l.dialogWidth==-1||l.dialogWidth<w);
        }
        for(int n=1;n<=12;n++){
            check(phone.stripTabWidth(n)==0);
            check(landscape.stripTabWidth(n)==0);
            check(smallTablet.stripTabWidth(n)>=144&&smallTablet.stripTabWidth(n)<=248);
            check(wide.stripTabWidth(n)>=144&&wide.stripTabWidth(n)<=248);
        }
        check(smallTablet.stripTabWidth(1)==248);
        check(smallTablet.stripTabWidth(12)==144);
        check(wide.stripTabWidth(4)==248);
        check(phone.tabStripHeight==0&&phone.bottomBarHeight==60&&phone.menuAnchorOffset==62);
        check(landscape.tabStripHeight==0&&landscape.bottomBarHeight==60);
        check(smallTablet.tabStripHeight==48&&smallTablet.bottomBarHeight==0&&smallTablet.toolbarControlWidth==48);
        check(wide.menuAnchorOffset==108&&wide.topBarHeight==58);
        for(int w:new int[]{600,640,768,900,1200,1800}){
            ResponsiveLayout l=new ResponsiveLayout(w,720);
            check(l.addressWidth+5*l.toolbarControlWidth+2*l.toolbarPadding==w);
            check(l.addressWidth>=340&&l.bottomBarHeight==0);
        }
        System.out.println("Responsive layout: "+checks+" checks passed");
    }
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
}
