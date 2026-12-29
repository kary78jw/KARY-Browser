package app.kary.browser.gecko;

/** Width/height in dp of the current window, not the physical device class. */
final class ResponsiveLayout {
    final int width,height;
    final boolean expanded;
    final int topBarHeight,bottomBarHeight,addressWidth,navWidth;
    final int tabStripHeight,toolbarPadding,toolbarVerticalPadding,addressFieldInset,toolbarControlWidth,addressControlWidth,menuAnchorOffset;
    final int tabColumns,tabGridWidth,tabGridPadding,tabMargin,tabCardHeight;
    final int homeWidth,homeColumns,homeTopPadding;
    final int dialogWidth,dialogBodyHeight,menuWidth,menuRowHeight;
    final int savedPanelWidth,savedPanelTop,savedPanelHeight,savedPanelInset;

    ResponsiveLayout(int widthDp,int heightDp){
        width=Math.max(1,widthDp);height=Math.max(1,heightDp);
        // Short landscape phones keep their compact chrome; large resizable windows expand.
        expanded=width>=600&&height>=480;
        topBarHeight=expanded?48:58;
        bottomBarHeight=expanded?0:60;
        tabStripHeight=expanded?40:0;
        toolbarPadding=expanded?10:8;
        // Keep expanded navigation touch targets 48dp tall while visually insetting the address field.
        toolbarVerticalPadding=expanded?0:7;
        addressFieldInset=expanded?3:0;
        toolbarControlWidth=expanded?48:0;
        // Bookmark and connection status are the only two fixed-width address actions.
        addressControlWidth=expanded?48:42;
        navWidth=expanded?5*toolbarControlWidth:-1;
        addressWidth=expanded?width-2*toolbarPadding-navWidth:-1;
        menuAnchorOffset=expanded?tabStripHeight+topBarHeight+2:bottomBarHeight+2;

        tabGridWidth=expanded?Math.min(1440,width):-1;
        tabGridPadding=expanded?20:10;
        tabMargin=expanded?8:5;
        if(expanded)tabColumns=width>=1200?5:width>=870?4:3;
        else tabColumns=width<300?1:width>height&&width>=480?3:2;
        int gridWidth=expanded?tabGridWidth:width;
        int cardWidth=Math.max(1,(gridWidth-2*tabGridPadding)/tabColumns-2*tabMargin);
        tabCardHeight=expanded?clamp(Math.round(cardWidth*(width>height?.82f:1.12f))+46,200,320):225;

        homeWidth=expanded?Math.min(840,width-32):-1;
        homeColumns=expanded?(homeWidth>=720?6:5):width<300?3:4;
        homeTopPadding=expanded?(width>height?48:96):76;

        dialogWidth=expanded?Math.min(620,width-48):-1;
        // Wrap content up to the full available window, reserving only actual chrome.
        dialogBodyHeight=Math.max(0,height-76);
        menuWidth=expanded?Math.min(292,width-24):Math.min(236,Math.max(1,width-16));
        menuRowHeight=expanded?56:52;
        // Saved pages are a compact right-hand panel only on expanded app windows.
        // Leave the live web page visible and avoid overriding compact phone layout.
        savedPanelInset=expanded?12:0;
        savedPanelWidth=expanded?clamp(Math.round(width*.31f),320,420):-1;
        savedPanelTop=expanded?menuAnchorOffset:0;
        savedPanelHeight=expanded?Math.max(1,height-savedPanelTop-24):-1;
    }
    int sheetBodyHeight(boolean footer){
        return Math.max(0,dialogBodyHeight-(footer?54:0));
    }
    int fittingMenuRowHeight(int available,int rows){
        return clamp((available-16)/Math.max(1,rows),44,menuRowHeight);
    }
    // Fixed plus button and padding stay visible; overflow scrolls horizontally.
    int stripTabWidth(int count){
        return expanded?clamp((width-72)/Math.max(1,count)-6,144,248):0;
    }
    // Measured pixels, after layout. Move only as far as the hidden edge requires.
    static int selectedTabScrollX(int x,int viewport,int left,int right){
        if(viewport<=0)return x;
        if(left<x)return left;
        return Math.max(x,right-viewport);
    }
    int readableWidth(int cap){
        return expanded?Math.min(cap,width-32):-1;
    }
    boolean sameWindow(ResponsiveLayout other){
        return other!=null&&width==other.width&&height==other.height;
    }
    boolean sameGrid(ResponsiveLayout other){
        return other!=null&&expanded==other.expanded&&tabColumns==other.tabColumns
            &&tabGridWidth==other.tabGridWidth&&tabCardHeight==other.tabCardHeight;
    }
    private static int clamp(int value,int lo,int hi){return Math.max(lo,Math.min(hi,value));}
}
