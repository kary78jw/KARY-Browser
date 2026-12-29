package app.kary.browser.gecko;

final class ResponsiveLayoutTest {
    private static int checks;
    public static void main(String[] args){
        ResponsiveLayout phone=new ResponsiveLayout(393,780);
        check(!phone.expanded&&phone.tabColumns==2&&phone.tabCardHeight==225);
        check(phone.topBarHeight==58&&phone.bottomBarHeight==60&&phone.addressWidth==-1&&phone.navWidth==-1);
        check(phone.addressControlWidth==42);
        check(phone.homeColumns==4&&phone.dialogWidth==-1&&phone.menuWidth==236);
        ResponsiveLayout landscape=new ResponsiveLayout(780,360);
        check(!landscape.expanded&&landscape.tabColumns==3);
        check(landscape.dialogBodyHeight==284&&landscape.sheetBodyHeight(true)==230);
        check(phone.sheetBodyHeight(false)==704&&phone.sheetBodyHeight(true)==650);
        check(phone.fittingMenuRowHeight(432,8)==52);
        check(phone.fittingMenuRowHeight(400,8)==48);
        check(phone.fittingMenuRowHeight(180,8)==44);
        for(int h:new int[]{100,200,320,480,780,1200}){
            ResponsiveLayout l=new ResponsiveLayout(393,h);
            check(l.sheetBodyHeight(false)>=0&&l.sheetBodyHeight(false)<=h);
            check(l.sheetBodyHeight(true)>=0&&l.sheetBodyHeight(true)<=l.sheetBodyHeight(false));
        }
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
        check(smallTablet.tabStripHeight==40&&smallTablet.bottomBarHeight==0&&smallTablet.toolbarControlWidth==48);
        check(wide.menuAnchorOffset==90&&wide.topBarHeight==48);
        for(int w:new int[]{600,640,768,900,1200,1800}){
            ResponsiveLayout l=new ResponsiveLayout(w,720);
            check(l.addressWidth+5*l.toolbarControlWidth+2*l.toolbarPadding==w);
            check(l.addressWidth>=340&&l.bottomBarHeight==0);
            check(l.addressControlWidth==48&&l.addressWidth-2*l.addressControlWidth>=244);
            check(l.tabStripHeight==40&&l.topBarHeight==48&&l.menuAnchorOffset==90);
            check(l.topBarHeight-2*l.toolbarVerticalPadding==48&&l.addressFieldInset==3);
        }
        check(!phone.expanded&&phone.toolbarVerticalPadding==7&&phone.addressFieldInset==0);
        check(!landscape.expanded&&landscape.topBarHeight==58&&landscape.toolbarVerticalPadding==7);
        checkSavedPanel();
        checkTabResize();
        System.out.println("Responsive layout: "+checks+" checks passed");
    }
    private static void checkSavedPanel(){
        for(int w:new int[]{260,393,599,600,800,900,1200,1600})
            for(int h:new int[]{320,479,480,600,800,1200}){
                ResponsiveLayout l=new ResponsiveLayout(w,h);
                if(l.expanded){
                    check(l.savedPanelWidth>=320&&l.savedPanelWidth<=420);
                    check(l.savedPanelWidth+l.savedPanelInset<w);
                    check(l.savedPanelTop==l.menuAnchorOffset&&l.savedPanelTop==90);
                    check(l.tabStripHeight==40&&l.topBarHeight==48&&l.toolbarVerticalPadding==0);
                    check(l.savedPanelHeight>0&&l.savedPanelHeight+l.savedPanelTop+l.savedPanelInset<=h);
                }else{
                    check(l.savedPanelWidth==-1&&l.savedPanelHeight==-1);
                    check(l.savedPanelTop==0&&l.savedPanelInset==0);
                    check(l.tabStripHeight==0&&l.topBarHeight==58&&l.toolbarVerticalPadding==7);
                }
            }
        ResponsiveLayout landscape=new ResponsiveLayout(1200,800);
        check(landscape.savedPanelWidth==372&&landscape.savedPanelHeight==686);
        ResponsiveLayout portrait=new ResponsiveLayout(800,1200);
        check(portrait.savedPanelWidth==320&&portrait.savedPanelHeight==1086);
        check(new ResponsiveLayout(599,800).savedPanelWidth==-1);
    }
    private static void checkTabResize(){
        ResponsiveLayout landscape=new ResponsiveLayout(1280,800);
        ResponsiveLayout portrait=new ResponsiveLayout(800,1280);
        check(!portrait.sameWindow(landscape));
        check(landscape.stripTabWidth(12)==portrait.stripTabWidth(12));
        check(ResponsiveLayout.selectedTabScrollX(0,1210,1050,1194)==0);
        check(ResponsiveLayout.selectedTabScrollX(0,730,1050,1194)==464);
        check(ResponsiveLayout.selectedTabScrollX(464,530,1050,1194)==664);
        check(ResponsiveLayout.selectedTabScrollX(664,730,1050,1194)==664);
        check(ResponsiveLayout.selectedTabScrollX(664,730,150,294)==150);
        check(ResponsiveLayout.selectedTabScrollX(100,0,1050,1194)==100);
        for(int count=1;count<=12;count++)for(int selected=0;selected<count;selected++){
            int x=0;
            for(int width:new int[]{1280,800,640,600,599,600,850,1280}){
                ResponsiveLayout l=new ResponsiveLayout(width,800);
                if(!l.expanded){check(l.stripTabWidth(count)==0);continue;}
                int tab=l.stripTabWidth(count),viewport=width-70;
                int left=selected*(tab+6),right=left+tab;
                int max=Math.max(0,count*(tab+6)-viewport);
                x=ResponsiveLayout.selectedTabScrollX(Math.min(x,max),viewport,left,right);
                check(x>=0&&x<=max&&left>=x&&right<=x+viewport);
            }
        }
    }
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("check "+checks);}
}
