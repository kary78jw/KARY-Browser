package app.kary.browser.gecko;

import android.content.ClipData;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.HorizontalScrollView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/** Native tablet-only tab strip. The adapter owns tabs, sessions and navigation. */
final class TabletTabStrip<T> extends LinearLayout {
    interface Adapter<T> {
        String title(T tab);
        Bitmap icon(T tab);
        void select(T tab);
        void close(T tab);
        void add();
        void move(T from,T to);
    }

    private static final int INK=0xff3a3a3a,MUTED=0xff686868,PANEL=0xfff3f8f7,
        MINT=0xff65ddc5,SELECTED=0xffe2f8f1,OUTLINE=0xff279e87;
    private final Adapter<T> adapter;
    private final HorizontalScrollView scroller;
    private final LinearLayout strip;
    private final TextView plus;
    private final ArrayList<T> order=new ArrayList<>();
    private final IdentityHashMap<T,Chip> chips=new IdentityHashMap<>();
    private T selected,dragged,dropTarget;
    private Object dragToken;
    private float dragX;
    private int chipWidth=-1;
    private ResponsiveLayout lastLayout;
    private long scrollRevision;
    private final Runnable dragTick=this::scrollDrag;

    private final class Chip {
        final LinearLayout container;
        final TextView badge,label,close;
        final View divider;
        final ImageView favicon;
        Bitmap shownIcon;
        Chip(T tab){
            container=new LinearLayout(getContext());container.setGravity(Gravity.CENTER_VERTICAL);
            badge=text("",11,0xff39796f);badge.setTypeface(null,Typeface.BOLD);
            badge.setBackground(background(0xffe0efeb,6,0));
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout iconSlot=new FrameLayout(getContext());
            iconSlot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            iconSlot.addView(badge,new FrameLayout.LayoutParams(-1,-1));
            favicon=new ImageView(getContext());favicon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            favicon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);favicon.setVisibility(GONE);
            iconSlot.addView(favicon,new FrameLayout.LayoutParams(-1,-1));
            LayoutParams bp=new LayoutParams(dp(20),dp(20));bp.leftMargin=dp(8);bp.rightMargin=dp(7);
            container.addView(iconSlot,bp);
            label=text("",13,INK);label.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            label.setPadding(0,0,dp(3),0);label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);label.setFocusable(true);
            container.addView(label,new LayoutParams(0,-1,1));
            close=text("×",19,MUTED);close.setFocusable(true);
            container.addView(close,new LayoutParams(dp(44),-1));
            divider=new View(getContext());divider.setBackgroundColor(0xffd5e2df);
            divider.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            container.addView(divider,new LayoutParams(dp(1),dp(20)));
            label.setOnClickListener(v->adapter.select(tab));container.setOnClickListener(v->adapter.select(tab));
            close.setOnClickListener(v->adapter.close(tab));
            label.setOnLongClickListener(v->startDrag(tab,container));
            container.setOnLongClickListener(v->startDrag(tab,container));
        }
    }

    TabletTabStrip(Context context,Adapter<T> adapter){
        super(context);this.adapter=adapter;
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);setBackgroundColor(PANEL);
        setPadding(dp(10),dp(2),dp(10),dp(2));setVisibility(GONE);
        scroller=new HorizontalScrollView(context);scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFillViewport(false);scroller.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        addView(scroller,new LayoutParams(0,-1,1));
        strip=new LinearLayout(context);strip.setGravity(Gravity.CENTER_VERTICAL);
        scroller.addView(strip,new HorizontalScrollView.LayoutParams(-2,-1));
        scroller.setOnDragListener(this::onStripDrag);
        plus=text("+",23,0xff39796f);plus.setTypeface(null,Typeface.BOLD);
        plus.setContentDescription("새 탭");plus.setFocusable(true);plus.setBackground(background(SELECTED,10,0));
        LayoutParams p=new LayoutParams(dp(44),-1);p.leftMargin=dp(6);addView(plus,p);
        plus.setOnClickListener(v->adapter.add());
    }

    void update(ResponsiveLayout layout,boolean hidden,List<T> tabs,T active){
        final boolean visible=layout!=null&&layout.expanded&&!hidden;
        if(!visible){
            cancelDrag();scrollRevision++;
            if(getVisibility()!=GONE)setVisibility(GONE);
            return;
        }
        boolean wasHidden=getVisibility()!=VISIBLE;
        if(wasHidden)setVisibility(VISIBLE);
        // The viewport can shrink while every tab stays at the 144dp minimum.
        boolean resized=!layout.sameWindow(lastLayout);
        lastLayout=layout;
        int width=layout.stripTabWidth(tabs.size());
        boolean rebuild=chipWidth!=width||!order.equals(tabs);
        boolean selectionChanged=selected!=active;
        if((rebuild||resized)&&dragged!=null)cancelDrag();
        T previous=selected;selected=active;
        int oldScroll=rebuild?scroller.getScrollX():-1;
        if(rebuild){
            order.clear();order.addAll(tabs);chips.clear();strip.removeAllViews();chipWidth=width;
            for(T tab:order){
                Chip chip=new Chip(tab);chips.put(tab,chip);
                LayoutParams p=new LayoutParams(dp(width),-1);p.rightMargin=dp(6);
                strip.addView(chip.container,p);style(tab);
            }
        }else if(selectionChanged){style(previous);style(active);}
        for(T tab:order){
            Chip chip=chips.get(tab);
            String title=adapter.title(tab);
            if(!title.contentEquals(chip.label.getText()))chip.label.setText(title);
            String monogram=title.isEmpty()?"K":new String(Character.toChars(title.codePointAt(0))).toUpperCase(java.util.Locale.ROOT);
            if(!TextUtils.equals(monogram,chip.badge.getText()))chip.badge.setText(monogram);
            Bitmap icon=adapter.icon(tab);
            if(icon!=chip.shownIcon){
                chip.shownIcon=icon;chip.favicon.setImageBitmap(icon);
                chip.favicon.setVisibility(icon==null?GONE:VISIBLE);chip.badge.setVisibility(icon==null?VISIBLE:GONE);
            }
            String label=title+(tab==active?" · 현재 탭":""), closeLabel=title+" 탭 닫기";
            if(!TextUtils.equals(label,chip.label.getContentDescription()))chip.label.setContentDescription(label);
            if(!TextUtils.equals(closeLabel,chip.close.getContentDescription()))chip.close.setContentDescription(closeLabel);
        }
        plus.setAlpha(tabs.size()<12?1f:.50f);
        if(rebuild||wasHidden||selectionChanged||resized)scrollToSelected(oldScroll);
    }

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color){
        TextView v=new TextView(getContext());v.setText(value);v.setTextColor(color);
        v.setTextSize(size);v.setGravity(Gravity.CENTER);return v;
    }
    private GradientDrawable background(int fill,int radius,int stroke){
        GradientDrawable b=new GradientDrawable();b.setColor(fill);b.setCornerRadius(dp(radius));
        if(stroke!=0)b.setStroke(dp(2),stroke);return b;
    }
    private void style(T tab){
        Chip chip=chips.get(tab);if(chip==null)return;
        boolean active=selected==tab,target=dropTarget==tab&&dragged!=tab;
        chip.container.setBackground(background(active?SELECTED:PANEL,9,target?OUTLINE:active?MINT:0));
        chip.container.setAlpha(dragged==tab?.55f:1f);
        chip.label.setSelected(active);chip.label.setTypeface(null,active?Typeface.BOLD:Typeface.NORMAL);
        chip.close.setVisibility(active?VISIBLE:GONE);
        chip.divider.setVisibility(active?GONE:VISIBLE);
    }
    private void scrollToSelected(int restoreX){
        final T tab=selected;final long revision=++scrollRevision;
        // Child bounds are reliable only after the next layout pass.
        ViewTreeObserver observer=scroller.getViewTreeObserver();
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                ViewTreeObserver current=scroller.getViewTreeObserver();
                if(current.isAlive())current.removeOnPreDrawListener(this);
                if(revision!=scrollRevision||getVisibility()!=VISIBLE||selected!=tab||dragged!=null)return true;
                if(restoreX>=0)scroller.scrollTo(restoreX,0);
                Chip chip=chips.get(tab);if(chip==null)return true;
                int x=scroller.getScrollX();
                int target=ResponsiveLayout.selectedTabScrollX(x,scroller.getWidth(),
                        chip.container.getLeft(),chip.container.getRight());
                if(target!=x)scroller.scrollTo(target,0);
                return true;
            }
        });
        scroller.invalidate();
    }
    private boolean startDrag(T tab,View view){
        if(dragged!=null||!chips.containsKey(tab)||order.size()<2)return false;
        Object token=new Object();dragToken=token;dragged=tab;dropTarget=tab;
        boolean started=view.startDragAndDrop(ClipData.newPlainText("KARY tab",""),
                new View.DragShadowBuilder(view),token,0);
        if(!started){cancelDrag();return false;}
        style(tab);view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);return true;
    }
    private T nearest(){
        T best=null;float distance=Float.MAX_VALUE,x=dragX+scroller.getScrollX();
        for(T tab:order){
            View v=chips.get(tab).container;
            float d=Math.abs(x-(v.getLeft()+v.getRight())/2f);
            if(d<distance){best=tab;distance=d;}
        }
        return best;
    }
    private void target(T tab){
        if(tab==dropTarget)return;T old=dropTarget;dropTarget=tab;style(old);style(tab);
    }
    private int scrollDirection(){
        if(dragged==null)return 0;
        int edge=Math.min(dp(44),scroller.getWidth()/4);
        if(dragX<edge&&scroller.canScrollHorizontally(-1))return -1;
        if(dragX>scroller.getWidth()-edge&&scroller.canScrollHorizontally(1))return 1;
        return 0;
    }
    private void scrollDrag(){
        int dir=scrollDirection();if(dir==0)return;
        scroller.scrollBy(dir*dp(12),0);target(nearest());scroller.postDelayed(dragTick,32);
    }
    private void cancelDrag(){
        scroller.removeCallbacks(dragTick);T old=dragged,to=dropTarget;
        dragToken=null;dragged=null;dropTarget=null;style(old);style(to);
    }
    private boolean onStripDrag(View v,DragEvent e){
        if(e.getLocalState()!=dragToken||dragToken==null)return false;
        switch(e.getAction()){
            case DragEvent.ACTION_DRAG_STARTED:return true;
            case DragEvent.ACTION_DRAG_ENTERED:return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                dragX=e.getX();target(nearest());scroller.removeCallbacks(dragTick);
                if(scrollDirection()!=0)scroller.postDelayed(dragTick,32);return true;
            case DragEvent.ACTION_DRAG_EXITED:
                scroller.removeCallbacks(dragTick);target(null);return true;
            case DragEvent.ACTION_DROP:
                dragX=e.getX();T from=dragged,to=nearest();cancelDrag();adapter.move(from,to);return true;
            case DragEvent.ACTION_DRAG_ENDED:cancelDrag();return true;
            default:return false;
        }
    }
    @Override protected void onDetachedFromWindow(){cancelDrag();super.onDetachedFromWindow();}
}
