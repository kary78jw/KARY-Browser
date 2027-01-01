package app.kary.browser.gecko;

import android.app.*;
import android.animation.ValueAnimator;
import android.view.animation.PathInterpolator;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import org.mozilla.geckoview.*;
import org.json.*;
import java.util.*;

public class MainActivity extends Activity {
    private static GeckoRuntime runtime;
    private static final int BG=0xffffffff,PANEL=0xffeef3f4,INK=0xff3a3a3a,MUTED=0xff686868,MINT=0xff65ddc5,MINT_INK=0xff17483f;
    private static final String DEFAULT_HOME_URL="https://m.naver.com/";
    private static final String ANDROID_AUTOFILL="android_autofill";
    private String homeUrl=DEFAULT_HOME_URL;
    private static final String RETIRED_FILTER_ID="chzzk-filter@kary.browser";
    private boolean retiredExtensionCleanupBusy=true;
    private static final String[] EXT_PATH={"ublock","background-play"};
    private static final String[] EXT_ID={"uBlock0@raymondhill.net","video-bg-play@timdream.org"};
    private final WebExtension[] extensions=new WebExtension[EXT_PATH.length];
    private final boolean[] extBusy={true,true};
    private boolean[] desired={true,true};
    private Switch[] settingSwitches;
    private boolean syncingSettingSwitches;
    private final ArrayList<Tab> tabs=new ArrayList<>();
    private Tab active,mediaOwner;
    private Tab pendingOverviewTab;
    private boolean overviewReturn;
    private int displayGeneration;
    private Dialog tabsDialog;
    private LinearLayout tabsGrid;
    private TextView tabsHeading;
    private final IdentityHashMap<Tab,ImageView> tabPreviewViews=new IdentityHashMap<>();
    private final IdentityHashMap<Tab,LinearLayout> tabCardViews=new IdentityHashMap<>();
    private ScrollView tabsScroll;
    private Tab draggedTab,dropTab;
    private float dragX,dragY;
    private final Runnable tabDragScrollTick=this::scrollTabDrag;
    private SharedPreferences prefs;
    private SecureDnsPolicy dnsPolicy;
    private SitePermissions sitePermissions;
    private BrowserFiles browserFiles;
    private ConnectionControl securityIndicator;
    private boolean fullReset;
    private SelfUpdate updater;
    private OfflinePages offlinePages;
    private final OfflineCapture offlineCapture=new OfflineCapture();
    private WebExtension captureExtension;
    private boolean captureBusy=true;
    private boolean restoringTabs;
    private String lastTabSnapshot="";
    private static final String RESET_PENDING="browsing_data_reset_pending", BLANK_AFTER_RESET="blank_after_browsing_reset";
    private boolean clearingBrowsingData;
    private AlertDialog clearingDialog;
    private final ArrayList<GeckoSession> resetPendingSessions=new ArrayList<>();
    private LinearLayout root,top,bottom,addressField,homePage,homeQuick,homeShortcutsGrid;
    private TabletTabStrip<Tab> tabletTabStrip;
    private LinearLayout tabletNavLeft,tabletNavRight;
    private boolean tabletToolbar;
    // Site colors affect only compact phone chrome. Default tablet/bottom palettes stay untouched.
    private Integer appliedSiteTheme;
    private int phoneThemeTop=BG,phoneThemeField=PANEL,phoneThemeInk=INK,themeDeviceSmallSideDp,defaultAddressHighlight;
    private final Paint statusInsetPaint=new Paint();
    private ScrollView homeScroll;
    private int homeColumnsRendered=-1;
    private Dialog menuDialog;
    private LinearLayout menuPanel;
    private ResponsiveLayout responsive,tabLayout;
    private final Set<Dialog> responsiveSheets=Collections.newSetFromMap(new WeakHashMap<Dialog,Boolean>());
    private final Runnable resizeUi=this::refreshResponsiveLayout;
    private FrameLayout content,chromeArea,topChromeSlot,bottomChromeSlot;
    private LinearLayout topChrome;
    private ValueAnimator chromeAnimator;
    private float chromeFraction=1f,chromeTarget=1f;
    private int chromeMaxHeight,chromeBottomClip;
    private PullRefreshView gecko;
    private PullRefreshIndicator pullIndicator;
    private View homePanel;
    private EditText address,homeSearch;
    private final Runnable addressImeRequest=this::showAddressImeIfFocused;
    private int addressImeAttempts;
    private boolean addressDisplayRestoreDeferred;
    private View shield;
    private TextView tabsButton,back,forward,homeButton,menuButton;
    private ProgressBar progress;
    private boolean foreground=false,fullscreen=false,closing=false,imeVisible=false;
    private final TabSessionBinding.ChromeScroll scrollChrome=new TabSessionBinding.ChromeScroll();
    private final TabSessionBinding.ForegroundDisplay foregroundDisplay=new TabSessionBinding.ForegroundDisplay();
    private int previousOrientation;
    private JSONArray history,bookmarks,shortcuts;
    private Dialog bookmarkDialog;
    private final HashMap<String,BookmarkIconView> bookmarkIconViews=new HashMap<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private class Tab {
      final boolean privateMode;
      Tab linkOpener; // RAM-only; independent tabs and restored tabs have no opener.
      boolean ownLinkInteraction;
      String appSourceUrl="";
      int appSourceIndex=-1;
      long appSourceAt=-1;
      GeckoSession.SessionState appSourceState;
      void clearAppSource(){appSourceUrl="";appSourceIndex=-1;appSourceAt=-1;appSourceState=null;}
      String themePage="";
      Integer themeColor;
      void clearTheme(){themePage="";themeColor=null;}
      boolean secure;
      String secureOrigin="";
      long navigationGeneration;
      GeckoSession session;
      Tab(boolean privateMode){this.privateMode=privateMode;session=new GeckoSession(new GeckoSessionSettings.Builder().usePrivateMode(privateMode).build());}
      final SecureDnsPolicy.Attempt dnsAttempt=new SecureDnsPolicy.Attempt();
      final TabSessionBinding.EngineRecovery recovery=new TabSessionBinding.EngineRecovery();
      final TabSessionBinding.RestoreWatchdog restoreWatchdog=new TabSessionBinding.RestoreWatchdog();
      final BrowserRules.AppLinkGesture appLinkGesture=new BrowserRules.AppLinkGesture();
      GeckoSession.SessionState lastSessionState; // RAM only; never store form/session state on disk.
      boolean waitingRecoveryPage,verifyAfterLoad,wasOpened;
      String url="",title="새 탭",mediaTitle="",pendingUrl=null;
      boolean home=true,back=false,forward=false,playing=false,desktop=false,deferred=false;
      int progress=0,scrollY=0; MediaSession media; Bitmap thumbnail,siteIcon; String thumbnailUrl="",siteIconPage="",siteIconPng=""; int previewGeneration=0;
    }
    // Keep the actual source session and history anchor in RAM while another app is foreground.
    // Never terminate another app or inject a replacement intent into its task.
    private final class LinkedAppReturn {
      final Tab from,opener;
      final String source;
      final int sourceIndex;
      final GeckoSession.SessionState sourceState;
      boolean left,restoring;
      long returnGeneration;
      LinkedAppReturn(Tab t,long now){
        from=t;opener=t.ownLinkInteraction?null:linkedOpener(t);
        boolean recent=t.appSourceAt>=0&&now>=t.appSourceAt&&now-t.appSourceAt<=20000L;
        source=recent&&BrowserRules.webUrl(t.appSourceUrl)?t.appSourceUrl:t.url;
        sourceIndex=recent?t.appSourceIndex:-1;
        sourceState=recent?t.appSourceState:null;
      }
    }
    private LinkedAppReturn linkedAppReturn;
    @Override public void onCreate(Bundle state){
      super.onCreate(state);
      prefs=getSharedPreferences("browser",MODE_PRIVATE);
      desired[0]=prefs.getBoolean("adblock",true);desired[1]=prefs.getBoolean("background",true);
      prefs.edit().remove("chzzk_filter").apply();
      history=read("history");bookmarks=read("bookmarks");shortcuts=read("home_shortcuts");String configured=shortcutUrl(prefs.getString("home_url",DEFAULT_HOME_URL));homeUrl=configured.isEmpty()?DEFAULT_HOME_URL:configured;
      dnsPolicy=new SecureDnsPolicy(prefs.getBoolean("secure_dns",true),prefs.getBoolean("dns_auto_retry",true),
        SecureDnsPolicy.Provider.parse(prefs.getString("dns_provider","CLOUDFLARE")));
      dnsPolicy.strict=prefs.getBoolean("dns_strict",false);
      if(runtime==null){
        GeckoRuntimeSettings initial=(GeckoRuntimeSettings)new GeckoRuntimeSettings.Builder().remoteDebuggingEnabled(false)
          .trustedRecursiveResolverMode(dnsMode()).trustedRecursiveResolverUri(dnsPolicy.active.endpoint).build();
        initial.setDohAutoselectEnabled(false);
        initial.setAllowInsecureConnections(httpsMode());
        runtime=GeckoRuntime.create(getApplicationContext(),initial);
      }else {applyDnsRuntime();runtime.getSettings().setAllowInsecureConnections(httpsMode());}
      sitePermissions=new SitePermissions(this,runtime);browserFiles=new BrowserFiles(this);
      boolean resumeReset=prefs.getBoolean(RESET_PENDING,false);
      buildUI();if(!resumeReset)restoreTabs();setupExtensions();setupOfflineCapture();updater=new SelfUpdate(this);offlinePages=new OfflinePages(this,this::openSavedOnline,offlineCapture);
      if(resumeReset){clearBrowsingData();return;}
      // Do not replay the original deep link over a restored tab.
      Uri data=getIntent().getData();if(state==null&&data!=null&&BrowserRules.webUrl(data.toString()))go(data.toString());
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private int pixelsToDp(int pixels){return Math.max(1,Math.round(pixels/getResources().getDisplayMetrics().density));}
    private ResponsiveLayout windowLayout(){
      Configuration c=getResources().getConfiguration();
      int w=c.screenWidthDp,h=c.screenHeightDp;
      if(w<=0)w=pixelsToDp(getResources().getDisplayMetrics().widthPixels);
      if(h<=0)h=pixelsToDp(getResources().getDisplayMetrics().heightPixels);
      return new ResponsiveLayout(w,h);
    }
    private ResponsiveLayout tabWindowLayout(){
      ResponsiveLayout l=windowLayout();
      return tabsScroll!=null&&tabsScroll.getWidth()>0?new ResponsiveLayout(pixelsToDp(tabsScroll.getWidth()),l.height):l;
    }
    private void scheduleResizeUi(){handler.removeCallbacks(resizeUi);handler.post(resizeUi);}
    private void height(View v,int h){
      ViewGroup.LayoutParams p=v.getLayoutParams();
      if(p!=null&&p.height!=dp(h)){p.height=dp(h);v.setLayoutParams(p);}
    }
    private void refreshResponsiveLayout(){
      if(closing||root==null||addressField==null||bottom==null)return;
      ResponsiveLayout next=windowLayout();
      int measured=root.getWidth()-root.getPaddingLeft()-root.getPaddingRight();
      if(measured>0)next=new ResponsiveLayout(Math.min(next.width,pixelsToDp(measured)),next.height);
      boolean changed=!next.sameWindow(responsive);
      responsive=next;themeDeviceSmallSideDp=physicalSmallSideDp();
      if(changed){
        height(top,next.topBarHeight);height(bottom,next.bottomBarHeight);height(tabletTabStrip,next.tabStripHeight);
        top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(next.toolbarPadding),dp(next.toolbarVerticalPadding),dp(next.toolbarPadding),dp(next.toolbarVerticalPadding));
        GradientDrawable fieldBackground=rounded(phoneThemeField,9);
        addressField.setBackground(next.addressFieldInset>0?new android.graphics.drawable.InsetDrawable(fieldBackground,0,dp(next.addressFieldInset),0,dp(next.addressFieldInset)):fieldBackground);
        // Draw the pill slightly inset, but leave the controls at the full toolbar touch height.
        addressField.setPadding(0,0,0,0);
        address.setTextSize(next.expanded?16:14);
        widthControl(shield,next.addressControlWidth);widthControl(securityIndicator,next.addressControlWidth);
        placeNavigation(next);
        if(homePage!=null)applyHomeLayout(next);
        if(menuDialog!=null&&menuDialog.isShowing())applyMenuLayout(menuDialog,next);
        for(Dialog dialog:new ArrayList<>(responsiveSheets))if(dialog!=null){
          if(dialog.isShowing())applySheetLayout(dialog,next);else responsiveSheets.remove(dialog);
        }
        if(updater!=null)updater.resizeDialog(next);
        if(offlinePages!=null)offlinePages.resizeListing(next);
      }
      applyPhoneTheme();refreshTabletTabs();reflowTabGrid();
    }
    // Reparent only the navigation controls. GeckoView, address field, focus,
    // and all session objects remain in place during rotation or multi-window resize.
    private void placeNavigation(ResponsiveLayout l){
      if(tabletToolbar!=l.expanded){
        tabletToolbar=l.expanded;
        TextView[] controls={back,forward,homeButton,tabsButton,menuButton};
        for(TextView control:controls)if(control.getParent() instanceof ViewGroup)((ViewGroup)control.getParent()).removeView(control);
        for(int i=0;i<controls.length;i++){
          LinearLayout parent=tabletToolbar?(i<3?tabletNavLeft:tabletNavRight):bottom;
          parent.addView(controls[i],tabletToolbar?new LinearLayout.LayoutParams(dp(l.toolbarControlWidth),-1):new LinearLayout.LayoutParams(0,-1,1));
        }
      }
      tabletNavLeft.setVisibility(tabletToolbar?View.VISIBLE:View.GONE);
      tabletNavRight.setVisibility(tabletToolbar?View.VISIBLE:View.GONE);
      applyChromeVisibility();
    }
    private void cancelChromeAnimation(){
      ValueAnimator previous=chromeAnimator;chromeAnimator=null;
      if(previous!=null){previous.removeAllUpdateListeners();previous.removeAllListeners();previous.cancel();}
    }
    private void sizeChromeSlot(FrameLayout slot,int pixels){
      ViewGroup.LayoutParams p=slot.getLayoutParams();
      if(p.height!=pixels){p.height=pixels;slot.setLayoutParams(p);}
    }
    private void renderChromeSlot(FrameLayout slot,int pixels,float translation,float fraction){
      // Keep movement continuous at high refresh rates, not rounded to whole pixels.
      if(slot.getTranslationY()!=translation)slot.setTranslationY(translation);
      boolean visible=pixels>0&&fraction>0f;
      int visibility=visible?View.VISIBLE:View.INVISIBLE;
      if(slot.getVisibility()!=visibility){
        slot.setVisibility(visibility);
        slot.setImportantForAccessibility(visible?View.IMPORTANT_FOR_ACCESSIBILITY_AUTO:View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      }
    }
    private void setBottomChromeLayer(boolean moving){
      if(bottomChromeSlot==null)return;
      // Cache the short navigation bar as one composited layer while it slides.
      // Leave normal rendering in place at rest and in expanded tablet mode.
      int layer=moving&&!tabletToolbar&&bottomChromeSlot.isHardwareAccelerated()?View.LAYER_TYPE_HARDWARE:View.LAYER_TYPE_NONE;
      if(bottomChromeSlot.getLayerType()!=layer)bottomChromeSlot.setLayerType(layer,null);
    }
    private boolean useDynamicWebViewport(){
      // Keep native home/recovery screens, the keyboard and fullscreen on ordinary measured bounds.
      return active!=null&&!active.home&&!active.deferred&&!active.recovery.lost()
        &&BrowserRules.webUrl(active.url)&&!fullscreen&&!imeVisible&&!clearingBrowsingData
        &&(address==null||!address.hasFocus());
    }
    private void setChromeFraction(float fraction,boolean moving){
      if(topChromeSlot==null||bottomChromeSlot==null||topChrome==null||content==null)return;
      chromeFraction=TabSessionBinding.ChromeMotion.clamp(fraction);
      int topPixels=top.getLayoutParams().height+progress.getLayoutParams().height;
      int bottomPixels=tabletToolbar?0:bottom.getLayoutParams().height;
      if(topChrome.getLayoutParams().height!=topPixels){
        ViewGroup.LayoutParams p=topChrome.getLayoutParams();p.height=topPixels;topChrome.setLayoutParams(p);
      }
      sizeChromeSlot(topChromeSlot,topPixels);sizeChromeSlot(bottomChromeSlot,bottomPixels);
      TabSessionBinding.ChromeMotion.Geometry g=TabSessionBinding.ChromeMotion.geometry(topPixels,bottomPixels,chromeFraction,useDynamicWebViewport());
      // Keep a single full-height Gecko surface throughout normal browsing.
      // Gecko reserves the full toolbar maximum at zero clipping; negative clipping
      // reveals the hidden toolbar pixels so fixed web footers follow the visible edge.
      // Do not resize the surface at the beginning or end of a toolbar animation.
      FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)content.getLayoutParams();
      if(p.topMargin!=g.topMargin||p.bottomMargin!=g.bottomMargin){
        p.topMargin=g.topMargin;p.bottomMargin=g.bottomMargin;content.setLayoutParams(p);
      }
      if(content.getTranslationY()!=g.pageTranslation)content.setTranslationY(g.pageTranslation);
      chromeMaxHeight=g.dynamicToolbarMax;chromeBottomClip=g.bottomClipping;
      if(gecko!=null)gecko.applyChromeClipping(chromeMaxHeight,chromeBottomClip);
      setBottomChromeLayer(moving);
      renderChromeSlot(topChromeSlot,topPixels,g.topTranslation,chromeFraction);
      renderChromeSlot(bottomChromeSlot,bottomPixels,g.bottomTranslation,chromeFraction);
    }
    private void applyChromeVisibility(){applyChromeVisibility(false);}
    private void applyChromeVisibility(boolean animate){
      if(topChromeSlot==null||bottomChromeSlot==null||progress==null)return;
      float target=fullscreen||scrollChrome.hidden()?0f:1f;
      // Do not shift the native hit-test surface between a possible click's DOWN and UP.
      // Explicit lifecycle/layout changes still settle immediately.
      if(animate&&gecko!=null&&gecko.chromeTapHold.defer())return;
      if(animate&&chromeAnimator!=null&&chromeAnimator.isRunning()&&target==chromeTarget)return;
      cancelChromeAnimation();chromeTarget=target;
      if(!animate||closing||!foreground||!hasWindowFocus()||!root.isLaidOut()
        ||!ValueAnimator.areAnimatorsEnabled()||chromeFraction==target){
        setChromeFraction(target,false);return;
      }
      // A reversal starts at the currently rendered position, with no jump or
      // additional viewport resize. The last frame settles the visual offsets.
      ValueAnimator animation=ValueAnimator.ofFloat(chromeFraction,target);
      chromeAnimator=animation;animation.setDuration(TabSessionBinding.ChromeMotion.durationMs(chromeFraction,target));
      animation.setInterpolator(new PathInterpolator(.22f,.61f,.36f,1f));
      setChromeFraction(chromeFraction,true);
      animation.addUpdateListener(a->{if(chromeAnimator==a&&!closing)setChromeFraction((Float)a.getAnimatedValue(),true);});
      animation.addListener(new android.animation.AnimatorListenerAdapter(){
        @Override public void onAnimationEnd(android.animation.Animator a){
          if(chromeAnimator==a){chromeAnimator=null;if(!closing)setChromeFraction(target,false);}
        }
      });
      animation.start();
    }
    private void resetScrollChrome(){
      scrollChrome.reset(active==null?0:active.scrollY);applyChromeVisibility();
    }
    private boolean canAutoHideChrome(Tab t){
      return liveTab(t)&&t==active&&!t.home&&!t.deferred&&t.pendingUrl==null
        &&BrowserRules.webUrl(t.url)&&!fullscreen&&!imeVisible&&foreground&&hasWindowFocus()
        &&tabsDialog==null&&address!=null&&!address.hasFocus()
        &&gecko!=null&&gecko.getSession()==t.session&&gecko.getVisibility()==View.VISIBLE;
    }
    private void observeChromeGesture(PullRefreshView source,MotionEvent e){
      if(source!=gecko)return;
      if(!canAutoHideChrome(active)){scrollChrome.cancelGesture();return;}
      int action=e.getActionMasked();
      if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN||e.getPointerCount()!=1){
        scrollChrome.cancelGesture();return;
      }
      if(e.getToolType(0)!=MotionEvent.TOOL_TYPE_FINGER){scrollChrome.cancelGesture();return;}
      float slop=ViewConfiguration.get(this).getScaledTouchSlop();
      // Screen coordinates stay stable when the address bar is removed mid-swipe.
      if(action==MotionEvent.ACTION_DOWN)scrollChrome.begin(e.getRawX(),e.getRawY());
      else if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
        scrollChrome.move(e.getRawX(),e.getRawY(),slop);
        if(action==MotionEvent.ACTION_UP)scrollChrome.end(SystemClock.uptimeMillis());
      }
    }
    private void widthControl(View view,int width){
      if(view==null)return;ViewGroup.LayoutParams p=view.getLayoutParams();
      if(p!=null&&p.width!=dp(width)){p.width=dp(width);view.setLayoutParams(p);}
    }
    @Override public void onConfigurationChanged(Configuration newConfig){
      super.onConfigurationChanged(newConfig);
      resetScrollChrome();
      if(root!=null)root.requestApplyInsets();
      scheduleResizeUi();
      handler.post(this::restoreForegroundDisplay);
    }
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private GradientDrawable rounded(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    private TextView text(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setGravity(Gravity.CENTER);return v;}
    private TextView button(LinearLayout r,String s,String desc,Runnable action,int width){TextView v=text(s,24,INK);v.setContentDescription(desc);r.addView(v,width==0?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(dp(width),-1));v.setOnClickListener(w->action.run());return v;}
    private LinearLayout column(){LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);return c;}
    private TextView sheetText(String label,int size,int color){TextView t=text(label,size,color);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);t.setPadding(dp(12),0,dp(12),0);return t;}
    private TextView action(String label,boolean primary,Runnable run){TextView t=text(label,15,primary?MINT_INK:INK);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setBackground(PopupStyle.pressable(this,primary?MINT:PANEL,14));t.setFocusable(true);t.setOnClickListener(v->run.run());return t;}
    private Dialog sheet(String title,LinearLayout body){return sheet(title,body,null);}
    private Dialog sheet(String title,LinearLayout body,View footer){
      Dialog d=new Dialog(this);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
      LinearLayout outer=column();outer.setPadding(dp(16),dp(10),dp(16),dp(16));outer.setBackground(PopupStyle.background(this));outer.setClipToOutline(true);
      LinearLayout header=row();TextView headline=sheetText(title,22,INK);headline.setPadding(dp(4),0,dp(6),0);headline.setTypeface(null,Typeface.BOLD);
      headline.setSingleLine(true);headline.setEllipsize(android.text.TextUtils.TruncateAt.END);
      header.addView(headline,new LinearLayout.LayoutParams(-1,dp(54)));
      outer.addView(header,new LinearLayout.LayoutParams(-1,-2));
      View separator=new View(this);separator.setBackgroundColor(PopupStyle.LINE);
      LinearLayout.LayoutParams rule=new LinearLayout.LayoutParams(-1,dp(1));rule.topMargin=dp(5);rule.bottomMargin=dp(12);outer.addView(separator,rule);
      ScrollView scroll=new ScrollView(this){
        @Override protected void onMeasure(int widthSpec,int heightSpec){
          int max=dp(Math.max(48,windowLayout().sheetBodyHeight(footer!=null)-48)),size=MeasureSpec.getSize(heightSpec);
          if(MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED||size>max)
            heightSpec=MeasureSpec.makeMeasureSpec(max,MeasureSpec.AT_MOST);
          super.onMeasure(widthSpec,heightSpec);
        }
      };
      scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);outer.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
      if(footer!=null){LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,dp(50));fp.topMargin=dp(12);outer.addView(footer,fp);}
      d.setContentView(outer);d.setCanceledOnTouchOutside(true);responsiveSheets.add(d);return d;
    }
    private void applySheetLayout(Dialog d,ResponsiveLayout l){
      Window w=d.getWindow();if(w==null)return;
      w.setGravity(l.expanded?Gravity.CENTER:Gravity.BOTTOM);
      w.setLayout(dp(l.expanded?l.dialogWidth:Math.max(1,l.width-24)),-2);
      WindowManager.LayoutParams attrs=w.getAttributes();attrs.y=l.expanded?0:dp(12);w.setAttributes(attrs);
      w.getDecorView().requestLayout();
    }
    private void showSheet(Dialog d){d.show();Window w=d.getWindow();if(w!=null){
      w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      WindowManager.LayoutParams attrs=w.getAttributes();attrs.dimAmount=PopupStyle.DIM;w.setAttributes(attrs);
      applySheetLayout(d,windowLayout());
    }}
    private TextView navButton(String kind,String desc,Runnable run){NavControl t=new NavControl(kind);t.setContentDescription(desc);t.setOnClickListener(v->run.run());bottom.addView(t,new LinearLayout.LayoutParams(0,-1,1));return t;}
    private static final int NAV_ICON_SIZE=24;
    private static final float NAV_ICON_STROKE=1.9f;
    private class NavControl extends TextView{
      final String kind;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);NavControl(String k){super(MainActivity.this);kind=k;setGravity(Gravity.CENTER);setFocusable(true);setTextColor(INK);setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x1865ddc5),null,rounded(Color.WHITE,16)));}
      @Override protected void onDraw(Canvas c){
        // Shared palette, canvas dimensions, visual height and stroke on phone and tablet.
        c.save();float size=dp(NAV_ICON_SIZE);c.translate((getWidth()-size)/2f,(getHeight()-size)/2f);c.scale(size/24f,size/24f);
        p.setColor(INK);p.setStrokeWidth(NAV_ICON_STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);Path path=new Path();
        switch(kind){
          case "back":path.moveTo(16,3);path.lineTo(8,12);path.lineTo(16,21);c.drawPath(path,p);break;
          case "forward":path.moveTo(8,3);path.lineTo(16,12);path.lineTo(8,21);c.drawPath(path,p);break;
          case "home":
            // Round the roof ridge and both roof-to-wall transitions without changing the shared stroke.
            path.moveTo(3,11.4f);path.quadTo(3,10,4.2f,9.07f);path.lineTo(10.2f,4.4f);
            path.quadTo(12,3,13.8f,4.4f);path.lineTo(19.8f,9.07f);path.quadTo(21,10,21,11.4f);path.lineTo(21,19);
            path.quadTo(21,21,19,21);path.lineTo(5,21);path.quadTo(3,21,3,19);path.close();
            path.moveTo(10,14);path.lineTo(14,14);c.drawPath(path,p);break;
          case "tabs":c.drawRoundRect(3,3,21,21,4,4,p);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(11);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));c.drawText(getText().toString(),12,16,p);break;
          default:c.drawLine(3,4,21,4,p);c.drawLine(3,12,21,12,p);c.drawLine(3,20,21,20,p);
        }c.restore();
      }
    }
    private static final int ADDRESS_ICON_COLOR=0xff65777b;
    private static final int ADDRESS_ICON_SIZE=24;
    // Rounded native connection-status artwork; the K shield remains the bookmark button.
    // Draw in the same 24dp coordinate system as the navigation icons.
    private final class ConnectionControl extends View {
      private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
      private final Path shackle=new Path(),warning=new Path();
      private PrivacyRules.ConnectionIcon state=PrivacyRules.ConnectionIcon.HIDDEN;
      ConnectionControl(){
        super(MainActivity.this);setFocusable(true);
        setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x1865ddc5),null,rounded(Color.WHITE,8)));
        shackle.moveTo(7.5f,10);shackle.lineTo(7.5f,7.5f);
        shackle.cubicTo(7.5f,1.5f,16.5f,1.5f,16.5f,7.5f);shackle.lineTo(16.5f,10);
        warning.moveTo(10.2f,4.8f);warning.quadTo(12,1.6f,13.8f,4.8f);
        warning.lineTo(21,17.7f);warning.quadTo(22.5f,20.5f,19.5f,20.5f);
        warning.lineTo(4.5f,20.5f);warning.quadTo(1.5f,20.5f,3,17.7f);warning.close();
      }
      void showState(PrivacyRules.ConnectionIcon next){
        // Keep the old right-hand control's width while entering a URL or on
        // the home screen, without displaying a lock for unverified input.
        int visibility=next==PrivacyRules.ConnectionIcon.HIDDEN?View.INVISIBLE:View.VISIBLE;
        if(state==next&&getVisibility()==visibility)return;
        if(state!=next){state=next;invalidate();}
        if(getVisibility()!=visibility)setVisibility(visibility);
        boolean priv=next.privateMode(),secure=next.secure();
        setContentDescription(next==PrivacyRules.ConnectionIcon.HIDDEN?null:
          (priv?"시크릿 탭 · ":"")+(secure?"HTTPS 보안 연결":next==PrivacyRules.ConnectionIcon.PRIVATE_ONLY?"연결 정보":"보안 연결 미확인 · 연결 정보"));
      }
      @Override protected void onDraw(Canvas c){
        super.onDraw(c);if(state==PrivacyRules.ConnectionIcon.HIDDEN)return;
        c.save();float size=dp(ADDRESS_ICON_SIZE);
        c.translate((getWidth()-size)/2f,(getHeight()-size)/2f);c.scale(size/24f,size/24f);
        int color=state.privateMode()?0xff725b9b:state.secure()?MINT_INK:0xffa35b25;
        paint.setColor(appliedSiteTheme==null?color:PhoneThemePolicy.accessible(color,phoneThemeField,4.5));
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.1f);
        paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        if(state==PrivacyRules.ConnectionIcon.PRIVATE_ONLY){
          c.drawCircle(12,12,7.5f,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(12,12,2.6f,paint);
        }else{
          if(state.secure()){
            c.drawPath(shackle,paint);c.drawRoundRect(4.5f,10,19.5f,21,2.7f,2.7f,paint);
            c.drawLine(12,14.3f,12,17.2f,paint);
          }else{
            c.drawPath(warning,paint);c.drawLine(12,10,12,14,paint);
            paint.setStyle(Paint.Style.FILL);c.drawCircle(12,17.1f,1.1f,paint);
          }
          // Small separate private-mode marker: color alone never distinguishes security states.
          if(state.privateMode()){
            paint.setStyle(Paint.Style.FILL);c.drawCircle(20.4f,4.2f,1.65f,paint);
          }
        }
        c.restore();
      }
    }
    // Share the original Shield K geometry between bookmark and refresh controls,
    // without the launcher icon's dark background.
    private static final class ShieldArtwork {
      private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
      private final Path main=new Path(),edge=new Path(),tip=new Path(),base=new Path();
      ShieldArtwork(){
        main.moveTo(97,131);main.lineTo(276,74);main.quadTo(280,73,284,75);main.lineTo(456,138);main.lineTo(312,283);main.lineTo(434,405);main.lineTo(375,450);main.lineTo(236,299);main.lineTo(236,423);main.lineTo(173,383);main.lineTo(173,184);main.lineTo(236,164);main.lineTo(236,272);main.lineTo(358,156);main.lineTo(276,127);main.lineTo(146,173);main.lineTo(146,394);main.quadTo(97,343,97,277);main.close();
        edge.moveTo(456,138);edge.lineTo(456,274);edge.quadTo(456,337,420,391);edge.lineTo(361,436);edge.lineTo(343,405);edge.lineTo(384,369);edge.quadTo(408,329,408,274);edge.lineTo(408,186);edge.close();
        tip.moveTo(146,355);tip.lineTo(173,382);tip.lineTo(173,420);tip.lineTo(146,394);tip.close();
        base.moveTo(173,382);base.lineTo(276,448);base.lineTo(343,405);base.lineTo(361,436);base.lineTo(276,489);base.lineTo(173,420);base.close();
      }
      void draw(Canvas c,float centerX,float centerY,float size,int mainColor,int accentColor){
        float scale=size/416f;c.save();c.translate(centerX-276.5f*scale,centerY-281f*scale);c.scale(scale,scale);
        paint.setStyle(Paint.Style.FILL);paint.setColor(accentColor);
        c.drawPath(edge,paint);c.drawPath(tip,paint);c.drawPath(base,paint);paint.setColor(mainColor);c.drawPath(main,paint);c.restore();
      }
    }
    private class ShieldControl extends View {
      private final ShieldArtwork artwork=new ShieldArtwork();
      ShieldControl(){super(MainActivity.this);
        setFocusable(true);
        setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x1865ddc5),null,rounded(Color.WHITE,8)));
      }
      @Override protected void onDraw(Canvas c){
        boolean enabled=active!=null&&!active.home&&bookmarked(active.url);
        int primary=enabled?MINT_INK:ADDRESS_ICON_COLOR,accent=enabled?MINT:0xff9cabad;
        if(appliedSiteTheme!=null){
          primary=enabled?PhoneThemePolicy.accessible(MINT_INK,phoneThemeField,4.5):phoneThemeInk;
          accent=PhoneThemePolicy.accessible(enabled?MINT:0xff9cabad,phoneThemeField,3.0);
        }
        artwork.draw(c,getWidth()/2f,getHeight()/2f,dp(29),primary,accent);
      }
    }
    // Maximum window metrics keep tablet split-screen on the tablet palette, even
    // when the current window is narrow. On older Android use smallest-width dp.
    private int physicalSmallSideDp(){
      // smallestScreenWidthDp alone can shrink in multi-window mode.
      if(Build.VERSION.SDK_INT>=30){
        try{
          Rect bounds=getWindowManager().getMaximumWindowMetrics().getBounds();
          if(bounds.width()>0&&bounds.height()>0)return pixelsToDp(Math.min(bounds.width(),bounds.height()));
        }catch(RuntimeException ignored){}
      }
      try{
        android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        if(metrics.widthPixels>0&&metrics.heightPixels>0)return pixelsToDp(Math.min(metrics.widthPixels,metrics.heightPixels));
      }catch(RuntimeException ignored){}
      return getResources().getConfiguration().smallestScreenWidthDp;
    }
    private void applyPhoneTheme(){
      if(root==null||address==null||addressField==null||topChromeSlot==null||responsive==null)return;
      Tab t=active;
      Integer next=null;
      if(t!=null&&!t.home&&!t.deferred&&!t.recovery.lost()&&!t.waitingRecoveryPage&&t.pendingUrl==null
        &&!clearingBrowsingData&&PhoneThemePolicy.enabled(themeDeviceSmallSideDp,responsive.expanded,t.privateMode)
        &&SiteIconPolicy.sameDocument(t.url,t.themePage))next=t.themeColor;
      if(Objects.equals(next,appliedSiteTheme))return;
      appliedSiteTheme=next;
      phoneThemeTop=next==null?BG:next;
      phoneThemeField=next==null?PANEL:PhoneThemePolicy.field(next);
      phoneThemeInk=next==null?INK:PhoneThemePolicy.foreground(phoneThemeField);
      topChromeSlot.setBackgroundColor(phoneThemeTop);
      topChrome.setBackgroundColor(phoneThemeTop);
      GradientDrawable fieldBackground=rounded(phoneThemeField,9);
      addressField.setBackground(responsive.addressFieldInset>0?new android.graphics.drawable.InsetDrawable(fieldBackground,0,dp(responsive.addressFieldInset),0,dp(responsive.addressFieldInset)):fieldBackground);
      addressField.setPadding(0,0,0,0);
      address.setTextColor(phoneThemeInk);
      address.setHintTextColor(next==null?MUTED:PhoneThemePolicy.accessible(PhoneThemePolicy.blend(phoneThemeInk,phoneThemeField,.25),phoneThemeField,4.5));
      address.setHighlightColor(next==null?defaultAddressHighlight:PhoneThemePolicy.blend(phoneThemeField,phoneThemeInk,.10));
      getWindow().setStatusBarColor(phoneThemeTop);
      root.invalidate();applyStatusAppearance();
      if(shield!=null)shield.invalidate();
      if(securityIndicator!=null)securityIndicator.invalidate();
    }
    private void applyStatusAppearance(){
      boolean dark=PhoneThemePolicy.foreground(phoneThemeTop)==PhoneThemePolicy.BLACK;
      if(Build.VERSION.SDK_INT>=30){
        WindowInsetsController c=getWindow().getInsetsController();
        if(c!=null)c.setSystemBarsAppearance(dark?WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS:0,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
      }else{
        View decor=getWindow().getDecorView();int flags=decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(dark?flags|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:flags&~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
      }
    }
    private void buildUI(){
      getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
      root=new LinearLayout(this){
        @Override protected void onDraw(Canvas canvas){
          super.onDraw(canvas);
          // Android edge-to-edge makes the status bar transparent on newer targets.
          // Paint only its top inset; the navigation inset below remains white.
          if(phoneThemeTop!=BG&&getPaddingTop()>0){
            statusInsetPaint.setColor(phoneThemeTop);
            canvas.drawRect(0,0,getWidth(),getPaddingTop(),statusInsetPaint);
          }
        }
      };root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);root.setFocusableInTouchMode(true);
      if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
      setContentView(root);
      root.setOnApplyWindowInsetsListener((v,i)->{
        if(Build.VERSION.SDK_INT>=30){
          boolean keyboard=i.isVisible(WindowInsets.Type.ime());
          if(imeVisible!=keyboard){imeVisible=keyboard;resetScrollChrome();}
          if(keyboard&&addressImeAttempts>0&&address!=null&&address.hasFocus()){
            InputMethodManager input=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
            if(input!=null&&input.isActive(address))cancelAddressImeRequest();
          }
          android.graphics.Insets x=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
          v.setPadding(fullscreen?0:x.left,fullscreen?0:x.top,fullscreen?0:x.right,fullscreen?0:x.bottom);
        }else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
        v.invalidate();return i;
      });
      bars(false);
      tabletTabStrip=new TabletTabStrip<>(this,new TabletTabStrip.Adapter<Tab>(){
        @Override public String title(Tab t){return (t.privateMode?"시크릿 · ":"")+(t.home?"새 탭":BrowserRules.siteName(t.url,t.title));}
        @Override public Bitmap icon(Tab t){return !t.home&&SiteIconPolicy.sameOrigin(t.siteIconPage,t.url)?t.siteIcon:null;}
        @Override public void select(Tab t){selectUserTab(t);}
        @Override public void close(Tab t){if(liveTab(t))closeTab(t);}
        @Override public void add(){if(closing||clearingBrowsingData||prefs.getBoolean(RESET_PENDING,false))return;hideKey();if(tabs.size()<12)createTab(true,true);else toast("최대 12개 탭");}
        @Override public void move(Tab from,Tab to){if(liveTab(from)&&liveTab(to)&&TabSessionBinding.moveTo(tabs,from,to)){persistTabs();if(tabsGrid!=null)renderTabGrid();}}
      });
      root.addView(tabletTabStrip,new LinearLayout.LayoutParams(-1,0));
      topChromeSlot=new FrameLayout(this);topChromeSlot.setClipChildren(true);topChromeSlot.setClipToPadding(true);
      chromeArea=new FrameLayout(this);chromeArea.setClipChildren(true);chromeArea.setClipToPadding(true);
      root.addView(chromeArea,new LinearLayout.LayoutParams(-1,0,1));
      topChromeSlot.setBackgroundColor(BG);
      chromeArea.addView(topChromeSlot,new FrameLayout.LayoutParams(-1,dp(60),Gravity.TOP));
      topChrome=column();topChromeSlot.addView(topChrome,new FrameLayout.LayoutParams(-1,dp(60),Gravity.BOTTOM));
      top=row();top.setPadding(dp(8),dp(7),dp(8),dp(7));topChrome.addView(top,new LinearLayout.LayoutParams(-1,dp(58)));
      tabletNavLeft=row();tabletNavLeft.setVisibility(View.GONE);top.addView(tabletNavLeft,new LinearLayout.LayoutParams(-2,-1));
      LinearLayout field=row();addressField=field;field.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);field.setBackground(rounded(PANEL,9));top.addView(field,new LinearLayout.LayoutParams(0,-1,1));
      tabletNavRight=row();tabletNavRight.setVisibility(View.GONE);top.addView(tabletNavRight,new LinearLayout.LayoutParams(-2,-1));
      address=new AddressEditor();address.setSingleLine(true);address.setTextSize(14);address.setTextColor(INK);address.setHint("검색 또는 주소 입력");address.setHintTextColor(MUTED);address.setSelectAllOnFocus(true);address.setBackgroundColor(Color.TRANSPARENT);address.setPadding(dp(6),0,dp(6),0);address.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);address.setImeOptions(EditorInfo.IME_ACTION_GO);address.setTextDirection(View.TEXT_DIRECTION_LTR);address.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));address.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
      defaultAddressHighlight=address.getHighlightColor();
      address.setFocusable(true);address.setFocusableInTouchMode(true);address.setShowSoftInputOnFocus(true);
      address.setOnFocusChangeListener((v,focused)->{
        presentAddress(focused);
        if(focused){
          // Ignore a black-frame sample scheduled before a native editor received focus.
          displayGeneration++;
          resetScrollChrome();
        }else{
          cancelAddressImeRequest();
          resetScrollChrome();
          if(addressDisplayRestoreDeferred){
            addressDisplayRestoreDeferred=false;handler.post(this::restoreForegroundDisplay);
          }else if(liveTab(active))scheduleDisplayCheck(active);
        }
      });
      // A tap also covers an already-focused editor after the user dismisses the IME.
      // Leave native EditText touch/selection, long press and accessibility behavior intact.
      address.setOnClickListener(v->openAddressKeyboard());presentAddress(false);
      field.addView(address,new LinearLayout.LayoutParams(0,-1,1));address.setOnEditorActionListener((v,a,e)->{if(a==EditorInfo.IME_ACTION_GO||(e!=null&&e.getAction()==KeyEvent.ACTION_DOWN&&e.getKeyCode()==KeyEvent.KEYCODE_ENTER)){go(BrowserRules.destination(address.getText().toString()));return true;}return false;});
      // The connection-status button replaces refresh at the trailing edge;
      // the address text gains the former separate leading indicator's space.
      securityIndicator=new ConnectionControl();securityIndicator.showState(PrivacyRules.ConnectionIcon.HIDDEN);securityIndicator.setOnClickListener(v->showConnectionInfo());
      field.addView(securityIndicator,new LinearLayout.LayoutParams(dp(42),-1));
      shield=new ShieldControl();shield.setContentDescription("북마크");
      field.addView(shield,0,new LinearLayout.LayoutParams(dp(42),-1));shield.setOnClickListener(v->toggleBookmark());
      shield.setOnLongClickListener(v->{hideKey();items(true);return true;});
      progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));topChrome.addView(progress,new LinearLayout.LayoutParams(-1,dp(2)));
      content=new FrameLayout(this);content.setBackgroundColor(BG);chromeArea.addView(content,0,new FrameLayout.LayoutParams(-1,-1));
      gecko=new PullRefreshView();applyAndroidAutofill((active==null||!active.privateMode)&&prefs.getBoolean(ANDROID_AUTOFILL,true));gecko.setVisibility(View.INVISIBLE);content.addView(gecko,new FrameLayout.LayoutParams(-1,-1));
      pullIndicator=new PullRefreshIndicator();content.addView(pullIndicator,new FrameLayout.LayoutParams(dp(36),dp(36),Gravity.TOP|Gravity.CENTER_HORIZONTAL));
      bottomChromeSlot=new FrameLayout(this);bottomChromeSlot.setClipChildren(true);bottomChromeSlot.setClipToPadding(true);
      // Avoid a moving elevation shadow over the live Gecko surface. A static
      // hairline keeps the boundary visible without an extra dynamic shadow.
      bottomChromeSlot.setBackgroundColor(BG);
      chromeArea.addView(bottomChromeSlot,new FrameLayout.LayoutParams(-1,dp(60),Gravity.BOTTOM));
      bottom=row();bottom.setPadding(dp(5),0,dp(5),0);bottom.setBackgroundColor(BG);
      bottomChromeSlot.addView(bottom,new FrameLayout.LayoutParams(-1,dp(60),Gravity.TOP));
      View bottomRule=new View(this);bottomRule.setBackgroundColor(PopupStyle.LINE);
      bottomRule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      bottomChromeSlot.addView(bottomRule,new FrameLayout.LayoutParams(-1,Math.max(1,dp(1)),Gravity.TOP));
      back=navButton("back","뒤로",()->backPage());forward=navButton("forward","앞으로",()->{if(active!=null&&active.forward&&active.session.isOpen()){active.dnsAttempt.complete();active.session.goForward();}});
      homeButton=navButton("home","홈",()->home());tabsButton=navButton("tabs","탭 목록",()->showTabs());tabsButton.setText("1");tabsButton.setOnLongClickListener(v->{hideKey();if(tabs.size()<12){v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);createTab(true,true);}else toast("최대 12개 탭");return true;});menuButton=navButton("menu","메뉴",()->menu());
      root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)scheduleResizeUi();});
      refreshResponsiveLayout();
    }
    private void bars(boolean full){if(Build.VERSION.SDK_INT>=30){WindowInsetsController c=getWindow().getInsetsController();if(c!=null){if(full){c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);c.hide(WindowInsets.Type.systemBars());}else{c.show(WindowInsets.Type.systemBars());c.setSystemBarsAppearance(WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);}}}else getWindow().getDecorView().setSystemUiVisibility(full?5894:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);if(!full)applyStatusAppearance();root.requestApplyInsets();}
    // Retain native cursor, selection and long-press handling. A completed short tap
    // explicitly opens the IME even if TextView's editor consumed the click.
    private final class AddressEditor extends EditText {
      private float downX,downY;
      private long downTime;
      private boolean shortTap;
      AddressEditor(){super(MainActivity.this);}
      @Override public boolean onTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
          shortTap=event.getPointerCount()==1;downX=event.getX();downY=event.getY();downTime=event.getEventTime();
        }else if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN){
          shortTap=false;
        }else if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
          int slop=ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
          if(Math.abs(event.getX()-downX)>slop||Math.abs(event.getY()-downY)>slop)shortTap=false;
        }
        boolean tap=action==MotionEvent.ACTION_UP&&shortTap
          &&event.getEventTime()-downTime<ViewConfiguration.getLongPressTimeout();
        if(action==MotionEvent.ACTION_UP)shortTap=false;
        boolean handled=super.onTouchEvent(event);
        if(tap)openAddressKeyboard();
        return handled;
      }
    }
    private void cancelAddressImeRequest(){
      addressImeAttempts=0;handler.removeCallbacks(addressImeRequest);
    }
    private void openAddressKeyboard(){
      if(closing||clearingBrowsingData||!foreground||fullscreen||address==null
        ||!address.isShown()||!address.hasWindowFocus())return;
      if(!address.hasFocus()&&!address.requestFocus())return;
      // Coalesce the normal click and the explicit short-tap callback.
      if(addressImeAttempts>0)return;
      resetScrollChrome();
      addressImeAttempts=3;handler.post(addressImeRequest);
    }
    private void showAddressImeIfFocused(){
      if(addressImeAttempts<=0||closing||clearingBrowsingData||!foreground||fullscreen||address==null
        ||!address.isAttachedToWindow()||!address.isShown()||!address.hasFocus()||!address.hasWindowFocus()){
        cancelAddressImeRequest();return;
      }
      InputMethodManager keyboard=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
      if(keyboard==null){cancelAddressImeRequest();return;}
      boolean served=keyboard.isActive(address);
      if(Build.VERSION.SDK_INT>=30&&imeVisible&&served){cancelAddressImeRequest();return;}
      // Gecko may still be the served editor for the first frame after a focus
      // change. Reconnect the native address input instead of showing Gecko's IME.
      if(!served)keyboard.restartInput(address);
      boolean accepted=keyboard.showSoftInput(address,InputMethodManager.SHOW_IMPLICIT);
      if(Build.VERSION.SDK_INT>=30){
        WindowInsetsController controller=address.getWindowInsetsController();
        if(controller!=null)controller.show(WindowInsets.Type.ime());
      }else if(accepted&&keyboard.isActive(address)){cancelAddressImeRequest();return;}
      // The insets callback confirms a visible keyboard on Android 11+. Retry only
      // within this one tap and stop after a small bounded number of attempts.
      if(--addressImeAttempts>0)handler.postDelayed(addressImeRequest,110L);
    }
    private void hideKey(){
      cancelAddressImeRequest();
      InputMethodManager keyboard=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
      if(keyboard!=null)keyboard.hideSoftInputFromWindow(address.getWindowToken(),0);
      address.clearFocus();if(homeSearch!=null)homeSearch.clearFocus();root.requestFocus();
    }
    private void setupExtensions(){
      WebExtensionController ctl=runtime.getWebExtensionController();
      removeRetiredExtension(ctl);
      for(int i=0;i<EXT_PATH.length;i++){
        final int n=i;
        try{ctl.ensureBuiltIn("resource://android/assets/"+EXT_PATH[n]+"/",EXT_ID[n]).accept(e->runOnUiThread(()->{
          if(closing)return;
          if(e==null||e.metaData==null){extensionPrepareFailed(n);return;}
          extensions[n]=e;
          bindExtension(e);
          applyExtension(n);
        }),err->runOnUiThread(()->extensionPrepareFailed(n)));}
        catch(RuntimeException e){extensionPrepareFailed(n);}
      }
    }
    // Upgrades retain the Gecko profile. Remove only the retired first-party
    // extension, never uBlock or the user's other extension data.
    private void removeRetiredExtension(WebExtensionController ctl){
      handler.postDelayed(()->finishRetiredExtensionCleanup(false),8000);
      try{ctl.list().accept(all->runOnUiThread(()->{
        if(closing)return;
        if(all!=null)for(WebExtension e:all)if(e!=null&&RETIRED_FILTER_ID.equals(e.id)){
          try{ctl.uninstall(e).accept(ignored->runOnUiThread(()->finishRetiredExtensionCleanup(true)),
            error->runOnUiThread(()->disableRetiredExtension(ctl,e)));}
          catch(RuntimeException error){disableRetiredExtension(ctl,e);}
          return;
        }
        finishRetiredExtensionCleanup(all!=null);
      }),error->runOnUiThread(()->finishRetiredExtensionCleanup(false)));}
      catch(RuntimeException error){finishRetiredExtensionCleanup(false);}
    }
    private void disableRetiredExtension(WebExtensionController ctl,WebExtension e){
      if(closing)return;
      try{ctl.disable(e,WebExtensionController.EnableSource.USER).accept(disabled->runOnUiThread(()->
        finishRetiredExtensionCleanup(disabled!=null&&disabled.metaData!=null&&!disabled.metaData.enabled)),
        error->runOnUiThread(()->finishRetiredExtensionCleanup(false)));}
      catch(RuntimeException error){finishRetiredExtensionCleanup(false);}
    }
    private void finishRetiredExtensionCleanup(boolean ok){
      if(closing||!retiredExtensionCleanupBusy)return;
      retiredExtensionCleanupBusy=false;
      if(!ok)toast("이전 전용 확장 정리를 확인하지 못했습니다. 앱을 다시 시작하면 재시도합니다.");
      resumePending();
    }
    private void extensionPrepareFailed(int i){
      if(closing)return;
      extBusy[i]=false;refreshSettingSwitch(i);sync();
      resumePending();toast(labelsForExtension(i)+" 준비 실패");
    }
    private void setupOfflineCapture(){
      runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/offline-capture/",OfflineCapture.ID).accept(e->runOnUiThread(()->{
        if(closing)return;captureExtension=e;offlineCapture.setExtension(e);for(Tab t:tabs){offlineCapture.bind(t.session);bindSiteIcon(t);}captureBusy=false;resumePending();
      }),err->runOnUiThread(()->{if(closing)return;captureBusy=false;resumePending();}));
    }
    private void bindSiteIcon(Tab t){
      if(captureExtension==null)return;
      t.session.getWebExtensionController().setMessageDelegate(captureExtension,new WebExtension.MessageDelegate(){
        @Override public GeckoResult<Object> onMessage(String app,Object message,WebExtension.MessageSender sender){
          if(!"kary_site_icon".equals(app)||sender==null||sender.session!=t.session||!sender.isTopLevel()||!(message instanceof JSONObject))return GeckoResult.fromValue(false);
          JSONObject data=(JSONObject)message;
          String page=data.optString("url"),png=data.optString("png"),senderUrl=sender.url;
          if(!"icon".equals(data.optString("type"))||png.isEmpty()||png.length()>SiteIconPolicy.MAX_BASE64||!SiteIconPolicy.sameDocument(page,senderUrl))return GeckoResult.fromValue(false);
          runOnUiThread(()->{
            if(!liveTab(t)||t.home||t.deferred||t.pendingUrl!=null||!SiteIconPolicy.sameDocument(page,t.url))return;
            try{
              byte[] raw=android.util.Base64.decode(png,android.util.Base64.NO_WRAP);
              if(!SiteIconPolicy.validPng(raw))return;
              Bitmap decoded=BitmapFactory.decodeByteArray(raw,0,raw.length);
              if(decoded==null||decoded.getWidth()>SiteIconPolicy.MAX_SIDE||decoded.getHeight()>SiteIconPolicy.MAX_SIDE)return;
              t.siteIcon=decoded;t.siteIconPage=page;t.siteIconPng=png;refreshTabletTabs();
              if(!t.privateMode)rememberBookmarkIcon(page,png,decoded);
            }catch(RuntimeException ignored){}
          });
          return GeckoResult.fromValue(true);
        }
      },"kary_site_icon");
      t.session.getWebExtensionController().setMessageDelegate(captureExtension,new WebExtension.MessageDelegate(){
        @Override public GeckoResult<Object> onMessage(String app,Object message,WebExtension.MessageSender sender){
          if(!"kary_site_theme".equals(app)||sender==null||sender.session!=t.session||!sender.isTopLevel()||!(message instanceof JSONObject))return GeckoResult.fromValue(false);
          JSONObject data=(JSONObject)message;
          String page=data.optString("url"),raw=data.optString("color");
          Integer color=PhoneThemePolicy.parse(raw);
          if(!"theme".equals(data.optString("type"))||(!raw.isEmpty()&&color==null)||!SiteIconPolicy.sameDocument(page,sender.url))return GeckoResult.fromValue(false);
          runOnUiThread(()->{
            if(!liveTab(t)||t.privateMode||t.home||t.deferred||t.recovery.lost()||t.pendingUrl!=null||!SiteIconPolicy.sameDocument(page,t.url))return;
            t.themePage=page;t.themeColor=color;
            if(t==active)applyPhoneTheme();
          });
          return GeckoResult.fromValue(true);
        }
      },"kary_site_theme");
    }
    private void bindExtension(WebExtension e){
      e.setTabDelegate(new WebExtension.TabDelegate(){
        @Override public GeckoResult<GeckoSession> onNewTab(WebExtension ext,WebExtension.CreateTabDetails details){if(closing||clearingBrowsingData||prefs.getBoolean(RESET_PENDING,false)||tabs.size()>=12)return null;Tab t=createTab(false,false,active!=null&&active.privateMode);t.home=false;if(details.url!=null)t.url=details.url;if(!Boolean.FALSE.equals(details.active))handler.post(()->select(t));return GeckoResult.fromValue(t.session);}
      });
      for(Tab t:tabs)bindTabExtension(t,e);
    }
    private void bindTabExtension(Tab t,WebExtension e){t.session.getWebExtensionController().setTabDelegate(e,new WebExtension.SessionTabDelegate(){
      @Override public GeckoResult<AllowOrDeny> onCloseTab(WebExtension x,GeckoSession s){handler.post(()->closeTab(t));return GeckoResult.fromValue(AllowOrDeny.ALLOW);}
      @Override public GeckoResult<AllowOrDeny> onUpdateTab(WebExtension x,GeckoSession s,WebExtension.UpdateTabDetails d){if(Boolean.TRUE.equals(d.active))handler.post(()->select(t));return GeckoResult.fromValue(AllowOrDeny.ALLOW);}
    });}
    private String labelsForExtension(int i){return i==0?"광고 차단":"백그라운드 재생";}
    private String extensionPref(int i){return i==0?"adblock":"background";}
    private boolean extensionTarget(int i){return desired[i];}
    private boolean extensionsBusyFor(String url){return extBusy[0]||extBusy[1]||retiredExtensionCleanupBusy;}
    private void refreshSettingSwitch(int i){
      if(settingSwitches==null||settingSwitches[i]==null)return;
      Switch sw=settingSwitches[i];
      boolean ready=extensions[i]!=null&&extensions[i].metaData!=null;
      syncingSettingSwitches=true;
      try{
        boolean actual=ready&&extensions[i].metaData.enabled;
        sw.setChecked(extBusy[i]?extensionTarget(i):actual);
        sw.setEnabled(ready&&!extBusy[i]);
      }finally{syncingSettingSwitches=false;}
    }
    private void updateBackgroundPlaybackSetting(){
      if(!desired[1]){
        if(mediaOwner!=null&&mediaOwner.media!=null&&(mediaOwner!=active||!foreground))try{mediaOwner.media.pause();}catch(RuntimeException ignored){}
        PlaybackService.clear(this);
      }else if(mediaOwner!=null&&mediaOwner.media!=null&&mediaOwner.playing)PlaybackService.update(this,mediaOwner.media,mediaLabel(mediaOwner),true,foreground);
    }
    private void requestExtensionSetting(int i,boolean enabled){
      if(syncingSettingSwitches||closing)return;
      if(extBusy[i]||extensions[i]==null||extensions[i].metaData==null){refreshSettingSwitch(i);return;}
      if(desired[i]==enabled&&extensions[i].metaData.enabled==enabled)return;
      desired[i]=enabled;prefs.edit().putBoolean(extensionPref(i),enabled).apply();
      if(i==1)updateBackgroundPlaybackSetting();
      applyExtension(i);
    }
    private void extensionApplyFailed(int i,WebExtension previous){
      if(closing)return;
      extBusy[i]=false;
      // Restore the last confirmed engine state rather than leaving a misleading switch.
      if(previous!=null&&previous.metaData!=null){
        desired[i]=previous.metaData.enabled;prefs.edit().putBoolean(extensionPref(i),desired[i]).apply();
        if(i==1)updateBackgroundPlaybackSetting();
      }
      refreshSettingSwitch(i);sync();
      resumePending();toast(labelsForExtension(i)+" 설정을 적용하지 못했습니다.");
    }
    private void applyExtension(int i){
      WebExtension e=extensions[i];
      if(e==null){extBusy[i]=false;refreshSettingSwitch(i);sync();resumePending();return;}
      extBusy[i]=true;refreshSettingSwitch(i);sync();
      boolean target=extensionTarget(i);
      if(e.metaData!=null&&e.metaData.enabled==target){extBusy[i]=false;refreshSettingSwitch(i);sync();resumePending();return;}
      WebExtensionController ctl=runtime.getWebExtensionController();
      try{
        (target?ctl.enable(e,WebExtensionController.EnableSource.USER):ctl.disable(e,WebExtensionController.EnableSource.USER)).accept(x->runOnUiThread(()->{
          if(closing)return;
          if(x==null||x.metaData==null){extensionApplyFailed(i,e);return;}
          extensions[i]=x;bindExtension(x);extBusy[i]=false;
          if(x.metaData.enabled!=target){extensionApplyFailed(i,x);return;}
          if(extensionTarget(i)!=target){applyExtension(i);return;}
          refreshSettingSwitch(i);sync();resumePending();
        }),err->runOnUiThread(()->extensionApplyFailed(i,e)));
      }catch(RuntimeException err){extensionApplyFailed(i,e);}
    }
    private boolean liveTab(Tab t){return TabSessionBinding.isLive(closing,clearingBrowsingData,tabs,t);}
    private void resumePending(){
      if(extensionsBusyFor(null)||captureBusy||closing||clearingBrowsingData||prefs.getBoolean(RESET_PENDING,false))return;
      for(Tab t:new ArrayList<>(tabs)){
        if(t.recovery.lost()||!TabSessionBinding.shouldResume(t.deferred,t.pendingUrl))continue;
        String u=t.pendingUrl;if(extensionsBusyFor(u))continue;
        if(t==active)go(u);
        else if(t.session.isOpen()){
          t.pendingUrl=null;t.home=false;t.url=u;t.title=u;t.progress=1;t.thumbnail=null;t.thumbnailUrl="";t.previewGeneration++;
          t.dnsAttempt.begin(u,dnsPolicy.active,true);t.session.loadUri(u);
        }
      }
      if(liveTab(active)&&active.recovery.lost()){
        if(BrowserRules.webUrl(active.pendingUrl)&&!active.deferred)active.home=false;
        recoverLostTab(active,false);
      }
    }
    private Tab createTab(boolean open,boolean select){return createTab(open,select,false);}
    private Tab createTab(boolean open,boolean select,boolean privateMode){
      Tab t=new Tab(privateMode);tabs.add(t);
      sitePermissions.bind(t.session,()->liveTab(t)&&active==t&&!t.home&&!t.deferred&&t.secure&&foreground,()->t.url,()->t.navigationGeneration,privateMode);
      browserFiles.bind(t.session,()->liveTab(t)&&active==t&&!t.home&&!t.deferred,()->t.url,()->t.navigationGeneration);
      t.session.setNavigationDelegate(new GeckoSession.NavigationDelegate(){
        @Override public void onLocationChange(GeckoSession s,String url,List<GeckoSession.PermissionDelegate.ContentPermission> p,Boolean gesture){
          if(!liveTab(t)||t.recovery.lost()||url==null||!BrowserRules.engineUrl(url)||ignoreInitialBlank(t,url))return;
          if(BrowserRules.webUrl(url))finishRecoveryNavigation(t);
          if(!url.equals(t.url)){if(!SiteIconPolicy.sameDocument(t.url,url))t.clearTheme();t.secure=!t.secureOrigin.isEmpty()&&t.secureOrigin.equals(PrivacyRules.origin(url));t.navigationGeneration++;t.thumbnail=null;t.thumbnailUrl="";t.previewGeneration++;}
          t.url=url;if(!t.home){t.title=url;sync();persistTabs();}
        }
        @Override public void onCanGoBack(GeckoSession s,boolean value){if(!liveTab(t)||t.recovery.lost())return;t.back=value;sync();}
        @Override public void onCanGoForward(GeckoSession s,boolean value){if(!liveTab(t)||t.recovery.lost())return;t.forward=value;sync();}
        @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s,GeckoSession.NavigationDelegate.LoadRequest r){
          String u=r.uri;
          if(liveTab(t)&&BrowserRules.engineUrl(u)){
            if(appLinkForeground(t,s)){
              long now=SystemClock.uptimeMillis();
              String origin=appLinkOrigin(t,r.triggerUri);
              if(r.hasUserGesture&&!r.isRedirect&&!r.isDirectNavigation&&BrowserRules.bridgeHost(t.url).isEmpty())
                rememberFreshAppSource(t,now);
              if(t.appLinkGesture.allowWeb(u,origin,r.hasUserGesture,r.isRedirect,now)){
                if(!BrowserRules.bridgeHost(u).isEmpty()&&BrowserRules.bridgeHost(t.url).isEmpty())
                  rememberFreshAppSource(t,now);
                if(tryOpenVerifiedAppLink(t,u,now)||tryOpenTossOneLink(t,u,now))return GeckoResult.fromValue(AllowOrDeny.DENY);
                if(r.target==GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW)t.appLinkGesture.rememberNewWindow(u,now);
              }
            }
            if(BrowserRules.webUrl(u)&&r.target!=GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW)
              t.dnsAttempt.requested(u,dnsPolicy.active,r.isRedirect,r.isDirectNavigation,r.hasUserGesture);
            return null;
          }
          if(BrowserRules.externalLink(u))requestAppLink(t,s,u,r.hasUserGesture,r.triggerUri);
          return GeckoResult.fromValue(AllowOrDeny.DENY);
        }
        @Override public GeckoResult<AllowOrDeny> onSubframeLoadRequest(GeckoSession s,GeckoSession.NavigationDelegate.LoadRequest r){
          if(BrowserRules.externalLink(r.uri)){
            // Some payment/login buttons navigate a child frame. Require a
            // recent real gesture; never launch an unsolicited app.
            requestAppLink(t,s,r.uri,r.hasUserGesture,r.triggerUri);
            return GeckoResult.fromValue(AllowOrDeny.DENY);
          }
          // Toss sometimes uses a hidden frame to hand off an HTTPS app link.
          // Never offer arbitrary iframe URLs to the OS; restrict to Toss hosts
          // on the visible Toss page and to the bounded user-initiated chain.
          if(appLinkForeground(t,s)&&BrowserRules.tossHost(t.url)&&BrowserRules.tossHost(r.uri)){
            long now=SystemClock.uptimeMillis();
            if(t.appLinkGesture.allowWeb(r.uri,appLinkOrigin(t,r.triggerUri),r.hasUserGesture,r.isRedirect,now)
              &&(tryOpenVerifiedAppLink(t,r.uri,now)||tryOpenTossOneLink(t,r.uri,now)))
              return GeckoResult.fromValue(AllowOrDeny.DENY);
          }
          return null; // Preserve normal Gecko subframe/web behavior.
        }
        @Override public GeckoResult<String> onLoadError(GeckoSession s,String uri,WebRequestError error){
          if(BrowserRules.externalLink(uri)){
            if(error!=null&&error.code==WebRequestError.ERROR_UNKNOWN_PROTOCOL)requestAppLink(t,s,uri,false,null);
            return GeckoResult.fromValue(null); // Do not replace the existing document with an app-link error page.
          }
          if(liveTab(t)&&!t.recovery.lost()&&BrowserRules.webUrl(uri))finishRecoveryNavigation(t);
          handleDnsFailure(t,s,uri,error);
          return null; // Keep Gecko's normal failure/security policy; never add certificate exceptions.
        }
        @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession s,String url){
          if(BrowserRules.externalLink(url)){requestAppLink(t,s,url,false,null);return null;}
          if(!liveTab(t)||tabs.size()>=12||!BrowserRules.webUrl(url))return null;
          Tab child=createTab(false,false,t.privateMode);child.home=false;child.url=url;child.linkOpener=t;
          if(appLinkForeground(t,s))t.appLinkGesture.transferTo(child.appLinkGesture,url,SystemClock.uptimeMillis());
          handler.post(()->{if(liveTab(child))select(child);});return GeckoResult.fromValue(child.session);
        }
      });
      t.session.setContentDelegate(new GeckoSession.ContentDelegate(){
        @Override public void onCloseRequest(GeckoSession s){
          // A linked popup may close itself; never let ordinary pages close unrelated tabs.
          if(liveTab(t)&&linkedOpener(t)!=null)handler.post(()->{if(liveTab(t))closeTab(t);});
        }
        @Override public void onTitleChange(GeckoSession s,String value){if(liveTab(t)&&!t.recovery.lost()&&!t.waitingRecoveryPage&&value!=null&&!value.isEmpty()){t.title=value;persistTabs();}}
        @Override public void onFullScreen(GeckoSession s,boolean full){if(liveTab(t)&&t==active)setFull(full);}
        @Override public void onExternalResponse(GeckoSession s,WebResponse response){browserFiles.download(response,()->liveTab(t)&&active==t&&foreground);}
        @Override public void onCrash(GeckoSession s){onTabEngineLost(t,s);}
        @Override public void onKill(GeckoSession s){onTabEngineLost(t,s);}
      });
      t.session.setScrollDelegate(new GeckoSession.ScrollDelegate(){
        @Override public void onScrollChanged(GeckoSession s,int x,int y){
          if(!liveTab(t)||t.recovery.lost())return;
          t.scrollY=y;
          if(t!=active||gecko==null||gecko.getSession()!=s)return;
          // The scroll delegate also reports viewport changes and restored offsets.
          // Pull-to-refresh uses Gecko's gesture hit-test, not this cached position.
          if(scrollChrome.update(y,canAutoHideChrome(t),SystemClock.uptimeMillis()))applyChromeVisibility(true);
        }
      });
      t.session.setProgressDelegate(new GeckoSession.ProgressDelegate(){
        @Override public void onPageStart(GeckoSession s,String u){
          if(!liveTab(t)||t.recovery.lost()||(u!=null&&!BrowserRules.engineUrl(u))||ignoreInitialBlank(t,u))return;
          if(BrowserRules.webUrl(u))finishRecoveryNavigation(t);
          t.clearTheme();t.wasOpened=true;t.scrollY=0;t.secure=false;t.secureOrigin="";t.navigationGeneration++;
          if(t==active){displayGeneration++;gecko.cancelPull();resetScrollChrome();}
          t.progress=1;t.dnsAttempt.started(u,dnsPolicy.active);if(u!=null)t.url=u;sync();
        }
        @Override public void onSecurityChange(GeckoSession s,GeckoSession.ProgressDelegate.SecurityInformation info){if(liveTab(t)){t.secureOrigin=info.isSecure&&!info.isException&&info.mixedModeActive!=GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED&&info.mixedModePassive!=GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED?PrivacyRules.origin(info.origin):"";t.secure=t.secureOrigin.startsWith("https://")&&t.secureOrigin.equals(PrivacyRules.origin(t.url));sync();}}
        @Override public void onProgressChange(GeckoSession s,int p){if(!liveTab(t)||t.recovery.lost()||t.waitingRecoveryPage)return;t.progress=p;sync();}
        @Override public void onPageStop(GeckoSession s,boolean success){
          if(!liveTab(t)||t.recovery.lost()||t.waitingRecoveryPage||t.pendingUrl!=null)return;
          if(!success){t.clearTheme();t.secure=false;t.secureOrigin="";}t.progress=100;gecko.stopPullLoading(t);if(success)t.dnsAttempt.complete();
          if(success&&!t.home&&BrowserRules.webUrl(t.url)){
            record(history,"history",t);handler.postDelayed(()->captureTabPreview(t),450);
          }
          sync();
          if(t.verifyAfterLoad){
            t.verifyAfterLoad=false;
            if(t==active&&foregroundReady())scheduleDisplayCheck(t);
          }
        }
        @Override public void onSessionStateChange(GeckoSession s,GeckoSession.SessionState state){
          if(liveTab(t)&&!t.recovery.lost()&&!t.home&&!t.deferred&&stateMatchesUrl(state,t.url)){
            try{t.lastSessionState=new GeckoSession.SessionState(state);}catch(RuntimeException ignored){}
          }
        }
      });
      t.session.setMediaSessionDelegate(new MediaSession.Delegate(){
        @Override public void onActivated(GeckoSession s,MediaSession m){if(liveTab(t))t.media=m;}
        @Override public void onMetadata(GeckoSession s,MediaSession m,MediaSession.Metadata meta){if(!liveTab(t))return;t.mediaTitle=meta.title;if(t==mediaOwner&&desired[1])PlaybackService.update(MainActivity.this,m,mediaLabel(t),t.playing,foreground);}
        @Override public void onPlay(GeckoSession s,MediaSession m){if(!liveTab(t)){try{m.stop();}catch(RuntimeException ignored){}return;}t.media=m;t.playing=true;if(mediaOwner!=null&&mediaOwner!=t&&mediaOwner.media!=null)mediaOwner.media.pause();mediaOwner=t;if(desired[1])PlaybackService.update(MainActivity.this,m,mediaLabel(t),true,foreground);}
        @Override public void onPause(GeckoSession s,MediaSession m){if(!liveTab(t))return;t.playing=false;if(t==mediaOwner&&desired[1])PlaybackService.update(MainActivity.this,m,mediaLabel(t),false,foreground);}
        @Override public void onStop(GeckoSession s,MediaSession m){clearMedia(t);}
        @Override public void onDeactivated(GeckoSession s,MediaSession m){clearMedia(t);}
      });
      for(int i=0;i<EXT_PATH.length;i++)if(extensions[i]!=null)bindTabExtension(t,extensions[i]);
      offlineCapture.bind(t.session);bindSiteIcon(t);
      if(open){t.session.open(runtime);t.wasOpened=true;}
      if(select&&open){t.home=false;t.url=homeUrl;t.title=shortcutName(homeUrl);t.progress=1;select(t);if(extensionsBusyFor(homeUrl)||captureBusy)t.pendingUrl=homeUrl;else go(homeUrl);}
      else if(select)select(t);else sync();persistTabs();return t;
    }
    // Android app links are not browser documents. Keep the current Gecko tab,
    // and rebuild a minimal BROWSABLE intent rather than trusting URI extras.
    private boolean appLinkForeground(Tab t,GeckoSession session){
      return foregroundReady()&&liveTab(t)&&active==t&&t.session==session&&session.isOpen()&&gecko.getSession()==session;
    }
    private String appLinkOrigin(Tab t,String trigger){
      // Trust the bridge only while its document remains the current top-level page.
      // During initial navigation Gecko may report the bridge as the trigger first.
      if(!BrowserRules.bridgeHost(t.url).isEmpty())return t.url;
      if(BrowserRules.tossHost(t.url))return trigger==null||BrowserRules.tossHost(trigger)?t.url:trigger;
      return trigger!=null&&!BrowserRules.tossHost(trigger)?trigger:t.url;
    }
    private Tab linkedOpener(Tab t){
      Tab p=t==null?null:t.linkOpener;
      return p!=null&&p!=t&&liveTab(p)&&p.privateMode==t.privateMode?p:null;
    }
    private void rememberAppSource(Tab t,long now){
      if(!liveTab(t)||!BrowserRules.webUrl(t.url))return;
      t.appSourceUrl=t.url;t.appSourceAt=now;
      t.appSourceState=stateMatchesUrl(t.lastSessionState,t.url)?t.lastSessionState:null;
      t.appSourceIndex=t.appSourceState==null?-1:t.appSourceState.getCurrentIndex();
    }
    private void rememberFreshAppSource(Tab t,long now){
      // A chain can keep reporting a user gesture across redirects. Do not
      // replace its actual touch origin with an intermediate app-link page.
      if(t.appSourceAt<0||now<t.appSourceAt||now-t.appSourceAt>20000L)rememberAppSource(t,now);
    }
    private void startLinkedApp(Tab t,Intent target,long now){
      LinkedAppReturn previous=linkedAppReturn;
      LinkedAppReturn pending=new LinkedAppReturn(t,now);
      linkedAppReturn=pending;
      try{
        // Standard Activity launch keeps the caller beneath the destination whenever
        // the destination's own launchMode permits it. Keep the verified-link flags.
        startActivity(target);
      }catch(RuntimeException e){if(linkedAppReturn==pending)linkedAppReturn=previous;throw e;}
      t.clearAppSource();
    }
    private boolean tryOpenVerifiedAppLink(Tab t,String url,long now){
      if(Build.VERSION.SDK_INT<30)return false;
      Intent target=new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER|Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT);
      try{
        startLinkedApp(t,target,now);t.appLinkGesture.launched(now);return true;
      }catch(ActivityNotFoundException|SecurityException e){return false;}
    }
    // Called after the destination app actually took focus and KARY regained it.
    private boolean restoreLinkedAppReturn(){
      LinkedAppReturn r=linkedAppReturn;
      if(r==null||!r.left||r.restoring)return false;
      if(!liveTab(r.from)||active!=r.from){linkedAppReturn=null;return false;}
      if(r.opener!=null&&linkedOpener(r.from)==r.opener){
        linkedAppReturn=null;closeTab(r.from);return true;
      }
      r.restoring=true;r.returnGeneration=r.from.navigationGeneration;
      finishLinkedAppReturn(r,0);return false;
    }
    private void finishLinkedAppReturn(LinkedAppReturn r,int attempt){
      if(linkedAppReturn!=r)return;
      Tab t=r.from;
      if(!foregroundReady()||!liveTab(t)||active!=t||!t.session.isOpen()
         ||t.navigationGeneration!=r.returnGeneration||!BrowserRules.webUrl(r.source)){
        linkedAppReturn=null;return;
      }
      if(r.source.equals(t.url)){linkedAppReturn=null;return;}
      GeckoSession.SessionState state=t.lastSessionState;
      if(stateMatchesUrl(state,t.url)){
        try{
          ArrayList<String> entries=new ArrayList<>();
          int current=state.getCurrentIndex();
          for(int i=0;i<=current;i++)entries.add(state.get(i).getUri());
          int index=TabSessionBinding.previousHistoryIndex(entries,current,r.sourceIndex,r.source);
          if(index>=0){
            t.dnsAttempt.complete();t.session.gotoHistoryIndex(index);linkedAppReturn=null;return;
          }
        }catch(RuntimeException ignored){}
      }
      // The session-state callback can lag a redirect. Retry without reloading first.
      if(attempt<3){handler.postDelayed(()->finishLinkedAppReturn(r,attempt+1),250L);return;}
      linkedAppReturn=null;
      // A redirect can replace the origin in history. Restore only the actual
      // previously captured document; a normal back operation never reloads it.
      try{
        t.dnsAttempt.complete();
        if(stateMatchesUrl(r.sourceState,r.source))t.session.restoreState(r.sourceState);
        else t.session.loadUri(r.source);
      }catch(RuntimeException ignored){}
    }
    private static final String TOSS_PACKAGE="viva.republica.toss";
    private boolean tryOpenTossOneLink(Tab t,String url,long now){
      String destination=BrowserRules.tossOneLinkDestination(url);
      if(destination.isEmpty())return false;
      Intent target=new Intent(Intent.ACTION_VIEW,Uri.parse(destination)).addCategory(Intent.CATEGORY_BROWSABLE)
        .setPackage(TOSS_PACKAGE);
      try{startLinkedApp(t,target,now);t.appLinkGesture.launched(now);return true;}
      catch(ActivityNotFoundException|SecurityException e){return false;}
    }
    private void requestAppLink(Tab t,GeckoSession session,String url,boolean userGesture,String trigger){
      if(!appLinkForeground(t,session))return;
      final Intent target;
      try{
        if("intent".equals(BrowserRules.scheme(url))){
          Intent parsed=Intent.parseUri(url,Intent.URI_INTENT_SCHEME);
          Uri data=parsed.getData();String pkg=parsed.getPackage();
          if(pkg!=null&&(!pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")||getPackageName().equals(pkg)))return;
          if(data==null||!BrowserRules.safeIntentData(data.toString(),pkg!=null))return;
          target=new Intent(Intent.ACTION_VIEW,data).addCategory(Intent.CATEGORY_BROWSABLE);
          if(pkg!=null)target.setPackage(pkg);
        }else{
          target=new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
        }
        if(BrowserRules.tossScheme(target.getDataString())){
          if(target.getPackage()!=null&&!TOSS_PACKAGE.equals(target.getPackage()))return;
          target.setPackage(TOSS_PACKAGE);
        }
      }catch(RuntimeException|java.net.URISyntaxException e){return;}
      // GeckoView navigation delegates are @UiThread. Dispatch here, before
      // Gecko changes the tab URL or starts an app-store/web fallback.
      // Only the sanitized data may authorize a delayed native handoff.
      String data=target.getDataString();
      String gateUri=BrowserRules.externalLink(data)?data:url;
      long now=SystemClock.uptimeMillis();
      if(!t.appLinkGesture.claim(gateUri,appLinkOrigin(t,trigger),userGesture,now))return;
      if(userGesture&&BrowserRules.bridgeHost(t.url).isEmpty())rememberFreshAppSource(t,now);
      try{startLinkedApp(t,target,now);}
      catch(ActivityNotFoundException e){toast("연결할 앱이 설치되어 있지 않습니다.");}
      catch(SecurityException e){toast("안전하게 연결할 수 없는 앱 주소입니다.");}
    }
    private boolean ignoreInitialBlank(Tab t,String url){
      return ("about:blank".equals(url)&&(t.pendingUrl!=null||t.waitingRecoveryPage))
        ||(t.waitingRecoveryPage&&!BrowserRules.webUrl(url));
    }
    private boolean stateMatchesUrl(GeckoSession.SessionState state,String url){
      if(state==null||!BrowserRules.webUrl(url))return false;
      try{
        int i=state.getCurrentIndex();
        return i>=0&&i<state.size()&&url.equals(state.get(i).getUri());
      }catch(RuntimeException e){return false;}
    }
    private boolean foregroundReady(){
      return !closing&&!clearingBrowsingData&&!prefs.getBoolean(RESET_PENDING,false)
        &&foregroundDisplay.ready(foreground,hasWindowFocus(),tabsDialog!=null);
    }
    // Gecko closes the native content session before calling either delegate.
    // Preserve the tab and its last known URL instead of closing it or leaving a dead view.
    private void onTabEngineLost(Tab t,GeckoSession session){
      if(!liveTab(t)||t.session!=session||session.isOpen()||t.recovery.lost())return;
      if(t.waitingRecoveryPage)t.lastSessionState=null; // a failed state restore must not be replayed
      t.clearTheme();t.recovery.markLost();finishRecoveryNavigation(t);t.verifyAfterLoad=false;
      if(BrowserRules.webUrl(t.pendingUrl)&&!t.deferred)t.home=false;
      t.progress=100;t.back=false;t.forward=false;
      t.dnsAttempt.complete();clearMedia(t);
      if(t==active){
        displayGeneration++;gecko.resetPullVisual();if(fullscreen)setFull(false);resetScrollChrome();
        if(gecko.getSession()==session)bindTabDisplay(null,true);
        if(!t.home&&!t.deferred)showEngineRecoveryPanel(t);
        handler.post(()->{if(t==active&&foregroundReady())recoverLostTab(t,false);});
      }
      sync();persistTabs();
    }
    private void showEngineRecoveryPanel(Tab t){
      removeHomePanel();
      LinearLayout panel=column();panel.setGravity(Gravity.CENTER);panel.setPadding(dp(28),dp(20),dp(28),dp(20));panel.setBackgroundColor(BG);
      TextView title=text(BrowserRules.siteName(t.pendingUrl!=null?t.pendingUrl:t.url,t.title),20,INK);
      title.setMaxLines(2);title.setTypeface(null,Typeface.BOLD);panel.addView(title,new LinearLayout.LayoutParams(-1,-2));
      panel.addView(action("페이지 다시 연결",true,()->recoverLostTab(t,true)),new LinearLayout.LayoutParams(dp(180),dp(48)));
      homePanel=panel;content.addView(homePanel,new FrameLayout.LayoutParams(-1,-1));
    }
    // Only when the engine is actually gone do we restore its session state
    // (or reopen the URL). A live tab is never navigated during foreground return.
    private boolean recoverLostTab(Tab t,boolean manual){
      if(!liveTab(t)||active!=t||t.home||t.deferred||!t.recovery.lost()||!foregroundReady())return false;
      String url=t.pendingUrl!=null?t.pendingUrl:t.url;
      if(!BrowserRules.webUrl(url)){
        if(manual)go(homeUrl);
        return false;
      }
      if(extensionsBusyFor(url)||captureBusy)return false;
      if(!t.recovery.begin(SystemClock.uptimeMillis(),manual))return false;
      GeckoSession.SessionState state=t.pendingUrl==null&&stateMatchesUrl(t.lastSessionState,url)?t.lastSessionState:null;
      try{
        if(gecko.getSession()==t.session)bindTabDisplay(null,true);
        t.waitingRecoveryPage=true;t.verifyAfterLoad=true;t.url=url;t.progress=1;
        if(!t.session.isOpen())t.session.open(runtime);
        t.wasOpened=true;t.recovery.opened();t.pendingUrl=null;
        t.dnsAttempt.begin(url,dnsPolicy.active,state==null);
        select(t,true);
        t.restoreWatchdog.begin(state!=null);
        if(state!=null){
          try{t.session.restoreState(state);}
          catch(RuntimeException e){
            // A synchronous state-restore rejection can use the saved web URL immediately.
            t.lastSessionState=null;t.restoreWatchdog.begin(false);
            t.dnsAttempt.begin(url,dnsPolicy.active,true);t.session.loadUri(url);
          }
        }else t.session.loadUri(url);
        armRecoveryWatchdog(t);sync();persistTabs();return true;
      }catch(RuntimeException e){
        android.util.Log.w("KaryBrowser","Unable to recover terminated content session",e);
        if(gecko.getSession()==t.session)bindTabDisplay(null,true);
        t.lastSessionState=null;t.recovery.markLost();finishRecoveryNavigation(t);t.verifyAfterLoad=false;t.progress=100;t.url=url;
        try{if(t.session.isOpen())t.session.close();}catch(RuntimeException ignored){}
        showEngineRecoveryPanel(t);sync();persistTabs();
        if(manual)toast("페이지를 다시 연결할 수 없습니다.");
        return false;
      }
    }
    private void finishRecoveryNavigation(Tab t){
      t.waitingRecoveryPage=false;t.restoreWatchdog.finish();
    }
    // Only a reopened engine without a navigation callback can use the bounded
    // URL fallback. Never automatically reload a live or already navigating page.
    private void armRecoveryWatchdog(Tab t){
      if(!foregroundReady()||!liveTab(t)||active!=t||!t.waitingRecoveryPage)return;
      final int token=t.restoreWatchdog.arm();
      if(token==0)return;
      final GeckoSession session=t.session;final String url=t.url;
      handler.postDelayed(()->{
        if(!liveTab(t)||active!=t||t.session!=session||!url.equals(t.url)||!t.waitingRecoveryPage
          ||!foregroundReady()||!session.isOpen()||t.recovery.lost())return;
        TabSessionBinding.RestoreWatchdog.Result result=t.restoreWatchdog.timeout(token);
        if(result==TabSessionBinding.RestoreWatchdog.Result.NONE)return;
        t.lastSessionState=null;
        if(result==TabSessionBinding.RestoreWatchdog.Result.FALLBACK){
          try{
            t.dnsAttempt.begin(url,dnsPolicy.active,true);
            session.loadUri(url);armRecoveryWatchdog(t);return;
          }catch(RuntimeException e){android.util.Log.w("KaryBrowser","Recovery URL fallback failed",e);}
        }
        // Preserve the tab and offer a manual retry rather than looping.
        finishRecoveryNavigation(t);t.verifyAfterLoad=false;t.recovery.markLost();
        t.progress=100;t.dnsAttempt.complete();clearMedia(t);
        if(gecko.getSession()==session)bindTabDisplay(null,true);
        try{if(session.isOpen())session.close();}catch(RuntimeException e){android.util.Log.w("KaryBrowser","Unable to close stalled recovery session",e);}
        showEngineRecoveryPanel(t);sync();persistTabs();
      },12000);
    }
    private int dnsMode(){switch(dnsPolicy.mode()){case STRICT:return GeckoRuntimeSettings.TRR_MODE_ONLY;case FALLBACK:return GeckoRuntimeSettings.TRR_MODE_FIRST;default:return GeckoRuntimeSettings.TRR_MODE_DISABLED;}}
    private int httpsMode(){return prefs.getBoolean("https_only",false)?GeckoRuntimeSettings.HTTPS_ONLY:GeckoRuntimeSettings.ALLOW_ALL;}
    private void applyDnsRuntime(){
      runtime.getSettings().setDohAutoselectEnabled(false)
        .setTrustedRecursiveResolverUri(dnsPolicy.active.endpoint).setTrustedRecursiveResolverMode(dnsMode());
    }
    private void saveDnsSettings(boolean enabled,boolean automatic,SecureDnsPolicy.Provider provider){
      dnsPolicy.configure(enabled,automatic,provider);
      for(Tab t:tabs)t.dnsAttempt.cancel(t.dnsAttempt.token);
      prefs.edit().putBoolean("secure_dns",enabled).putBoolean("dns_auto_retry",automatic)
        .putString("dns_provider",provider.name()).apply();
      applyDnsRuntime(); // No existing tab is navigated or reloaded.
    }
    private void handleDnsFailure(Tab t,GeckoSession session,String url,WebRequestError error){
      if(!liveTab(t)||t.session!=session||!session.isOpen()||t.home||t.deferred||t.pendingUrl!=null
        ||!dnsPolicy.enabled||!dnsPolicy.automatic||error==null||error.certificate!=null)return;
      boolean dnsError=error.code==WebRequestError.ERROR_UNKNOWN_HOST;
      boolean connectionError=error.code==WebRequestError.ERROR_CONNECTION_REFUSED||error.code==WebRequestError.ERROR_NET_TIMEOUT
        ||error.code==WebRequestError.ERROR_NET_RESET||error.code==WebRequestError.ERROR_NET_INTERRUPT;
      if(!dnsError&&!connectionError)return;
      SecureDnsPolicy.Attempt a=t.dnsAttempt;
      if(!a.reserve(url,dnsPolicy.active,dnsError,connectionError)){
        if(a.dispatched&&SecureDnsPolicy.sameUri(a.uri,url)&&t==active)toast("보안 DNS 재시도 후에도 연결할 수 없습니다.");
        return;
      }
      long ticket=a.token,revision=dnsPolicy.revision;
      // Let Gecko finish the failed load before issuing a fresh GET, and never replay a form body.
      handler.postDelayed(()->prepareDnsRetry(t,ticket,revision,url),300);
    }
    private boolean validDnsRetry(Tab t,long ticket,long revision){
      return liveTab(t)&&t.session.isOpen()&&!t.home&&!t.deferred&&t.pendingUrl==null
        &&dnsPolicy.enabled&&dnsPolicy.automatic&&dnsPolicy.revision==revision&&t.dnsAttempt.pending(ticket);
    }
    private void prepareDnsRetry(Tab t,long ticket,long revision,String url){
      if(!validDnsRetry(t,ticket,revision))return;
      SecureDnsPolicy.Provider alternate=dnsPolicy.retryProvider(t.dnsAttempt.provider);
      if(alternate==null){t.dnsAttempt.cancel(ticket);return;}
      try{
        if(dnsPolicy.active!=alternate){dnsPolicy.active=alternate;applyDnsRuntime();}
        // Confirm the engine's actual resolver preference before retrying, not just the Java field.
        waitForDnsPreference(t,ticket,revision,url,alternate,0);
        handler.postDelayed(()->{if(validDnsRetry(t,ticket,revision)){
          t.dnsAttempt.cancel(ticket);if(t==active)toast("보안 DNS 전환을 확인하지 못했습니다.");
        }},3500);
      }catch(RuntimeException e){t.dnsAttempt.cancel(ticket);if(t==active)toast("보안 DNS 전환 실패");}
    }
    // The pinned Gecko engine exposes effective pref readback as an experimental API.
    // Opt in only here; failed/unavailable readback cancels or bounds the retry.
    @androidx.annotation.OptIn(markerClass=org.mozilla.geckoview.ExperimentalGeckoViewApi.class)
    private void waitForDnsPreference(Tab t,long ticket,long revision,String url,SecureDnsPolicy.Provider alternate,int check){
      if(!validDnsRetry(t,ticket,revision))return;
      if(dnsPolicy.active!=alternate){t.dnsAttempt.cancel(ticket);return;}
      try{
        GeckoPreferenceController.getGeckoPrefs(Arrays.asList("network.trr.uri","network.trr.mode")).accept(values->runOnUiThread(()->{
          if(!validDnsRetry(t,ticket,revision))return;
          if(dnsPolicy.active!=alternate){t.dnsAttempt.cancel(ticket);return;}
          boolean uriOk=false,modeOk=false;
          if(values!=null)for(GeckoPreferenceController.GeckoPreference<?> pref:values){
            if("network.trr.uri".equals(pref.pref))uriOk=alternate.endpoint.equals(pref.getValue());
            if("network.trr.mode".equals(pref.pref))modeOk=Integer.valueOf(dnsMode()).equals(pref.getValue());
          }
          if(!uriOk||!modeOk){scheduleDnsPrefCheck(t,ticket,revision,url,alternate,check);return;}
          t.dnsAttempt.dispatch(ticket,alternate);
          if(t==active)toast(alternate.label+" 보안 DNS로 다시 연결합니다.");
          try{
            t.progress=1;sync();
            t.session.load(new GeckoSession.Loader().uri(url).flags(GeckoSession.LOAD_FLAGS_BYPASS_CACHE));
          }catch(RuntimeException e){t.progress=100;sync();if(t==active)toast("보안 DNS 재시도 실패");}
        }),err->runOnUiThread(()->scheduleDnsPrefCheck(t,ticket,revision,url,alternate,check)));
      }catch(RuntimeException e){scheduleDnsPrefCheck(t,ticket,revision,url,alternate,check);}
    }
    private void scheduleDnsPrefCheck(Tab t,long ticket,long revision,String url,SecureDnsPolicy.Provider alternate,int check){
      if(!validDnsRetry(t,ticket,revision))return;
      if(check>=4){t.dnsAttempt.cancel(ticket);if(t==active)toast("보안 DNS 전환을 확인하지 못했습니다.");return;}
      handler.postDelayed(()->waitForDnsPreference(t,ticket,revision,url,alternate,check+1),350);
    }
    private String mediaLabel(Tab t){if(t.privateMode)return "시크릿 탭";return t.mediaTitle==null||t.mediaTitle.isEmpty()?t.title:t.mediaTitle;}
    private void applyDesktopMode(Tab t){
      GeckoSessionSettings s=t.session.getSettings();
      s.setUserAgentMode(t.desktop?GeckoSessionSettings.USER_AGENT_MODE_DESKTOP:GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
      s.setViewportMode(t.desktop?GeckoSessionSettings.VIEWPORT_MODE_DESKTOP:GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
    }
    private void toggleDesktopMode(){
      Tab t=active;if(t==null||!liveTab(t))return;
      t.desktop=!t.desktop;applyDesktopMode(t);persistTabs();
      if(!t.home&&t.pendingUrl==null&&BrowserRules.webUrl(t.url)&&t.session.isOpen()){t.dnsAttempt.begin(t.url,dnsPolicy.active,false);t.session.reload();}
      toast(t.desktop?"데스크탑 모드 켜짐":"모바일 모드 켜짐");
    }
    private void createBlankTab(){Tab t=createTab(true,false);select(t);}
    private void clearMedia(Tab t){t.playing=false;t.media=null;if(mediaOwner==t){mediaOwner=null;PlaybackService.clear(this);}}
    private void showHomePanel(){
      removeHomePanel();
      homePanel=homeView();content.addView(homePanel,new FrameLayout.LayoutParams(-1,-1));
    }
    private void removeHomePanel(){if(homePanel!=null){content.removeView(homePanel);homePanel=null;}homeSearch=null;homeScroll=null;homePage=null;homeQuick=null;homeShortcutsGrid=null;homeColumnsRendered=-1;}
    // Switching tabs preserves the loaded session. Explicit refresh gestures reload.
    private void selectUserTab(Tab t){
      if(!liveTab(t))return;
      // A user can also select the current tab again to reconnect its display.
      select(t,true);
      if(t.deferred)openDeferred(t);
    }
    private boolean reloadTab(Tab t,boolean webOnly){
      if(!liveTab(t)||t!=active||t.home||prefs.getBoolean(RESET_PENDING,false))return false;
      if(t.deferred){openDeferred(t);return false;}
      if(t.recovery.lost())return recoverLostTab(t,true);
      if(t.waitingRecoveryPage&&!webOnly&&BrowserRules.webUrl(t.url)){
        // Explicit toolbar retry targets the saved address, not about:blank.
        t.lastSessionState=null;go(t.url);return true;
      }
      if(t.pendingUrl!=null||!t.session.isOpen()||gecko.getSession()!=t.session)return false;
      if(webOnly&&(!BrowserRules.webUrl(t.url)||t.waitingRecoveryPage))return false;
      // A stalled or partially loaded web page must also be manually refreshable.
      // Mark the new load before asking Gecko to reload.
      int previous=t.progress;
      try{t.dnsAttempt.begin(t.url,dnsPolicy.active,false);t.progress=1;displayGeneration++;sync();t.session.reload();return true;}
      catch(RuntimeException e){t.progress=previous;sync();toast("새로고침할 수 없습니다.");return false;}
    }
    private boolean canPullRefresh(Tab t){
      // Eligibility is based on a live visible web session. Gecko's per-gesture
      // input detail decides whether the touched scroll chain is at its top.
      // A stale scroll callback or a load stuck below 100% must not disable refresh.
      return liveTab(t)&&t==active&&!t.home&&!t.deferred&&!t.recovery.lost()&&!t.waitingRecoveryPage
        &&t.pendingUrl==null&&!fullscreen&&!imeVisible&&foreground&&hasWindowFocus()
        &&!prefs.getBoolean(RESET_PENDING,false)&&BrowserRules.webUrl(t.url)&&t.session.isOpen()
        &&gecko!=null&&gecko.getVisibility()==View.VISIBLE&&gecko.getSession()==t.session;
    }
    // One small rotating Shield K, inside the same 36dp circular holder.
    private final class PullRefreshIndicator extends View {
      private final ShieldArtwork artwork=new ShieldArtwork();
      private long spinStart;
      PullRefreshIndicator(){
        super(MainActivity.this);
        setBackground(rounded(BG,18));setClipToOutline(true);setElevation(dp(2));
        setTranslationY(dp(10));setClickable(false);setFocusable(false);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);setVisibility(View.GONE);
      }
      private void showRotating(){
        if(getVisibility()==View.VISIBLE)return;
        spinStart=SystemClock.uptimeMillis();
        setVisibility(View.VISIBLE);invalidate();
      }
      void showPull(float value){if(value>0)showRotating();else hide();}
      void showLoading(){showRotating();}
      void hide(){setVisibility(View.GONE);}
      @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);if(getVisibility()!=View.VISIBLE)return;
        canvas.save();float size=Math.min(getWidth(),getHeight());
        canvas.translate((getWidth()-size)/2f,(getHeight()-size)/2f);canvas.scale(size/36f,size/36f);
        canvas.rotate((SystemClock.uptimeMillis()-spinStart)%800*360f/800f,18,18);
        artwork.draw(canvas,18,18,22,MINT_INK,MINT);
        canvas.restore();
        if(isShown())postInvalidateOnAnimation();
      }
    }
    // Gecko's real touch hit-test identifies scrollable nested content and CSS overscroll rules.
    // Each event goes to Gecko once; normal scrolling, links and pinch zoom remain native.
    private final class PullRefreshView extends GeckoView {
      private TabSessionBinding.PullGesture pull;
      private final TabSessionBinding.ChromeTapHold chromeTapHold=new TabSessionBinding.ChromeTapHold();
      private Tab target,loadingTab;
      private int generation;
      private float tapX,tapY;private long tapStarted;private boolean appTap;
      private final Runnable loadingTimeout=()->stopPullLoading(loadingTab);
      private static final int UNCONFIGURED_CLIP=Integer.MIN_VALUE;
      private int configuredToolbarMax=-1,configuredBottomClip=UNCONFIGURED_CLIP;
      PullRefreshView(){
        super(MainActivity.this);
        addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
          if(r-l==or-ol&&b-t==ob-ot)return;
          // A newly sized Gecko surface can reapply its maximum toolbar height.
          // Re-send the current clip after layout without restarting the animation.
          post(()->{
            if(closing||this!=gecko||!isAttachedToWindow())return;
            configuredBottomClip=UNCONFIGURED_CLIP;
            applyChromeClipping(chromeMaxHeight,chromeBottomClip);
          });
        });
      }
      void applyChromeClipping(int max,int clip){
        max=Math.max(0,max);clip=TabSessionBinding.ChromeMotion.clampBottomClipping(max,clip);
        if(configuredToolbarMax!=max){
          // Reset the old displacement before changing its allowed range.
          // Then publish the new maximum and current hidden-height displacement.
          if(configuredToolbarMax>=0)setVerticalClipping(0);
          setDynamicToolbarMaxHeight(max);configuredToolbarMax=max;configuredBottomClip=UNCONFIGURED_CLIP;
        }
        if(configuredBottomClip!=clip){setVerticalClipping(clip);configuredBottomClip=clip;}
      }
      private void cancelPull(){pull=null;target=null;if(loadingTab==null&&pullIndicator!=null)pullIndicator.hide();}
      private void updatePullVisual(TabSessionBinding.PullGesture g){
        if(pull!=g||g.released||loadingTab!=null||pullIndicator==null)return;
        if(generation!=displayGeneration||!canPullRefresh(target)){cancelPull();return;}
        pullIndicator.showPull(g.visualFraction());
      }
      private void startPullLoading(Tab t){
        if(pullIndicator==null||!liveTab(t)||t!=active)return;
        loadingTab=t;pullIndicator.showLoading();
        handler.removeCallbacks(loadingTimeout);handler.postDelayed(loadingTimeout,20000);
      }
      private void stopPullLoading(Tab t){
        if(loadingTab==null||loadingTab!=t)return;
        loadingTab=null;handler.removeCallbacks(loadingTimeout);
        if(pullIndicator!=null)pullIndicator.hide();
      }
      private void beginChromeTap(MotionEvent e){
        if(this!=gecko||!useDynamicWebViewport()||e.getPointerCount()!=1)return;
        chromeTapHold.begin(e.getRawX(),e.getRawY());
        if(chromeAnimator!=null&&chromeAnimator.isRunning()&&!chromeAnimator.isPaused())chromeAnimator.pause();
      }
      private void finishChromeTap(){
        if(!chromeTapHold.held())return;
        boolean deferred=chromeTapHold.finish();
        if(this!=gecko||closing)return;
        // A new scroll target may have arrived during the hold. Resolve it first,
        // or continue the original animation from the exact paused position.
        if(deferred)applyChromeVisibility(true);
        if(chromeAnimator!=null&&chromeAnimator.isPaused())chromeAnimator.resume();
      }
      private void resetPullVisual(){
        finishChromeTap();stopPullLoading(loadingTab);cancelPull();
      }
      private void finishPull(TabSessionBinding.PullGesture g){
        if(pull!=g)return;
        if(!g.released)return;
        if(!g.decided)return; // The engine can finish its hit-test shortly after ACTION_UP.
        Tab t=target;boolean refresh=g.ready()&&loadingTab==null&&generation==displayGeneration&&canPullRefresh(t);
        if(!refresh){cancelPull();return;}
        pull=null;target=null;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);startPullLoading(t);
        if(!reloadTab(t,true))stopPullLoading(t);
      }
      @Override public boolean onTouchEvent(MotionEvent e){
        observeChromeGesture(this,e);
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
          // A new explicit interaction takes precedence over a deferred app-return restore.
          if(linkedAppReturn!=null&&linkedAppReturn.restoring&&linkedAppReturn.from==active)linkedAppReturn=null;
          beginChromeTap(e);
          appTap=e.getPointerCount()==1;tapX=e.getRawX();tapY=e.getRawY();tapStarted=SystemClock.uptimeMillis();
          cancelPull();
          if(e.getToolType(0)!=MotionEvent.TOOL_TYPE_FINGER||loadingTab!=null
             ||!canPullRefresh(active)||shouldPinOnScreen())return super.onTouchEvent(e);
          final TabSessionBinding.PullGesture g=new TabSessionBinding.PullGesture(e.getRawX(),e.getRawY(),dp(88),ViewConfiguration.get(MainActivity.this).getScaledTouchSlop());
          pull=g;target=active;generation=displayGeneration;
          // This replaces (rather than duplicates) the normal Gecko ACTION_DOWN dispatch.
          onTouchEventForDetailResult(e).accept(detail->runOnUiThread(()->{
            if(pull!=g)return;
            g.resolve(detail!=null&&TabSessionBinding.PullGesture.allowsOverscrollTop(
              detail.handledResult()==PanZoomController.INPUT_RESULT_HANDLED,
              detail.handledResult()==PanZoomController.INPUT_RESULT_UNHANDLED,
              (detail.scrollableDirections()&PanZoomController.SCROLLABLE_FLAG_TOP)!=0,
              (detail.overscrollDirections()&PanZoomController.OVERSCROLL_FLAG_VERTICAL)!=0));
            updatePullVisual(g);finishPull(g);
          }),error->runOnUiThread(()->{if(pull==g)cancelPull();}));
          return true;
        }
        float tapSlop=ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        // Release the hold as soon as this is a swipe/pinch, not a click.
        // A real click keeps the position stable until Gecko receives ACTION_UP.
        if(action==MotionEvent.ACTION_POINTER_DOWN||e.getPointerCount()!=1
           ||(action==MotionEvent.ACTION_MOVE&&chromeTapHold.moved(e.getRawX(),e.getRawY(),tapSlop)))finishChromeTap();
        if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN||e.getPointerCount()!=1
           ||Math.abs(e.getRawX()-tapX)>tapSlop||Math.abs(e.getRawY()-tapY)>tapSlop)appTap=false;
        if(action==MotionEvent.ACTION_UP){
          long now=SystemClock.uptimeMillis();
          if(appTap&&now-tapStarted<=700L&&this==gecko&&foregroundReady()&&liveTab(active)&&getSession()==active.session){
            active.ownLinkInteraction=true;rememberAppSource(active,now);active.appLinkGesture.tapped(now,active.url);
          }
          appTap=false;
        }
        TabSessionBinding.PullGesture g=pull;
        if(g!=null){
          if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN||e.getPointerCount()!=1
             ||generation!=displayGeneration||!canPullRefresh(target)){cancelPull();g=null;}
          else if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){g.move(e.getRawX(),e.getRawY());updatePullVisual(g);}
        }
        // No synthetic click, coordinate remapping, or duplicate event dispatch.
        // Gecko must use its actual surface origin for page hit-testing.
        boolean handled;
        try{handled=super.onTouchEvent(e);}
        finally{if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)finishChromeTap();}
        if(action==MotionEvent.ACTION_UP&&g!=null){
          g.release();final TabSessionBinding.PullGesture ended=g;
          handler.post(()->finishPull(ended));
          // APZ may wait for web touch listeners before returning its decision.
          // Allow a bounded late result, but never refresh without authorization.
          handler.postDelayed(()->{if(pull==ended)cancelPull();},1500);
        }
        return handled;
      }
    }
    // A tab owns a GeckoSession, not a SurfaceView. A fresh native view prevents
    // a previous tab's compositor buffer from appearing under the selected URL.
    // Attach the session before adding the view, so only the selected session can
    // acquire the newly created surface. No page is navigated or reloaded.
    private boolean bindTabDisplay(GeckoSession target,boolean force){
      final PullRefreshView old=gecko;
      try{
        boolean changed=TabSessionBinding.switchDisplay(old.getSession(),target,force,
          ()->{
            old.resetPullVisual();scrollChrome.cancelGesture();old.setVisibility(View.INVISIBLE);
            try{if(old.getSession()!=null)old.releaseSession();}
            catch(RuntimeException e){android.util.Log.w("KaryBrowser","Unable to release old tab surface",e);}
            // Remove the former SurfaceView before attaching the target session.
            content.removeView(old);
          },session->{
            PullRefreshView fresh=new PullRefreshView();gecko=fresh;
            fresh.setVisibility(View.INVISIBLE);
            applyAndroidAutofill((active==null||!active.privateMode)&&prefs.getBoolean(ANDROID_AUTOFILL,true));
            try{
              if(session!=null){fresh.setSession(session);fresh.applyChromeClipping(chromeMaxHeight,chromeBottomClip);fresh.setVisibility(View.VISIBLE);}
            }finally{
              // Keep the pull indicator and any other content overlays on top.
              content.addView(fresh,0,new FrameLayout.LayoutParams(-1,-1));
            }
          });
        if(!changed)old.setVisibility(target==null?View.INVISIBLE:View.VISIBLE);
        // Also handle engine loss and native panels which require static bounds.
        setChromeFraction(chromeFraction,chromeAnimator!=null&&chromeAnimator.isRunning());
        return gecko.getSession()==target&&(target==null||gecko.getVisibility()==View.VISIBLE);
      }catch(RuntimeException e){
        gecko.setVisibility(View.INVISIBLE);
        android.util.Log.w("KaryBrowser","Unable to attach selected tab display",e);
        return false;
      }
    }
    private void activateBoundDisplay(Tab t){
      if(t.session.isOpen()&&gecko.getSession()==t.session){
        t.session.setActive(true);runtime.getWebExtensionController().setTabActive(t.session,true);
        gecko.requestLayout();gecko.invalidate();
      }
    }
    // A delayed retry is tied to the failed view and selected Tab identity.
    // Fast subsequent tab selections cannot let an old callback change the view.
    private void retryTabDisplay(Tab t,boolean verifyAfter){
      final PullRefreshView failed=gecko;
      handler.postDelayed(()->{
        if(!liveTab(t)||active!=t||t.home||t.deferred||t.recovery.lost()||gecko!=failed||!foregroundReady()||!t.session.isOpen())return;
        if(bindTabDisplay(t.session,true)){
          activateBoundDisplay(t);sync();
          if(verifyAfter)scheduleDisplayCheck(t);
          handler.postDelayed(()->captureTabPreview(t),600);
        }else toast("탭 화면을 다시 선택해 주세요.");
      },260);
    }
    private void select(Tab t){select(t,false);}
    private void select(Tab t,boolean forceDisplay){
      if(!liveTab(t))return;
      gecko.resetPullVisual();displayGeneration++;hideKey();Tab previous=active;
      if(previous!=null&&previous!=t){
        sitePermissions.cancelPending();
        previous.restoreWatchdog.disarm();previous.appLinkGesture.clear();captureTabPreview(previous);
        if(fullscreen){if(previous.session.isOpen())previous.session.exitFullScreen();setFull(false);}
        if(previous.session.isOpen())runtime.getWebExtensionController().setTabActive(previous.session,false);
      }
      active=t;if(t.privateMode)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);address.setImeOptions(EditorInfo.IME_ACTION_GO|(t.privateMode?EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING:0));if(previous==null||previous.privateMode!=t.privateMode)applyAndroidAutofill(!t.privateMode&&prefs.getBoolean(ANDROID_AUTOFILL,true));resetScrollChrome();boolean attached=true;
      // A non-selected content process can be closed while its tab is hidden.
      if(!t.home&&!t.deferred&&t.wasOpened&&!t.session.isOpen()&&!t.recovery.lost())onTabEngineLost(t,t.session);
      if(t.home||t.deferred||t.recovery.lost()){
        bindTabDisplay(null,false);
        if(t.deferred)showDeferredPanel(t);
        else if(t.home){if(homePanel==null||previous!=t)showHomePanel();}
        else showEngineRecoveryPanel(t);
      }else{
        removeHomePanel();attached=bindTabDisplay(t.session,forceDisplay);
      }
      // Releasing only the view's display retains each session, including media,
      // back/forward history, document state, cookies and scroll position.
      if(previous!=null&&previous!=t&&previous.session.isOpen())previous.session.setActive(desired[1]&&previous.playing);
      if(t.session.isOpen()){
        t.wasOpened=true;
        if(!t.home&&!t.deferred&&attached)activateBoundDisplay(t);
        else runtime.getWebExtensionController().setTabActive(t.session,true);
      }
      sync();persistTabs();
      if(!t.home&&!t.deferred){
        if(t.recovery.lost()){recoverLostTab(t,false);return;}
        if(!attached)retryTabDisplay(t,true);
        else if(previous!=t||forceDisplay){
          handler.postDelayed(()->captureTabPreview(t),450);scheduleDisplayCheck(t);
        }
        if(t.waitingRecoveryPage)armRecoveryWatchdog(t);
      }
    }
    // Wait for the Activity window to regain focus after the full-screen tab dialog.
    private void finishOverviewReturn(){
      if(closing||clearingBrowsingData||!overviewReturn||tabsDialog!=null||!hasWindowFocus())return;
      overviewReturn=false;Tab target=pendingOverviewTab;pendingOverviewTab=null;
      if(liveTab(target))selectUserTab(target);
      if(liveTab(active))scheduleDisplayCheck(active);
    }
    private void chooseOverviewTab(Tab t){
      if(!liveTab(t))return;
      pendingOverviewTab=t;overviewReturn=true;
      Dialog d=tabsDialog;if(d!=null)d.dismiss();
      handler.post(this::finishOverviewReturn);
    }
    private boolean displayCheckTarget(Tab t,int generation){
      return generation==displayGeneration&&liveTab(t)&&active==t&&!t.home&&!t.deferred
        &&t.pendingUrl==null&&!t.waitingRecoveryPage&&t.progress>=100&&!t.playing&&foregroundReady()
        &&!imeVisible&&(address==null||!address.hasFocus())
        &&tabsDialog==null&&gecko.getVisibility()==View.VISIBLE&&gecko.isAttachedToWindow()
        &&gecko.getSession()==t.session&&t.session.isOpen();
    }
    private void scheduleDisplayCheck(Tab t){
      int generation=++displayGeneration;
      // Give the compositor time to present the reattached page before checking the surface.
      handler.postDelayed(()->checkDisplay(t,generation,false),650);
    }
    private SurfaceView browserSurface(){
      for(int i=0;i<gecko.getChildCount();i++)if(gecko.getChildAt(i) instanceof SurfaceView)return (SurfaceView)gecko.getChildAt(i);
      return null;
    }
    private boolean nearlyBlack(Bitmap image){
      if(image==null||image.isRecycled()||image.getWidth()<1||image.getHeight()<1)return false;
      int[] samples=new int[64];
      try{
        for(int y=0;y<8;y++)for(int x=0;x<8;x++)samples[y*8+x]=image.getPixel(
          (int)((long)(2*x+1)*image.getWidth()/16),(int)((long)(2*y+1)*image.getHeight()/16));
        return TabSessionBinding.nearlyBlack(samples);
      }catch(RuntimeException e){return false;}
    }
    private void checkDisplay(Tab t,int generation,boolean confirm){
      if(!displayCheckTarget(t,generation))return;
      SurfaceView surface=browserSurface();
      if(surface==null)return; // Only sample the actual SurfaceView, not an off-screen web bitmap.
      if(!surface.getHolder().getSurface().isValid()){displaySample(t,generation,confirm,true);return;}
      Bitmap sample=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888);
      boolean[] complete={false};
      Runnable timeout=()->{if(!complete[0]){complete[0]=true;displaySample(t,generation,confirm,true);}};
      handler.postDelayed(timeout,900);
      try{
        PixelCopy.request(surface,sample,result->{
          if(complete[0]){sample.recycle();return;}
          complete[0]=true;handler.removeCallbacks(timeout);
          boolean priorContent=t.thumbnail!=null&&t.url.equals(t.thumbnailUrl)&&!nearlyBlack(t.thumbnail);
          boolean suspect=TabSessionBinding.suspectDisplay(result!=PixelCopy.SUCCESS,nearlyBlack(sample),priorContent);
          sample.recycle();displaySample(t,generation,confirm,suspect);
        },handler);
      }catch(RuntimeException e){
        complete[0]=true;handler.removeCallbacks(timeout);sample.recycle();displaySample(t,generation,confirm,true);
      }
    }
    private void displaySample(Tab t,int generation,boolean confirm,boolean suspect){
      if(!suspect||!displayCheckTarget(t,generation))return;
      if(!confirm){handler.postDelayed(()->checkDisplay(t,generation,true),350);return;}
      // One recovery per activation, also using a new native surface.
      displayGeneration++;
      if(bindTabDisplay(t.session,true)){
        activateBoundDisplay(t);
        handler.postDelayed(()->captureTabPreview(t),600);
      }else retryTabDisplay(t,false);
    }
    private void showDeferredPanel(Tab t){
      removeHomePanel();
      LinearLayout panel=column();panel.setGravity(Gravity.CENTER);panel.setPadding(dp(28),dp(20),dp(28),dp(20));panel.setBackgroundColor(BG);
      TextView title=text(BrowserRules.siteName(t.url,t.title),20,INK);title.setMaxLines(2);title.setTypeface(null,Typeface.BOLD);panel.addView(title,new LinearLayout.LayoutParams(-1,-2));
      TextView hint=text("탐색 데이터가 삭제되었습니다.",14,MUTED);panel.addView(hint,new LinearLayout.LayoutParams(-1,dp(52)));
      panel.addView(action("페이지 다시 열기",true,()->openDeferred(t)),new LinearLayout.LayoutParams(dp(190),dp(48)));
      homePanel=panel;content.addView(homePanel,new FrameLayout.LayoutParams(-1,-1));
    }
    private void openDeferred(Tab t){if(liveTab(t)&&t.deferred){if(t!=active)select(t);go(t.url);}}
    private View homeView(){
      ScrollView scroll=new ScrollView(this);homeScroll=scroll;scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
      LinearLayout page=column();homePage=page;page.setPadding(dp(12),dp(76),dp(12),dp(16));scroll.addView(page,new ScrollView.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL));
      LinearLayout homeField=row();homeField.setBackground(rounded(PANEL,24));
      LinearLayout.LayoutParams searchParams=new LinearLayout.LayoutParams(-1,dp(54));searchParams.setMargins(dp(12),0,dp(12),dp(24));page.addView(homeField,searchParams);
      homeSearch=new EditText(this);homeSearch.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);homeSearch.setSingleLine(true);homeSearch.setTextSize(16);homeSearch.setTextColor(INK);homeSearch.setHintTextColor(MUTED);homeSearch.setHint("검색 또는 주소 입력");homeSearch.setBackgroundColor(Color.TRANSPARENT);homeSearch.setPadding(dp(18),0,0,0);homeSearch.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);homeSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
      homeField.addView(homeSearch,new LinearLayout.LayoutParams(0,-1,1));
      final EditText input=homeSearch;Runnable submit=()->{String u=BrowserRules.destination(input.getText().toString());if(!u.isEmpty())go(u);};
      homeSearch.setOnEditorActionListener((v,a,e)->{if(a==EditorInfo.IME_ACTION_SEARCH||a==EditorInfo.IME_ACTION_GO||(e!=null&&e.getAction()==KeyEvent.ACTION_DOWN&&e.getKeyCode()==KeyEvent.KEYCODE_ENTER)){submit.run();return true;}return false;});
      button(homeField,"⌕","검색",submit,54);
      LinearLayout quick=row();homeQuick=quick;quick.setGravity(Gravity.CENTER);LinearLayout.LayoutParams quickParams=new LinearLayout.LayoutParams(-1,dp(100));quickParams.setMargins(dp(12),0,dp(12),dp(12));page.addView(quick,quickParams);
      String[] quickNames={"유튜브","네이버","뽐뿌"},quickMarks={"▶","N","뽐"},quickUrls={"https://m.youtube.com/","https://m.naver.com/","https://m.ppomppu.co.kr/"};
      int[] quickColors={0xffc62828,0xff008e47,0xff285b98};
      for(int i=0;i<quickNames.length;i++){
        String name=quickNames[i],url=quickUrls[i];LinearLayout tile=column();tile.setGravity(Gravity.CENTER_HORIZONTAL);tile.setPadding(dp(4),dp(6),dp(4),dp(4));quick.addView(tile,new LinearLayout.LayoutParams(0,-1,1));
        TextView mark=text(quickMarks[i],24,Color.WHITE);mark.setTypeface(null,Typeface.BOLD);mark.setBackground(rounded(quickColors[i],17));tile.addView(mark,new LinearLayout.LayoutParams(dp(54),dp(54)));
        TextView label=text(name,12,INK);tile.addView(label,new LinearLayout.LayoutParams(-1,dp(29)));tile.setContentDescription(name+" 바로가기");tile.setFocusable(true);tile.setOnClickListener(v->go(url));
      }
      homeShortcutsGrid=column();page.addView(homeShortcutsGrid,new LinearLayout.LayoutParams(-1,-2));
      applyHomeLayout(responsive==null?windowLayout():responsive);return scroll;
    }
    private void applyHomeLayout(ResponsiveLayout l){
      if(homePage==null)return;
      ScrollView.LayoutParams page=(ScrollView.LayoutParams)homePage.getLayoutParams();
      int target=l.expanded?dp(l.homeWidth):-1;
      if(page.width!=target){page.width=target;homePage.setLayoutParams(page);}
      homePage.setPadding(dp(l.expanded?20:12),dp(l.homeTopPadding),dp(l.expanded?20:12),dp(16));
      if(homeQuick!=null){
        LinearLayout.LayoutParams quick=(LinearLayout.LayoutParams)homeQuick.getLayoutParams();
        quick.width=l.expanded?dp(Math.min(480,l.homeWidth-64)):-1;quick.gravity=Gravity.CENTER_HORIZONTAL;homeQuick.setLayoutParams(quick);
      }
      if(homeSearch!=null)homeSearch.setTextSize(l.expanded?18:16);
      if(homeColumnsRendered!=l.homeColumns)renderHomeShortcuts(l.homeColumns);
    }
    private void renderHomeShortcuts(int columns){
      if(homeShortcutsGrid==null)return;homeColumnsRendered=columns;homeShortcutsGrid.removeAllViews();
      int count=Math.min(shortcuts.length(),80);
      for(int start=0;start<count;start+=columns){
        LinearLayout rr=row();rr.setGravity(Gravity.TOP);homeShortcutsGrid.addView(rr,new LinearLayout.LayoutParams(-1,dp(106)));
        for(int j=0;j<columns;j++){
          int index=start+j;
          if(index>=count){rr.addView(new View(this),new LinearLayout.LayoutParams(0,-1,1));continue;}
          JSONObject entry=shortcuts.optJSONObject(index);
          String name=entry==null?"웹사이트":entry.optString("name","웹사이트");
          String url=entry==null?"":entry.optString("url","");
          LinearLayout tile=column();tile.setGravity(Gravity.CENTER_HORIZONTAL);tile.setPadding(dp(3),dp(7),dp(3),dp(4));
          rr.addView(tile,new LinearLayout.LayoutParams(0,-1,1));
          TextView graphic=text(shortcutLetter(name),24,INK);graphic.setTypeface(null,Typeface.BOLD);
          graphic.setBackground(rounded(PANEL,18));
          tile.addView(graphic,new LinearLayout.LayoutParams(dp(54),dp(54)));
          TextView label=text(name,12,INK);label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
          LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(29));lp.topMargin=dp(5);tile.addView(label,lp);
          tile.setContentDescription(name);tile.setFocusable(true);
          tile.setOnClickListener(v->{if(BrowserRules.webUrl(url))go(url);else showShortcutEditor(index,name,url);});tile.setOnLongClickListener(v->{showShortcutEditor(index,name,url);return true;});
        }
      }
    }
    private String shortcutLetter(String name){String n=name.trim();if(n.isEmpty())return "↗";int end=n.offsetByCodePoints(0,1);return n.substring(0,end).toUpperCase(Locale.ROOT);}
    private void refreshShortcuts(){prefs.edit().putString("home_shortcuts",shortcuts.toString()).apply();if(active!=null&&active.home)showHomePanel();}
    private String shortcutUrl(String raw){
      String u=raw.trim();if(u.isEmpty()||u.matches(".*\\s.*"))return "";
      if(!u.matches("(?i)^https?://.*")){
        if(u.matches("(?i)^[a-z][a-z0-9+.-]*://.*")||u.startsWith("//"))return "";
        u="https://"+u;
      }
      return BrowserRules.webUrl(u)&&android.net.Uri.parse(u).getHost()!=null?u:"";
    }
    private String shortcutName(String url){String host=android.net.Uri.parse(url).getHost();if(host==null||host.isEmpty())return "웹사이트";return host.startsWith("www.")?host.substring(4):host;}
    private EditText shortcutField(String hint,String initial,boolean url){
      EditText e=new EditText(this);e.setSingleLine(true);e.setTextSize(15);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setHint(hint);e.setInputType(url?android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI:android.text.InputType.TYPE_CLASS_TEXT);e.setText(initial);e.setPadding(dp(14),0,dp(14),0);e.setBackground(rounded(PANEL,13));return e;
    }
    private void showShortcutEditor(int index,String initialName,String initialUrl){
      if(index<0&&shortcuts.length()>=80){toast("바로가기는 최대 80개까지 등록할 수 있습니다.");return;}
      LinearLayout list=column();Dialog d=sheet(index<0?"바로가기 추가":"바로가기 수정",list);
      EditText name=shortcutField("이름 (선택)",initialName,false),url=shortcutField("웹사이트 주소",initialUrl,true);
      list.addView(name,new LinearLayout.LayoutParams(-1,dp(52)));
      LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(-1,dp(52));up.topMargin=dp(10);list.addView(url,up);
      LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,dp(50));ap.topMargin=dp(16);
      list.addView(action("저장",true,()->{
        String u=shortcutUrl(url.getText().toString());if(u.isEmpty()){url.setError("올바른 웹사이트 주소를 입력해 주세요.");url.requestFocus();return;}
        String n=name.getText().toString().trim();if(n.isEmpty())n=shortcutName(u);if(n.length()>60)n=n.substring(0,60);
        for(int i=0;i<shortcuts.length();i++){JSONObject other=shortcuts.optJSONObject(i);if(i!=index&&other!=null&&u.equals(other.optString("url"))){url.setError("이미 등록된 주소입니다.");return;}}
        try{JSONObject item=new JSONObject();item.put("name",n);item.put("url",u);if(index>=0)shortcuts.put(index,item);else shortcuts.put(item);refreshShortcuts();d.dismiss();}catch(JSONException ex){toast("바로가기를 저장하지 못했습니다.");}
      }),ap);
      if(index>=0){LinearLayout.LayoutParams del=new LinearLayout.LayoutParams(-1,dp(48));del.topMargin=dp(8);list.addView(action("삭제",false,()->{shortcuts.remove(index);refreshShortcuts();d.dismiss();}),del);}
      showSheet(d);Window w=d.getWindow();if(w!=null)w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    // Explicitly open saved pages online in a fresh session, never replacing an existing tab.
    private boolean openSavedOnline(String url){
      if(closing||clearingBrowsingData||prefs.getBoolean(RESET_PENDING,false)||!BrowserRules.webUrl(url))return false;
      if(tabs.size()>=12){toast("최대 12개 탭입니다. 기존 탭을 닫은 후 다시 시도해 주세요.");return false;}
      final Tab opener=active;
      handler.post(()->{
        if(closing||clearingBrowsingData||prefs.getBoolean(RESET_PENDING,false))return;
        if(tabs.size()>=12){toast("최대 12개 탭입니다.");return;}
        Tab t=createTab(true,false,active!=null&&active.privateMode);
        if(liveTab(opener)&&opener.privateMode==t.privateMode)t.linkOpener=opener;
        t.home=false;t.url=url;t.title=url;t.progress=1;
        select(t);go(url);
      });
      return true;
    }
    private void go(String url){if(!BrowserRules.webUrl(url)||active==null||!liveTab(active)||prefs.getBoolean(RESET_PENDING,false))return;Tab t=active;
      t.clearTheme();applyPhoneTheme();t.clearAppSource();if(linkedAppReturn!=null&&linkedAppReturn.from==t)linkedAppReturn=null;
      if(t.recovery.lost()||(!t.deferred&&t.wasOpened&&!t.session.isOpen())){
        t.home=false;t.deferred=false;t.url=url;t.title=BrowserRules.siteName(url,"");t.pendingUrl=url;t.lastSessionState=null;
        if(!t.recovery.lost())onTabEngineLost(t,t.session);
        persistTabs();recoverLostTab(t,true);return;
      }
      finishRecoveryNavigation(t);t.verifyAfterLoad=false;
      if(t.deferred){t.deferred=false;t.home=false;t.url=url;t.title=BrowserRules.siteName(url,t.title);t.pendingUrl=url;t.progress=1;if(!t.session.isOpen())t.session.open(runtime);select(t);}
      if(extensionsBusyFor(url)||captureBusy){t.pendingUrl=url;persistTabs();toast("확장 기능 준비 중");return;}
      hideKey();t.pendingUrl=null;if(!url.equals(t.url)||t.home){t.thumbnail=null;t.thumbnailUrl="";t.previewGeneration++;}t.home=false;t.secure=false;t.secureOrigin="";t.navigationGeneration++;t.url=url;t.title=url;t.progress=1;t.dnsAttempt.begin(url,dnsPolicy.active,true);select(t);t.session.loadUri(url);sync();persistTabs();}
    private boolean isHomePage(Tab t){
      if(t==null||t.home)return true;
      try{Uri u=Uri.parse(t.url),h=Uri.parse(homeUrl);String actual=u.getHost(),expected=h.getHost();
        if(actual==null||expected==null)return false;
        boolean sameHost=actual.equalsIgnoreCase(expected)||(DEFAULT_HOME_URL.equals(homeUrl)&&("m.naver.com".equalsIgnoreCase(actual)||"www.naver.com".equalsIgnoreCase(actual)||"naver.com".equalsIgnoreCase(actual)));
        String a=u.getPath(),b=h.getPath();a=a==null||a.isEmpty()?"/":a;b=b==null||b.isEmpty()?"/":b;
        return sameHost&&u.getPort()==h.getPort()&&a.equals(b)&&Objects.equals(u.getQuery(),h.getQuery())&&Objects.equals(u.getFragment(),h.getFragment());
      }catch(Exception e){return false;}
    }
    private void home(){if(active==null)return;if(fullscreen){active.session.exitFullScreen();setFull(false);}if(active.media!=null)active.media.pause();if(active.home||active.deferred||active.recovery.lost()||!isHomePage(active))go(homeUrl);}
    private boolean backPage(){
      if(fullscreen){active.session.exitFullScreen();setFull(false);return true;}
      if(active==null)return false;resetScrollChrome();
      if(linkedAppReturn!=null&&linkedAppReturn.from==active)linkedAppReturn=null;
      active.clearAppSource();
      // Visit each real history entry in the selected session before closing
      // a linked tab. Only after its history is exhausted return to its opener.
      Tab t=active;boolean hasOpener=linkedOpener(t)!=null;
      boolean canGoBack=!t.home&&t.back&&t.session.isOpen();
      ArrayList<String> entries=null;int index=-1;
      if(canGoBack&&hasOpener&&stateMatchesUrl(t.lastSessionState,t.url)){
        try{
          GeckoSession.SessionState state=t.lastSessionState;
          index=state.getCurrentIndex();entries=new ArrayList<>();
          for(int i=0;i<=index;i++)entries.add(state.get(i).getUri());
        }catch(RuntimeException ignored){entries=null;index=-1;}
      }
      TabSessionBinding.BackAction action=TabSessionBinding.backAction(canGoBack,hasOpener,entries,index);
      if(action==TabSessionBinding.BackAction.HISTORY){t.dnsAttempt.complete();t.session.goBack();return true;}
      if(action==TabSessionBinding.BackAction.OPENER){closeTab(t);return true;}
      if(!isHomePage(active)){home();return true;}return false;
    }
    private void setFull(boolean full){if(fullscreen==full)return;gecko.resetPullVisual();fullscreen=full;resetScrollChrome();if(full){previousOrientation=getRequestedOrientation();setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);}else setRequestedOrientation(previousOrientation);applyChromeVisibility();refreshTabletTabs();bars(full);}
    private boolean verifiedConnection(Tab t){
      return t!=null&&!t.home&&!t.deferred&&!t.recovery.lost()&&!t.waitingRecoveryPage
        &&t.pendingUrl==null&&t.session.isOpen()&&t.secure&&PrivacyRules.sameSecureOrigin(t.url,t.secureOrigin);
    }
    private void presentAddress(boolean editing){
      if(address==null)return;
      if(securityIndicator!=null){
        boolean web=active!=null&&!active.home&&BrowserRules.webUrl(active.url);
        boolean priv=active!=null&&active.privateMode;
        securityIndicator.showState(PrivacyRules.connectionIcon(editing,web,verifiedConnection(active),priv));
      }
      String url=active==null||active.home?"":active.url;
      address.setGravity(editing?Gravity.START|Gravity.CENTER_VERTICAL:Gravity.CENTER);
      address.setHorizontallyScrolling(editing);
      address.setEllipsize(editing?null:android.text.TextUtils.TruncateAt.START);
      String shown=editing?url:BrowserRules.displayAddress(url);
      if(!shown.equals(address.getText().toString()))address.setText(shown);
      if(editing)address.selectAll();else address.scrollTo(0,0);
    }
    private void refreshTabletTabs(){if(tabletTabStrip!=null&&!closing)tabletTabStrip.update(responsive,fullscreen||clearingBrowsingData,tabs,active);}
    private void sync(){refreshTabletTabs();applyPhoneTheme();if(closing||active==null||address==null)return;if(!address.hasFocus())presentAddress(false);progress.setProgress(active.progress);progress.setAlpha(active.home||active.deferred||active.progress>=100?0:1);updateBookmarkButton();tabsButton.setText(""+tabs.size());back.setAlpha(linkedOpener(active)!=null||active.back||!isHomePage(active)?1f:.4f);forward.setAlpha(active.forward&&!active.home?1f:.4f);}
    private void captureTabPreview(Tab t){
      if(closing||t==null||t!=active||t.home||t.deferred||t.recovery.lost()||t.waitingRecoveryPage||gecko==null||gecko.getSession()!=t.session||!gecko.isAttachedToWindow())return;
      String url=t.url;int generation=++t.previewGeneration;final PullRefreshView source=gecko;
      try{source.capturePixels().accept(result->runOnUiThread(()->{
        if(closing||!tabs.contains(t)||t!=active||gecko!=source||gecko.getSession()!=t.session||t.home||generation!=t.previewGeneration||!url.equals(t.url)||!(result instanceof Bitmap))return;
        Bitmap image=(Bitmap)result;if(image.getWidth()<=0||image.getHeight()<=0)return;
        // A transient black compositor frame must not replace a good thumbnail.
        if(nearlyBlack(image)&&t.thumbnail!=null&&url.equals(t.thumbnailUrl)&&!nearlyBlack(t.thumbnail))return;
        boolean large=windowLayout().expanded;
        float scale=Math.min(1f,Math.min((large?480f:360f)/image.getWidth(),(large?600f:480f)/image.getHeight()));
        t.thumbnail=Bitmap.createScaledBitmap(image,Math.max(1,Math.round(image.getWidth()*scale)),Math.max(1,Math.round(image.getHeight()*scale)),true);t.thumbnailUrl=url;
        ImageView card=tabPreviewViews.get(t);if(card!=null&&tabsDialog!=null&&tabsDialog.isShowing()){card.setPadding(0,0,0,0);card.setImageBitmap(t.thumbnail);card.setScaleType(tabLayout!=null&&tabLayout.expanded?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);card.setBackground(rounded(BG,16));}
      }),err->{});}catch(RuntimeException ignored){}
    }
    private void showTabs(){
      if(tabsDialog!=null&&tabsDialog.isShowing())return;
      displayGeneration++;pendingOverviewTab=null;overviewReturn=false;
      hideKey();captureTabPreview(active);
      Dialog d=new Dialog(this);tabsDialog=d;d.requestWindowFeature(Window.FEATURE_NO_TITLE);
      final int tabsBackground=0xfff4f7f7;
      final int tabBadgeWidth=36,tabBadgeHeight=34,tabBadgeRadius=8;
      LinearLayout screen=column();screen.setBackgroundColor(tabsBackground);
      LinearLayout header=row();header.setPadding(dp(14),0,dp(14),0);header.setBackgroundColor(tabsBackground);screen.addView(header,new LinearLayout.LayoutParams(-1,dp(64)));
      FrameLayout countSlot=new FrameLayout(this);header.addView(countSlot,new LinearLayout.LayoutParams(-1,-1));
      tabsHeading=text(String.valueOf(tabs.size()),16,INK);tabsHeading.setTypeface(null,Typeface.BOLD);
      GradientDrawable countBox=rounded(Color.TRANSPARENT,tabBadgeRadius);countBox.setStroke(dp(2),ADDRESS_ICON_COLOR);tabsHeading.setBackground(countBox);
      tabsHeading.setContentDescription("열린 탭 "+tabs.size()+"개");countSlot.addView(tabsHeading,new FrameLayout.LayoutParams(dp(tabBadgeWidth),dp(tabBadgeHeight),Gravity.CENTER));
      ScrollView scroll=new ScrollView(this);tabsScroll=scroll;scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setOnDragListener(this::onTabDrag);screen.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
      tabsGrid=column();tabsGrid.setPadding(dp(10),dp(12),dp(10),dp(12));scroll.addView(tabsGrid,new ScrollView.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL));
      scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)scheduleResizeUi();});
      LinearLayout footer=row();footer.setBackgroundColor(tabsBackground);footer.setPadding(dp(14),dp(8),dp(14),dp(8));screen.addView(footer,new LinearLayout.LayoutParams(-1,dp(64)));
      footer.setGravity(Gravity.CENTER);
      // Match the tab counter's graphic dimensions, while keeping a 48dp touch target.
      FrameLayout plusTarget=new FrameLayout(this);plusTarget.setContentDescription("새 탭");plusTarget.setFocusable(true);
      plusTarget.setOnClickListener(v->{if(tabs.size()<12){d.dismiss();createTab(true,true);}else toast("최대 12개 탭");});
      View plus=new View(this){
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override protected void onDraw(Canvas canvas){
          super.onDraw(canvas);ink.setColor(0xff39796f);ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(dp(3));ink.setStrokeCap(Paint.Cap.ROUND);
          float x=getWidth()/2f,y=getHeight()/2f,r=dp(7);canvas.drawLine(x-r,y,x+r,y,ink);canvas.drawLine(x,y-r,x,y+r,ink);
        }
      };
      plus.setBackground(rounded(MINT,tabBadgeRadius));plus.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      plusTarget.addView(plus,new FrameLayout.LayoutParams(dp(tabBadgeWidth),dp(tabBadgeHeight),Gravity.CENTER));
      footer.addView(plusTarget,new LinearLayout.LayoutParams(dp(48),dp(48)));
      d.setOnDismissListener(x->{endTabDrag();tabPreviewViews.clear();tabCardViews.clear();tabsScroll=null;tabsDialog=null;tabsGrid=null;tabsHeading=null;tabLayout=null;overviewReturn=true;handler.post(this::finishOverviewReturn);});
      d.setContentView(screen);renderTabGrid();d.show();Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-1);w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setStatusBarColor(tabsBackground);w.setNavigationBarColor(tabsBackground);w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
    }
    private void reflowTabGrid(){
      if(tabsGrid==null||tabsDialog==null||!tabsDialog.isShowing())return;
      ResponsiveLayout next=tabWindowLayout();if(next.sameGrid(tabLayout))return;
      Tab anchor=null;int scrollY=tabsScroll==null?0:tabsScroll.getScrollY();
      for(Tab t:tabs){View card=tabCardViews.get(t);if(card!=null&&card.getParent() instanceof View){
        View row=(View)card.getParent();if(row.getBottom()>=scrollY){anchor=t;break;}
      }}
      endTabDrag();renderTabGrid();
      final Tab keep=anchor;final ScrollView scroll=tabsScroll;
      if(scroll!=null)scroll.post(()->{
        if(tabsScroll!=scroll)return;View card=tabCardViews.get(keep);
        if(card!=null&&card.getParent() instanceof View)scroll.scrollTo(0,((View)card.getParent()).getTop());
        else scroll.scrollTo(0,scrollY);
      });
    }
    private LinearLayout.LayoutParams tabCardParams(ResponsiveLayout l){
      LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(l.tabCardHeight),1);
      cp.setMargins(dp(l.tabMargin),dp(l.tabMargin),dp(l.tabMargin),dp(l.tabMargin+2));return cp;
    }
    private void renderTabGrid(){
      if(tabsGrid==null||tabsDialog==null)return;
      ResponsiveLayout l=tabWindowLayout();tabLayout=l;
      ScrollView.LayoutParams grid=(ScrollView.LayoutParams)tabsGrid.getLayoutParams();
      grid.width=l.expanded?dp(l.tabGridWidth):-1;grid.gravity=Gravity.CENTER_HORIZONTAL;tabsGrid.setLayoutParams(grid);
      tabsGrid.setPadding(dp(l.tabGridPadding),dp(12),dp(l.tabGridPadding),dp(12));
      tabPreviewViews.clear();tabCardViews.clear();tabsGrid.removeAllViews();tabsHeading.setText(String.valueOf(tabs.size()));tabsHeading.setContentDescription("열린 탭 "+tabs.size()+"개");
      final int columns=l.tabColumns;
      for(int start=0;start<tabs.size();start+=columns){
        LinearLayout rr=row();rr.setGravity(Gravity.TOP);tabsGrid.addView(rr,new LinearLayout.LayoutParams(-1,-2));
        for(int j=0;j<columns;j++){int index=start+j;if(index>=tabs.size()){rr.addView(new View(this),tabCardParams(l));continue;}
          Tab t=tabs.get(index);LinearLayout card=column();tabCardViews.put(t,card);styleTabCard(t);
          card.setPadding(dp(4),dp(3),dp(4),dp(4));card.setClipToOutline(true);
          rr.addView(card,tabCardParams(l));
          LinearLayout titleBar=row();titleBar.setPadding(dp(4),0,0,0);card.addView(titleBar,new LinearLayout.LayoutParams(-1,dp(43)));
          String name=(t.privateMode?"시크릿 · ":"")+(t.home?"새 탭":BrowserRules.siteName(t.url,t.title));TextView title=sheetText(name,l.expanded?15:14,t==active?MINT_INK:INK);title.setTypeface(null,Typeface.BOLD);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(dp(4),0,0,0);titleBar.addView(title,new LinearLayout.LayoutParams(0,-1,1));
          TextView close=text("×",24,t==active?MINT_INK:MUTED);close.setContentDescription("탭 닫기 "+name);titleBar.addView(close,new LinearLayout.LayoutParams(dp(36),-1));close.setOnClickListener(v->{closeTab(t);renderTabGrid();});
          ImageView preview=new ImageView(this);preview.setBackground(rounded(BG,16));preview.setClipToOutline(true);preview.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
          if(t.home){preview.setImageResource(R.drawable.ic_launcher);preview.setPadding(dp(35),dp(28),dp(35),dp(28));}
          else if(t.thumbnail!=null&&t.url.equals(t.thumbnailUrl)){preview.setImageBitmap(t.thumbnail);preview.setScaleType(l.expanded?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);}
          else{preview.setImageResource(android.R.drawable.ic_menu_view);preview.setPadding(dp(48),dp(39),dp(48),dp(39));}
          card.addView(preview,new LinearLayout.LayoutParams(-1,0,1));if(!t.home)tabPreviewViews.put(t,preview);
          card.setContentDescription(name+(t==active?" · 현재 탭":t.deferred?" · 연결 대기":""));
          View.OnClickListener open=v->chooseOverviewTab(t);
          card.setOnClickListener(open);title.setOnClickListener(open);preview.setOnClickListener(open);
          View.OnLongClickListener reorder=v->startTabDrag(t,card);
          card.setOnLongClickListener(reorder);title.setOnLongClickListener(reorder);preview.setOnLongClickListener(reorder);
        }
      }
    }
    // Reorder existing Tab objects only; never detach, recreate or navigate their sessions.
    private void styleTabCard(Tab t){
      LinearLayout card=tabCardViews.get(t);if(card==null)return;
      GradientDrawable outline=rounded(t==active?MINT:0xffdfe7e7,23);
      if(t==dropTab&&t!=draggedTab)outline.setStroke(dp(3),0xff279e87);
      card.setBackground(outline);card.setAlpha(t==draggedTab?.48f:1f);
    }
    private boolean startTabDrag(Tab t,View card){
      if(tabsDialog==null||tabsScroll==null||!liveTab(t)||tabs.size()<2)return false;
      boolean started=card.startDragAndDrop(ClipData.newPlainText("KARY tab",""),new View.DragShadowBuilder(card),t,0);
      if(started)card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
      return started;
    }
    private Tab tabAtDragPoint(){
      if(tabsScroll==null)return null;
      int[] origin=new int[2];tabsScroll.getLocationOnScreen(origin);
      float x=origin[0]+dragX,y=origin[1]+dragY;
      Tab nearest=null;float distance=Float.MAX_VALUE;
      // A nearest center also accepts drops in the gaps between cards.
      for(Tab t:tabs){
        View card=tabCardViews.get(t);if(card==null||!card.isShown())continue;
        int[] pos=new int[2];card.getLocationOnScreen(pos);
        float dx=x-(pos[0]+card.getWidth()/2f),dy=y-(pos[1]+card.getHeight()/2f),d=dx*dx+dy*dy;
        if(d<distance){nearest=t;distance=d;}
      }
      return nearest;
    }
    private void setTabDropTarget(Tab target){
      if(dropTab==target)return;Tab old=dropTab;dropTab=target;styleTabCard(old);styleTabCard(target);
    }
    private int dragScrollDirection(){
      if(tabsScroll==null||draggedTab==null)return 0;
      int edge=Math.min(dp(54),tabsScroll.getHeight()/4);
      if(dragY<edge&&tabsScroll.canScrollVertically(-1))return -1;
      if(dragY>tabsScroll.getHeight()-edge&&tabsScroll.canScrollVertically(1))return 1;
      return 0;
    }
    private void scrollTabDrag(){
      int direction=dragScrollDirection();if(direction==0)return;
      tabsScroll.scrollBy(0,direction*dp(13));setTabDropTarget(tabAtDragPoint());
      handler.postDelayed(tabDragScrollTick,32);
    }
    private void endTabDrag(){
      handler.removeCallbacks(tabDragScrollTick);Tab source=draggedTab,target=dropTab;
      draggedTab=null;dropTab=null;styleTabCard(source);styleTabCard(target);
    }
    private boolean onTabDrag(View view,DragEvent event){
      switch(event.getAction()){
        case DragEvent.ACTION_DRAG_STARTED:
          if(!(event.getLocalState() instanceof Tab)||!liveTab((Tab)event.getLocalState()))return false;
          draggedTab=(Tab)event.getLocalState();dropTab=draggedTab;styleTabCard(draggedTab);return true;
        case DragEvent.ACTION_DRAG_ENTERED:return draggedTab!=null;
        case DragEvent.ACTION_DRAG_LOCATION:
          if(draggedTab==null)return false;
          dragX=event.getX();dragY=event.getY();setTabDropTarget(tabAtDragPoint());
          handler.removeCallbacks(tabDragScrollTick);if(dragScrollDirection()!=0)handler.postDelayed(tabDragScrollTick,32);
          return true;
        case DragEvent.ACTION_DRAG_EXITED:
          handler.removeCallbacks(tabDragScrollTick);setTabDropTarget(null);return true;
        case DragEvent.ACTION_DROP:
          if(draggedTab==null)return false;
          dragX=event.getX();dragY=event.getY();Tab source=draggedTab,target=tabAtDragPoint();
          endTabDrag();
          if(TabSessionBinding.moveTo(tabs,source,target)){persistTabs();renderTabGrid();}
          return true;
        case DragEvent.ACTION_DRAG_ENDED:endTabDrag();return true;
        default:return false;
      }
    }
    private void closeTab(Tab t){
      int index=tabs.indexOf(t);if(index<0)return;boolean wasActive=t==active;
      Tab opener=linkedOpener(t);
      Tab next=TabSessionBinding.closeTarget(tabs,t,opener);
      if(linkedAppReturn!=null&&linkedAppReturn.from==t)linkedAppReturn=null;
      // If an intermediate opener closes, its children return to the nearest live ancestor.
      for(Tab child:tabs)if(child.linkOpener==t)child.linkOpener=opener;
      t.linkOpener=null;t.clearAppSource();
      if(wasActive){
        if(fullscreen){if(t.session.isOpen())t.session.exitFullScreen();setFull(false);}
        if(t.session.isOpen())runtime.getWebExtensionController().setTabActive(t.session,false);
        if(gecko.getSession()==t.session)bindTabDisplay(null,true);
        active=null;removeHomePanel();
      }
      offlineCapture.forget(t.session);if(t.media!=null)t.media.stop();clearMedia(t);tabs.remove(t);t.thumbnail=null;t.siteIcon=null;t.siteIconPage="";t.siteIconPng="";t.lastSessionState=null;t.previewGeneration++;
      if(t.session.isOpen())t.session.close();
      if(tabs.isEmpty())createTab(true,true);
      else if(wasActive)select(liveTab(next)?next:tabs.get(Math.min(index,tabs.size()-1)));
      else sync();
      persistTabs();
    }
    private void restoreTabs(){
      restoringTabs=true;JSONArray saved=read("open_tabs");int selected=prefs.getInt("open_tab_index",0);Tab target=null;
      for(int i=0;i<saved.length()&&tabs.size()<12;i++){
        JSONObject item=saved.optJSONObject(i);if(item==null)continue;
        String url=item.optString("url","");boolean home=item.optBoolean("home",false);if(!home&&!BrowserRules.webUrl(url))continue;
        boolean deferred=!home&&item.optBoolean("deferred",false);
        Tab t=createTab(!deferred,false);t.home=home;t.deferred=deferred;t.url=home?"":url;t.title=item.optString("title",home?"새 탭":url);
        t.desktop=item.optBoolean("desktop",false);applyDesktopMode(t);if(!home&&!deferred){t.pendingUrl=url;t.progress=1;}if(i==selected)target=t;
      }
      if(tabs.isEmpty()){if(prefs.getBoolean(BLANK_AFTER_RESET,false))createBlankTab();else createTab(true,true);}else select(target==null?tabs.get(0):target);
      restoringTabs=false;persistTabs();
    }
    private void saveTabSnapshot(SharedPreferences.Editor edit,boolean forReset)throws JSONException{
      JSONArray saved=new JSONArray();int selected=0;
      for(Tab t:tabs){
        if(t.privateMode)continue;
        String url=t.pendingUrl!=null?t.pendingUrl:t.url;
        // Internal extension pages are not web tabs; retain their slot as a blank tab during a reset.
        boolean home=t.home||!BrowserRules.webUrl(url);
        if(t==active)selected=saved.length();
        JSONObject item=new JSONObject();item.put("url",home?"":url);item.put("title",home?"새 탭":t.title);
        item.put("home",home);item.put("desktop",t.desktop);item.put("deferred",!home&&(forReset||t.deferred));saved.put(item);
      }
      String snapshot=saved.toString();lastTabSnapshot=selected+":"+snapshot;
      edit.putString("open_tabs",snapshot).putInt("open_tab_index",selected);
      if(saved.length()>0&&!forReset)edit.remove(BLANK_AFTER_RESET);else if(saved.length()==0)edit.putBoolean(BLANK_AFTER_RESET,true);
    }
    private void persistTabs(){
      refreshTabletTabs();
      if(restoringTabs||closing||clearingBrowsingData||prefs==null||active==null||prefs.getBoolean(RESET_PENDING,false))return;
      try{String previous=lastTabSnapshot;SharedPreferences.Editor edit=prefs.edit();saveTabSnapshot(edit,false);if(!lastTabSnapshot.equals(previous))edit.apply();}catch(JSONException ignored){}
    }
    private JSONArray read(String key){try{return new JSONArray(prefs.getString(key,"[]"));}catch(Exception e){return new JSONArray();}}
    private void record(JSONArray a,String key,Tab t){if(t.privateMode||!liveTab(t)||prefs.getBoolean(RESET_PENDING,false)||!BrowserRules.webUrl(t.url))return;try{for(int i=a.length()-1;i>=0;i--)if(t.url.equals(a.getJSONObject(i).optString("url")))a.remove(i);JSONObject j=new JSONObject();j.put("url",t.url);j.put("title",t.title);a.put(j);while(a.length()>200)a.remove(0);prefs.edit().putString(key,a.toString()).apply();}catch(Exception ignored){}}
    private boolean bookmarked(String url){
      if(bookmarks==null||!BrowserRules.webUrl(url))return false;
      for(int i=0;i<bookmarks.length();i++){JSONObject item=bookmarks.optJSONObject(i);if(item!=null&&url.equals(item.optString("url")))return true;}
      return false;
    }
    private void updateBookmarkButton(){
      if(shield==null)return;
      boolean canSave=active!=null&&!active.home&&BrowserRules.webUrl(active.url);
      boolean saved=canSave&&bookmarked(active.url);
      shield.setContentDescription(saved?"북마크 해제":canSave?"북마크 추가":"북마크 목록");shield.invalidate();
    }
    private void toggleBookmark(){
      if(active!=null&&active.privateMode){toast("시크릿 탭에서는 북마크를 변경하지 않습니다.");return;}
      if(active==null||active.home||!BrowserRules.webUrl(active.url)){hideKey();items(true);return;}
      if(bookmarked(active.url)){
        for(int i=bookmarks.length()-1;i>=0;i--){JSONObject item=bookmarks.optJSONObject(i);if(item!=null&&active.url.equals(item.optString("url")))bookmarks.remove(i);}
        prefs.edit().putString("bookmarks",bookmarks.toString()).apply();toast("북마크 해제");
      }else{record(bookmarks,"bookmarks",active);
        if(active.siteIcon!=null&&SiteIconPolicy.sameOrigin(active.url,active.siteIconPage))rememberBookmarkIcon(active.siteIconPage,active.siteIconPng,active.siteIcon);
        toast("북마크 저장");}
      updateBookmarkButton();
    }
    private String bookmarkLabel(JSONObject item){
      return BrowserRules.bookmarkName(item.optString("custom_name",""),item.optString("url"),item.optString("title"));
    }
    private JSONObject findBookmark(String url){
      for(int i=bookmarks.length()-1;i>=0;i--){JSONObject item=bookmarks.optJSONObject(i);if(item!=null&&url.equals(item.optString("url")))return item;}
      return null;
    }
    private void saveBookmarkChanges(){
      prefs.edit().putString("bookmarks",bookmarks.toString()).apply();updateBookmarkButton();
    }
    private void editBookmarkName(String url,Runnable refresh){
      JSONObject item=findBookmark(url);if(item==null)return;
      LinearLayout body=column();body.setPadding(dp(20),dp(8),dp(20),dp(8));
      EditText input=new EditText(this);input.setSingleLine(true);input.setTextSize(16);input.setHint("북마크 이름");
      input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
      input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
      input.setText(bookmarkLabel(item));input.selectAll();body.addView(input,new LinearLayout.LayoutParams(-1,dp(54)));
      AlertDialog editor=PopupStyle.alert(this).setTitle("북마크 이름 수정").setView(body)
        .setNegativeButton("취소",null).setPositiveButton("저장",null).create();
      editor.setOnShowListener(v->{
        input.requestFocus();
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
          String name=input.getText().toString().trim();
          if(name.isEmpty()){input.setError("이름을 입력해 주세요.");return;}
          JSONObject current=findBookmark(url);if(current==null){editor.dismiss();refresh.run();return;}
          try{current.put("custom_name",name);saveBookmarkChanges();editor.dismiss();refresh.run();toast("북마크 이름을 수정했습니다.");}
          catch(JSONException e){input.setError("이름을 저장하지 못했습니다.");}
        });
      });
      if(editor.getWindow()!=null)editor.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
      editor.show();PopupStyle.finishAlert(editor);
    }
    private void bookmarkActions(String url,Runnable refresh){
      JSONObject item=findBookmark(url);if(item==null)return;
      PopupStyle.alert(this).setTitle(bookmarkLabel(item)).setItems(new String[]{"이름 수정","삭제"},(d,which)->{
        if(which==0){editBookmarkName(url,refresh);return;}
        JSONObject current=findBookmark(url);if(current==null)return;
        PopupStyle.alert(this).setTitle("북마크 삭제").setMessage(bookmarkLabel(current)+"\n이 북마크를 삭제할까요?")
          .setNegativeButton("취소",null).setPositiveButton("삭제",(confirm,w)->{
            for(int i=bookmarks.length()-1;i>=0;i--){JSONObject entry=bookmarks.optJSONObject(i);if(entry!=null&&url.equals(entry.optString("url")))bookmarks.remove(i);}
            saveBookmarkChanges();refresh.run();toast("북마크를 삭제했습니다.");
          }).show();
      }).show();
    }
    private LinearLayout popupSiteRow(LinearLayout list){
      LinearLayout line=row();line.setMinimumHeight(dp(66));line.setPadding(dp(10),dp(6),dp(8),dp(6));
      line.setBackground(PopupStyle.card(this));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(8);
      list.addView(line,p);return line;
    }
    // Keep only icons associated with bookmarks, not a separate browsing-history cache.
    // Prefer the exact page's favicon over a same-site fallback.
    private Bitmap decodeBookmarkIcon(JSONObject item){
      String png=item.optString("icon_png");
      if(png.isEmpty()||png.length()>SiteIconPolicy.MAX_BASE64)return null;
      try{byte[] raw=android.util.Base64.decode(png,android.util.Base64.NO_WRAP);if(!SiteIconPolicy.validPng(raw))return null;
        Bitmap b=BitmapFactory.decodeByteArray(raw,0,raw.length);return b!=null&&b.getWidth()<=SiteIconPolicy.MAX_SIDE&&b.getHeight()<=SiteIconPolicy.MAX_SIDE?b:null;
      }catch(RuntimeException e){return null;}
    }
    private Bitmap bookmarkIcon(JSONObject item){
      String url=item.optString("url");
      for(Tab t:tabs)if(t.siteIcon!=null&&!t.home&&SiteIconPolicy.sameDocument(url,t.siteIconPage))return t.siteIcon;
      Bitmap stored=decodeBookmarkIcon(item);if(stored!=null)return stored;
      for(Tab t:tabs)if(t.siteIcon!=null&&!t.home&&SiteIconPolicy.sameOrigin(url,t.siteIconPage))return t.siteIcon;
      return null;
    }
    private void rememberBookmarkIcon(String page,String png,Bitmap bitmap){
      if(bookmarks==null||png.isEmpty()||png.length()>SiteIconPolicy.MAX_BASE64||bitmap==null)return;
      boolean changed=false;
      for(int i=0;i<bookmarks.length();i++){
        JSONObject item=bookmarks.optJSONObject(i);if(item==null)continue;
        String url=item.optString("url"),oldPng=item.optString("icon_png");
        boolean exact=SiteIconPolicy.sameDocument(url,page),oldExact=item.optBoolean("icon_exact");
        if(!SiteIconPolicy.shouldReplaceBookmarkIcon(url,!oldPng.isEmpty(),page))continue;
        if(!png.equals(oldPng)||exact!=oldExact){
          try{item.put("icon_exact",exact);item.put("icon_png",png);changed=true;}catch(JSONException ignored){}
        }
        BookmarkIconView view=bookmarkIconViews.get(url);if(view!=null)view.showBitmap(bitmap);
      }
      if(changed)prefs.edit().putString("bookmarks",bookmarks.toString()).apply();
    }
    private final class BookmarkIconView extends FrameLayout{
      private final TextView fallback;private final ImageView image;
      BookmarkIconView(String mark){super(MainActivity.this);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        fallback=text(mark,18,MINT_INK);fallback.setTypeface(null,Typeface.BOLD);fallback.setBackground(rounded(0xffdff5ee,12));
        addView(fallback,new FrameLayout.LayoutParams(-1,-1));
        image=new ImageView(MainActivity.this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setPadding(dp(2),dp(2),dp(2),dp(2));
        image.setBackground(rounded(Color.TRANSPARENT,10));image.setClipToOutline(true);addView(image,new FrameLayout.LayoutParams(-1,-1));showBitmap(null);
      }
      void showBitmap(Bitmap bitmap){image.setImageBitmap(bitmap);image.setVisibility(bitmap==null?View.GONE:View.VISIBLE);fallback.setVisibility(bitmap==null?View.VISIBLE:View.GONE);}
    }
    private LinearLayout popupSiteLabel(String title,String url){return popupSiteLabel(title,url,null);}
    private LinearLayout popupSiteLabel(String title,String url,JSONObject bookmark){
      LinearLayout hit=row();hit.setMinimumHeight(dp(54));hit.setFocusable(true);hit.setBackground(PopupStyle.pressable(this,Color.TRANSPARENT,12));
      String safeTitle=title==null||title.trim().isEmpty()?BrowserRules.siteName(url,""):title.trim();
      String mark=safeTitle.substring(0,safeTitle.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT);
      if(bookmark!=null){BookmarkIconView icon=new BookmarkIconView(mark);icon.showBitmap(bookmarkIcon(bookmark));bookmarkIconViews.put(url,icon);hit.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));}
      else{TextView icon=text(mark,18,MINT_INK);icon.setTypeface(null,Typeface.BOLD);icon.setBackground(rounded(0xffdff5ee,12));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);hit.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));}
      LinearLayout copy=column();copy.setPadding(dp(12),dp(4),dp(4),dp(4));hit.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
      TextView label=sheetText(safeTitle,15,INK);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));label.setPadding(0,0,0,0);
      label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(label,new LinearLayout.LayoutParams(-1,-2));
      String host=Uri.parse(url).getHost();if(host!=null&&!host.isEmpty()){
        TextView sub=sheetText(host,12,MUTED);sub.setPadding(0,dp(3),0,0);sub.setSingleLine(true);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(sub,new LinearLayout.LayoutParams(-1,-2));
      }
      hit.setContentDescription(safeTitle+(host==null?"":", "+host));return hit;
    }
    private boolean moveBookmark(String source,String target){
      JSONObject from=findBookmark(source),to=findBookmark(target);if(from==null||to==null||from==to)return false;
      ArrayList<Object> ordered=new ArrayList<>();for(int i=0;i<bookmarks.length();i++)ordered.add(bookmarks.opt(i));
      // Bookmarks are rendered newest-first (reverse storage order). Moving the
      // original object to the target index preserves every icon/name field.
      if(!TabSessionBinding.moveTo(ordered,from,to))return false;
      JSONArray updated=new JSONArray();for(Object item:ordered)updated.put(item);bookmarks=updated;saveBookmarkChanges();return true;
    }
    private final class BookmarkDragToken{
      final BookmarkDrag owner;final String url;
      BookmarkDragToken(BookmarkDrag owner,String url){this.owner=owner;this.url=url;}
    }
    private final class BookmarkDrag{
      final Dialog dialog;final LinearLayout list;final ScrollView scroll;
      final LinkedHashMap<String,LinearLayout> cards=new LinkedHashMap<>();
      String source,target;float pointY;
      final Runnable tick=this::autoScroll;
      BookmarkDrag(Dialog dialog,LinearLayout list){this.dialog=dialog;this.list=list;scroll=(ScrollView)list.getParent();scroll.setOnDragListener(this::onDrag);}
      void clearRows(){finish();cards.clear();}
      void add(String url,LinearLayout card,View label){
        cards.put(url,card);View.OnLongClickListener drag=v->start(url,card);card.setOnLongClickListener(drag);label.setOnLongClickListener(drag);
      }
      boolean start(String url,View card){
        if(cards.size()<2||!dialog.isShowing()||!card.isAttachedToWindow())return true;
        if(card.startDragAndDrop(ClipData.newPlainText("KARY bookmark",""),new View.DragShadowBuilder(card),new BookmarkDragToken(this,url),0))
          card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        return true;
      }
      void style(String url){
        LinearLayout card=cards.get(url);if(card==null)return;
        GradientDrawable bg=PopupStyle.card(MainActivity.this);
        if(Objects.equals(url,target)&&!Objects.equals(url,source))bg.setStroke(dp(2),0xff279e87);
        card.setBackground(bg);card.setAlpha(Objects.equals(url,source)?.45f:1f);
      }
      void setTarget(String next){if(Objects.equals(next,target))return;String old=target;target=next;style(old);style(next);}
      String nearest(){
        int[] pos=new int[2];scroll.getLocationOnScreen(pos);float y=pos[1]+pointY,top=pos[1],bottom=top+scroll.getHeight();
        String nearest=null;float best=Float.MAX_VALUE;
        for(Map.Entry<String,LinearLayout> entry:cards.entrySet()){
          View card=entry.getValue();if(!card.isShown())continue;int[] p=new int[2];card.getLocationOnScreen(p);
          if(p[1]+card.getHeight()<=top||p[1]>=bottom)continue;
          float distance=Math.abs(y-(p[1]+card.getHeight()/2f));if(distance<best){best=distance;nearest=entry.getKey();}
        }
        return nearest;
      }
      int direction(){
        if(source==null)return 0;int edge=Math.min(dp(54),scroll.getHeight()/4);
        if(pointY<edge&&scroll.canScrollVertically(-1))return -1;
        if(pointY>scroll.getHeight()-edge&&scroll.canScrollVertically(1))return 1;
        return 0;
      }
      void autoScroll(){int dir=direction();if(dir==0||!dialog.isShowing())return;scroll.scrollBy(0,dir*dp(12));setTarget(nearest());handler.postDelayed(tick,32);}
      void finish(){handler.removeCallbacks(tick);String a=source,b=target;source=null;target=null;style(a);style(b);}
      boolean onDrag(View view,DragEvent e){
        switch(e.getAction()){
          case DragEvent.ACTION_DRAG_STARTED:
            if(!(e.getLocalState() instanceof BookmarkDragToken))return false;BookmarkDragToken token=(BookmarkDragToken)e.getLocalState();
            if(token.owner!=this||!cards.containsKey(token.url))return false;source=token.url;target=source;style(source);return true;
          case DragEvent.ACTION_DRAG_ENTERED:return source!=null;
          case DragEvent.ACTION_DRAG_LOCATION:
            if(source==null)return false;pointY=e.getY();setTarget(nearest());handler.removeCallbacks(tick);if(direction()!=0)handler.postDelayed(tick,32);return true;
          case DragEvent.ACTION_DRAG_EXITED:handler.removeCallbacks(tick);setTarget(null);return true;
          case DragEvent.ACTION_DROP:
            if(source==null)return false;pointY=e.getY();String from=source,to=nearest();finish();
            if(to!=null&&moveBookmark(from,to))renderBookmarks(list,dialog,this);return true;
          case DragEvent.ACTION_DRAG_ENDED:finish();return true;
          default:return false;
        }
      }
    }
    private void renderBookmarks(LinearLayout list,Dialog dialog,BookmarkDrag drag){
      drag.clearRows();bookmarkIconViews.clear();list.removeAllViews();
      if(bookmarks.length()==0){list.addView(sheetText("저장된 북마크가 없습니다.",14,MUTED),new LinearLayout.LayoutParams(-1,dp(56)));return;}
      Runnable refresh=()->{if(dialog.isShowing())renderBookmarks(list,dialog,drag);};
      for(int i=bookmarks.length()-1;i>=0;i--){
        JSONObject item=bookmarks.optJSONObject(i);if(item==null)continue;
        String url=item.optString("url"),name=bookmarkLabel(item);if(!BrowserRules.webUrl(url))continue;
        LinearLayout line=popupSiteRow(list),label=popupSiteLabel(name,url,item);
        line.addView(label,new LinearLayout.LayoutParams(0,-2,1));label.setOnClickListener(v->{dialog.dismiss();go(url);});
        drag.add(url,line,label);
        TextView more=text("⋮",24,MUTED);more.setContentDescription(name+" 북마크 관리");more.setFocusable(true);more.setBackground(PopupStyle.pressable(this,Color.TRANSPARENT,12));
        line.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));more.setOnClickListener(v->bookmarkActions(url,refresh));
      }

    }
    private void items(boolean fav){
      LinearLayout list=column();
      if(fav){Dialog d=sheet("북마크",list);BookmarkDrag drag=new BookmarkDrag(d,list);bookmarkDialog=d;d.setOnDismissListener(v->{drag.clearRows();if(bookmarkDialog==d){bookmarkDialog=null;bookmarkIconViews.clear();}});renderBookmarks(list,d,drag);showSheet(d);return;}
      TextView clear=action("기록 삭제",false,()->{});
      Dialog d=sheet("방문 기록",list,clear);
      clear.setContentDescription("방문 기록 및 캐시 삭제 · 로그인 정보 유지");clear.setOnClickListener(v->{d.dismiss();confirmBrowsingDataReset();});
      if(history.length()==0)list.addView(sheetText("저장된 항목이 없습니다.",14,MUTED),new LinearLayout.LayoutParams(-1,dp(56)));
      for(int i=history.length()-1;i>=0;i--){
        JSONObject item=history.optJSONObject(i);if(item==null)continue;String url=item.optString("url");if(!BrowserRules.webUrl(url))continue;
        LinearLayout line=popupSiteRow(list),label=popupSiteLabel(item.optString("title"),url);
        line.addView(label,new LinearLayout.LayoutParams(-1,-2));label.setOnClickListener(v->{d.dismiss();go(url);});
      }
      showSheet(d);
    }
    private void confirmBrowsingDataReset(){
      PopupStyle.alert(this).setTitle("기록 삭제")
        .setMessage("방문 기록과 뒤로·앞으로 이동 기록, 네트워크·이미지 캐시를 지웁니다. 재생 중인 영상은 종료됩니다.\n\n로그인에 필요한 쿠키·인증 정보·사이트 저장소와 열린 탭 정보, 북마크, 오프라인 페이지, 다운로드 파일은 유지합니다. 탭은 다시 열 때 연결됩니다. 사이트 자체 저장소와 서버에 남은 시청 기록은 지워지지 않으며 탭에만 저장된 로그인 상태는 다시 로그인이 필요할 수 있습니다.")
        .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->clearBrowsingData()).show();
    }
    // Persist the reset marker first, so interrupted deletion never restores old tabs on launch.
    private void confirmFullReset(){
      PopupStyle.alert(this).setTitle("전체 개인정보 삭제").setMessage("방문 기록, 모든 열린 탭, 로그인 쿠키, 사이트 저장소, 캐시 및 사이트 권한을 삭제합니다. 다시 로그인해야 합니다. 북마크, 저장한 페이지, 사용자가 저장한 다운로드 파일은 유지됩니다.").setNegativeButton("취소",null).setPositiveButton("전체 삭제",(d,w)->{fullReset=true;clearBrowsingData();}).show();
    }
    private void clearBrowsingData(){
      if(closing||clearingBrowsingData)return;
      fullReset=fullReset||prefs.getBoolean("reset_full",false);
      clearingBrowsingData=true;gecko.resetPullVisual();resetScrollChrome();displayGeneration++;pendingOverviewTab=null;overviewReturn=false;
      SharedPreferences.Editor reset=prefs.edit().putBoolean(RESET_PENDING,true).putBoolean(BLANK_AFTER_RESET,true).remove("history");
      reset.putBoolean("reset_full",fullReset);
      if(fullReset)reset.remove("open_tabs").remove("open_tab_index");
      try{if(!fullReset&&!tabs.isEmpty())saveTabSnapshot(reset,true);}catch(JSONException e){clearingBrowsingData=false;showResetFailure();return;}
      boolean committed=reset.commit();
      if(!committed){clearingBrowsingData=false;showResetFailure();return;}
      history=new JSONArray();lastTabSnapshot="";browserFiles.cancelPending();sitePermissions.cancelPending();if(fullReset)sitePermissions.clearMediaDecisions();
      setIntent(new Intent(this,MainActivity.class).setAction(Intent.ACTION_MAIN));
      hideKey();if(tabsDialog!=null)tabsDialog.dismiss();tabPreviewViews.clear();
      if(fullscreen)setFull(false);
      ArrayList<Tab> oldTabs=new ArrayList<>(tabs);tabs.clear();active=null;mediaOwner=null;refreshTabletTabs();
      bindTabDisplay(null,true);removeHomePanel();
      presentAddress(false);applyPhoneTheme();progress.setAlpha(0);
      boolean closedSessions=true;
      for(GeckoSession s:new ArrayList<>(resetPendingSessions)){
        try{if(s.isOpen())s.close();resetPendingSessions.remove(s);}
        catch(RuntimeException e){closedSessions=false;}
      }
      for(Tab t:oldTabs){
        t.previewGeneration++;t.thumbnail=null;t.thumbnailUrl="";t.siteIcon=null;t.siteIconPage="";t.siteIconPng="";t.pendingUrl=null;t.lastSessionState=null;t.url="";t.title="";t.mediaTitle="";
        try{offlineCapture.forget(t.session);}catch(RuntimeException e){closedSessions=false;}
        try{if(t.media!=null)t.media.stop();}catch(RuntimeException e){closedSessions=false;}finally{t.media=null;t.playing=false;}
        if(t.session.isOpen()){
          try{t.session.stop();t.session.purgeHistory();runtime.getWebExtensionController().setTabActive(t.session,false);}catch(RuntimeException e){closedSessions=false;}
          try{t.session.close();}catch(RuntimeException e){closedSessions=false;resetPendingSessions.add(t.session);}
        }
      }
      PlaybackService.clear(this);
      clearingDialog=PopupStyle.alert(this).setTitle("탐색 데이터 삭제 중")
        .setMessage(fullReset?"로그인 및 사이트 데이터를 포함한 개인정보를 정리하고 있습니다.":"탭 정보와 로그인 정보는 유지하고 방문 기록 및 캐시를 정리하고 있습니다.").setCancelable(false).create();
      clearingDialog.show();PopupStyle.finishAlert(clearingDialog);
      final boolean stopped=closedSessions;
      // Only network/image caches. Do NOT clear cookies, DOM storage, HTTP auth,
      // permissions or site data: these can be required to stay signed in.
      // No old session may record or navigate while this operation is running.
      try{runtime.getStorageController().clearData(fullReset?StorageController.ClearFlags.ALL:StorageController.ClearFlags.ALL_CACHES).accept(
        value->runOnUiThread(()->clearViewerStorage(stopped)),
        error->runOnUiThread(()->clearViewerStorage(false)));
      }catch(RuntimeException e){clearViewerStorage(false);}
    }
    private void clearViewerStorage(boolean engineOk){
      if(closing||!clearingBrowsingData)return;
      offlinePages.clearViewerHistoryAndCache(()->{
        if(!fullReset){finishBrowsingDataReset(engineOk);return;}
        try{android.webkit.WebStorage.getInstance().deleteAllData();android.webkit.CookieManager.getInstance().removeAllCookies(ignored->{android.webkit.CookieManager.getInstance().flush();finishBrowsingDataReset(engineOk);});}
        catch(RuntimeException e){finishBrowsingDataReset(false);}
      },()->finishBrowsingDataReset(false));
    }
    private void finishBrowsingDataReset(boolean success){
      if(closing||!clearingBrowsingData)return;
      if(success)success=prefs.edit().remove(RESET_PENDING).remove("reset_full").commit();
      clearingBrowsingData=false;
      if(clearingDialog!=null){clearingDialog.dismiss();clearingDialog=null;}
      if(success){boolean all=fullReset;fullReset=false;restoreTabs();toast(all?"전체 개인정보 삭제 완료":"기록 삭제 완료 · 로그인 정보 유지");}
      else showResetFailure();
    }
    private void showResetFailure(){
      if(closing)return;
      PopupStyle.alert(this).setTitle("탐색 데이터 삭제 미완료")
        .setMessage("일부 데이터 삭제를 확인하지 못했습니다. 다시 시도하거나 앱을 닫아 주세요. 삭제가 완료될 때까지 이전 탭을 복원하지 않습니다.")
        .setCancelable(false).setPositiveButton("다시 시도",(d,w)->clearBrowsingData())
        .setNegativeButton("앱 종료",(d,w)->finish()).show();
    }
    // Compact menu-only icons, with the same rounded outline as the address controls.
    private boolean menuActive(int item){
      if(item==5)return active!=null&&active.desktop;
      if(item==7)return extensionEnabled(0);
      return false;
    }
    private class MenuIcon extends View {
      private final int item;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
      MenuIcon(int n){super(MainActivity.this);item=n;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
      @Override protected void onDraw(Canvas c){
        float size=dp(24);c.save();c.translate((getWidth()-size)/2f,(getHeight()-size)/2f);c.scale(size/24f,size/24f);
        paint.setColor(menuActive(item)?MINT:ADDRESS_ICON_COLOR);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
        Path p=new Path();
        switch(item){
          case 2: // bookmark list — Shield K in the shared menu outline style
            p.moveTo(12,3);p.lineTo(20,6);p.lineTo(20,12);p.quadTo(20,17,12,21);p.quadTo(4,17,4,12);p.lineTo(4,6);p.close();c.drawPath(p,paint);
            c.drawLine(9,8.5f,9,15.5f,paint);p.reset();p.moveTo(15,8.5f);p.lineTo(9,12);p.lineTo(15,15.5f);c.drawPath(p,paint);break;
          case 3: // history
            c.drawArc(4,4,20,20,210,310,false,paint);p.moveTo(4,4);p.lineTo(4,9);p.lineTo(9,9);c.drawPath(p,paint);c.drawLine(12,8,12,12,paint);c.drawLine(12,12,15,14,paint);break;
          case 4: // settings
            for(int i=0;i<48;i++){double angle=-Math.PI/2+i*Math.PI/24;float radius=i%6==2||i%6==3||i%6==4?9.5f:7.4f;float x=12+(float)Math.cos(angle)*radius,y=12+(float)Math.sin(angle)*radius;if(i==0)p.moveTo(x,y);else p.lineTo(x,y);}p.close();c.drawPath(p,paint);c.drawCircle(12,12,3,paint);break;
          case 5: // desktop mode
            c.drawRoundRect(2.5f,3.5f,21.5f,16.5f,2,2,paint);c.drawLine(12,16.5f,12,21,paint);c.drawLine(8,21,16,21,paint);break;
          case 6: // app information
            c.drawCircle(12,12,9,paint);c.drawLine(12,11,12,16,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(12,8,1,paint);break;
          case 7: // ad-blocking
            p.moveTo(12,3);p.lineTo(20,6);p.lineTo(20,12);p.quadTo(20,17,12,21);p.quadTo(4,17,4,12);p.lineTo(4,6);p.close();c.drawPath(p,paint);p.reset();p.moveTo(8.5f,12);p.lineTo(11,14.5f);p.lineTo(15.5f,9.5f);c.drawPath(p,paint);break;
          case 8: // offline page snapshot
            p.moveTo(5,3);p.lineTo(14,3);p.lineTo(19,8);p.lineTo(19,20);p.lineTo(5,20);p.close();c.drawPath(p,paint);
            c.drawLine(14,3,14,8,paint);c.drawLine(14,8,19,8,paint);c.drawLine(12,9,12,16,paint);c.drawLine(9,13,12,16,paint);c.drawLine(12,16,15,13,paint);break;
          case 10: // private tab
            c.drawRoundRect(3,9,21,20,3,3,paint);c.drawArc(7,2,17,14,180,180,false,paint);c.drawCircle(12,14,1,paint);break;
          case 9: // saved page archive
            c.drawRoundRect(3,7,21,20,2,2,paint);c.drawRoundRect(2,3,22,8,2,2,paint);c.drawLine(9,12,15,12,paint);break;
        }c.restore();
      }
    }
    private void menu(){
      if(clearingBrowsingData||prefs.getBoolean(RESET_PENDING,false))return;hideKey();
      Dialog d=new Dialog(this);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
      LinearLayout panel=column();menuPanel=panel;menuDialog=d;panel.setPadding(dp(8),dp(8),dp(8),dp(8));panel.setBackground(PopupStyle.background(this));panel.setClipToOutline(true);
      ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);scroll.setBackground(PopupStyle.background(this));scroll.setClipToOutline(true);scroll.addView(panel,new ScrollView.LayoutParams(-1,-2));
      int[] items={10,2,8,9,5,7,4,3,6};
      String[] labels={"새 시크릿 탭","북마크","현재 페이지 추가","저장한 페이지","데스크탑 모드","광고 차단","설정","방문 기록","앱 정보"};
      for(int i=0;i<items.length;i++){
        final int n=items[i];LinearLayout tile=row();tile.setFocusable(true);tile.setPadding(dp(6),0,dp(10),0);
        tile.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x1865ddc5),null,rounded(Color.WHITE,12)));
        panel.addView(tile,new LinearLayout.LayoutParams(-1,dp(52)));tile.addView(new MenuIcon(n),new LinearLayout.LayoutParams(dp(44),-1));
        TextView label=sheetText(labels[i],14,menuActive(n)?MINT_INK:INK);label.setPadding(dp(4),0,0,0);label.setSingleLine(true);tile.addView(label,new LinearLayout.LayoutParams(0,-1,1));
        if(n==5){TextView status=text(menuActive(n)?"✓":"",18,MINT_INK);tile.addView(status,new LinearLayout.LayoutParams(dp(23),-1));}
        tile.setContentDescription(labels[i]+(n==5?(menuActive(n)?" 켜짐":" 꺼짐"):n==8?" (오프라인 저장)":""));tile.setOnClickListener(v->{d.dismiss();menuAction(n);});
      }
      d.setContentView(scroll);d.setCanceledOnTouchOutside(true);
      d.setOnDismissListener(v->{if(menuDialog==d){menuDialog=null;menuPanel=null;}});
      d.show();Window w=d.getWindow();
      if(w!=null){
        w.setBackgroundDrawableResource(android.R.color.transparent);w.setGravity(Gravity.RIGHT|Gravity.BOTTOM);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        applyMenuLayout(d,responsive==null?windowLayout():responsive);
      }
    }
    private void applyMenuLayout(Dialog d,ResponsiveLayout l){
      Window w=d.getWindow();if(w==null||menuPanel==null)return;
      int usable=root.getHeight()-root.getPaddingTop()-root.getPaddingBottom();
      int limit=Math.max(dp(48),usable-dp(l.menuAnchorOffset+12));
      int rows=menuPanel.getChildCount();int rowHeight=l.fittingMenuRowHeight(pixelsToDp(limit),rows);
      for(int i=0;i<rows;i++){
        View tile=menuPanel.getChildAt(i);height(tile,rowHeight);
        if(tile instanceof LinearLayout&&((LinearLayout)tile).getChildCount()>1){
          View label=((LinearLayout)tile).getChildAt(1);if(label instanceof TextView)((TextView)label).setTextSize(l.expanded?15:14);
        }
      }
      int width=dp(l.menuWidth),height=Math.min(dp(rows*rowHeight+16),limit);
      w.setGravity(Gravity.RIGHT|(l.expanded?Gravity.TOP:Gravity.BOTTOM));
      w.setLayout(width,height);WindowManager.LayoutParams attrs=w.getAttributes();
      attrs.x=dp(8);attrs.y=dp(l.menuAnchorOffset);attrs.dimAmount=.16f;w.setAttributes(attrs);
    }
    private void menuAction(int n){switch(n){case 10:if(tabs.size()>=12)toast("최대 12개 탭");else{Tab t=createTab(true,false,true);select(t);toast("시크릿 탭 · 방문 기록 및 열린 탭 저장 안 함");}break;case 2:items(true);break;case 3:items(false);break;case 4:settings();break;case 5:toggleDesktopMode();break;case 6:updater.show();break;case 7:openBlockerOptions();break;case 8:saveCurrentOffline();break;case 9:offlinePages.showList(null);break;}}

    private void saveCurrentOffline(){
      Tab t=active;
      if(t!=null&&t.privateMode){toast("시크릿 탭에서는 오프라인 저장하지 않습니다.");return;}
      if(t==null||t.home||!BrowserRules.webUrl(t.url)||!t.session.isOpen()){toast("저장할 웹페이지를 먼저 열어 주세요.");return;}
      if(t.pendingUrl!=null||t.progress<100){toast("페이지 로딩이 끝난 후 저장해 주세요.");return;}
      String url=t.url;GeckoSession session=t.session;
      offlinePages.save(session,t.title,url,gecko,()->!closing&&tabs.contains(t)&&t.session==session&&url.equals(t.url));
    }

    private void openBlockerOptions(){WebExtension e=extensions[0];if(e==null||e.metaData==null||e.metaData.optionsPageUrl==null){toast("광고 차단 확장이 준비되지 않았습니다.");return;}if(tabs.size()>=12){toast("최대 12개 탭");return;}Tab t=createTab(true,false);t.home=false;t.url=e.metaData.optionsPageUrl;t.title="uBlock Origin";select(t);t.session.loadUri(t.url);}
    private void addHomepageSetting(LinearLayout list){
      LinearLayout section=column();section.setPadding(dp(12),dp(6),dp(12),dp(12));section.setBackground(PopupStyle.card(this));
      LinearLayout.LayoutParams sectionParams=new LinearLayout.LayoutParams(-1,-2);sectionParams.bottomMargin=dp(12);list.addView(section,sectionParams);
      LinearLayout heading=row();heading.setPadding(dp(4),0,dp(4),0);section.addView(heading,new LinearLayout.LayoutParams(-1,dp(36)));
      TextView label=sheetText("홈페이지",15,INK);label.setTypeface(null,Typeface.BOLD);label.setPadding(dp(4),0,0,0);heading.addView(label,new LinearLayout.LayoutParams(0,-1,1));
      EditText url=shortcutField("홈페이지 주소",homeUrl,true);url.setImeOptions(EditorInfo.IME_ACTION_DONE);url.setSelectAllOnFocus(false);
      TextView reset=text("기본값",13,MUTED);reset.setContentDescription("네이버 기본 홈페이지 주소 입력");reset.setOnClickListener(v->{url.setText(DEFAULT_HOME_URL);url.setError(null);});heading.addView(reset,new LinearLayout.LayoutParams(dp(64),-1));
      LinearLayout field=row();section.addView(field,new LinearLayout.LayoutParams(-1,dp(52)));field.addView(url,new LinearLayout.LayoutParams(0,-1,1));
      Runnable save=()->{
        String value=shortcutUrl(url.getText().toString());
        if(value.isEmpty()){url.setError("올바른 웹사이트 주소를 입력해 주세요.");url.requestFocus();return;}
        homeUrl=value;prefs.edit().putString("home_url",value).apply();url.setText(value);url.setError(null);
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(),0);
        url.clearFocus();list.requestFocus();sync();toast("홈페이지 저장 완료");
      };
      TextView saveButton=action("저장",true,save);saveButton.setContentDescription("홈페이지 저장");LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(66),-1);sp.leftMargin=dp(8);field.addView(saveButton,sp);
      url.setOnEditorActionListener((v,actionId,event)->{if(actionId==EditorInfo.IME_ACTION_DONE||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_DOWN)){save.run();return true;}return false;});
    }
    private boolean extensionEnabled(int n){return !extBusy[n]&&extensions[n]!=null&&extensions[n].metaData!=null&&extensions[n].metaData.enabled;}
    private void tintSettingSwitch(Switch sw){
      int[][] states={{android.R.attr.state_checked},{}};
      sw.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{MINT,0xffaebabb}));
      sw.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{0xffc3f3e8,0xffdfe5e5}));
    }
    // Login autofill is delegated to the Android-selected provider. KARY does
    // not implement a password vault or access the provider's stored credentials.
    private void applyAndroidAutofill(boolean enabled){
      if(gecko==null)return;
      gecko.setImportantForAutofill(enabled?View.IMPORTANT_FOR_AUTOFILL_YES:View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
      gecko.setAutofillEnabled(enabled);
      if(!enabled){
        android.view.autofill.AutofillManager manager=getSystemService(android.view.autofill.AutofillManager.class);
        if(manager!=null)manager.cancel();
      }
    }
    private LinearLayout settingsGroup(LinearLayout list,String title){
      TextView heading=sheetText(title,13,MUTED);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(dp(4),dp(2),0,dp(8));
      list.addView(heading,new LinearLayout.LayoutParams(-1,-2));
      LinearLayout group=column();group.setBackground(PopupStyle.card(this));group.setPadding(0,dp(4),0,dp(4));
      LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);list.addView(group,p);return group;
    }
    private void settingsDivider(LinearLayout group){
      View line=new View(this);line.setBackgroundColor(PopupStyle.LINE);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(1));p.leftMargin=dp(14);p.rightMargin=dp(14);group.addView(line,p);
    }
    private void addAndroidAutofillSetting(LinearLayout list){
      Switch sw=new Switch(this);sw.setText("안드로이드 자동 완성");sw.setTextColor(INK);sw.setTextSize(15);
      tintSettingSwitch(sw);sw.setPadding(dp(14),dp(6),dp(14),dp(6));sw.setMinHeight(dp(56));
      sw.setChecked(prefs.getBoolean(ANDROID_AUTOFILL,true));list.addView(sw,new LinearLayout.LayoutParams(-1,-2));
      sw.setOnCheckedChangeListener((button,enabled)->{
        prefs.edit().putBoolean(ANDROID_AUTOFILL,enabled).apply();applyAndroidAutofill(enabled&&(active==null||!active.privateMode));
        if(enabled){
          android.view.autofill.AutofillManager manager=getSystemService(android.view.autofill.AutofillManager.class);
          if(manager==null||!manager.isEnabled())toast("휴대폰 설정에서 기본 자동 완성 서비스를 선택해 주세요.");
        }
      });
    }
    private void addSecureDnsSetting(LinearLayout list){
      LinearLayout section=column();section.setPadding(dp(12),dp(2),dp(12),dp(4));list.addView(section,new LinearLayout.LayoutParams(-1,-2));
      Switch enabled=new Switch(this);enabled.setText("보안 DNS (DoH)");enabled.setTextColor(INK);enabled.setTextSize(15);tintSettingSwitch(enabled);
      enabled.setChecked(dnsPolicy.enabled);section.addView(enabled,new LinearLayout.LayoutParams(-1,dp(52)));
      LinearLayout options=row();section.addView(options,new LinearLayout.LayoutParams(-1,dp(48)));
      TextView label=sheetText("기본 DNS 서버",14,INK);options.addView(label,new LinearLayout.LayoutParams(0,-1,1));
      Spinner servers=new Spinner(this);servers.setContentDescription("보안 DNS 서버");
      String[] names={"Cloudflare","Google"};
      ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);
      adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);servers.setAdapter(adapter);
      servers.setSelection(dnsPolicy.preferred==SecureDnsPolicy.Provider.GOOGLE?1:0);options.addView(servers,new LinearLayout.LayoutParams(dp(152),-1));
      Switch automatic=new Switch(this);automatic.setText("접속 실패 시 자동 재시도");automatic.setTextColor(INK);automatic.setTextSize(15);tintSettingSwitch(automatic);
      automatic.setChecked(dnsPolicy.automatic);section.addView(automatic,new LinearLayout.LayoutParams(-1,dp(52)));
      Switch strict=new Switch(this);strict.setText("엄격한 보안 DNS · 일반 DNS 사용 안 함");strict.setTextSize(14);strict.setTextColor(INK);tintSettingSwitch(strict);strict.setChecked(dnsPolicy.strict);section.addView(strict,new LinearLayout.LayoutParams(-1,dp(56)));
      strict.setOnCheckedChangeListener((v,checked)->{dnsPolicy.strict=checked;prefs.edit().putBoolean("dns_strict",checked).apply();saveDnsSettings(enabled.isChecked(),automatic.isChecked(),dnsPolicy.preferred);});
      Runnable refresh=()->{boolean on=enabled.isChecked();servers.setEnabled(on);automatic.setEnabled(on);strict.setEnabled(on);label.setAlpha(on?1f:.45f);};
      refresh.run();
      enabled.setOnCheckedChangeListener((v,checked)->{saveDnsSettings(checked,automatic.isChecked(),dnsPolicy.preferred);refresh.run();});
      automatic.setOnCheckedChangeListener((v,checked)->saveDnsSettings(enabled.isChecked(),checked,dnsPolicy.preferred));
      servers.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
        @Override public void onItemSelected(AdapterView<?> parent,View v,int position,long id){
          SecureDnsPolicy.Provider p=position==1?SecureDnsPolicy.Provider.GOOGLE:SecureDnsPolicy.Provider.CLOUDFLARE;
          if(p!=dnsPolicy.preferred)saveDnsSettings(enabled.isChecked(),automatic.isChecked(),p);
        }
        @Override public void onNothingSelected(AdapterView<?> parent){}
      });
    }
    private void settings(){
      LinearLayout list=column();Dialog d=sheet("설정",list);String[] labels={"광고 차단 (uBlock Origin)","백그라운드 재생"};
      list.setFocusableInTouchMode(true);addHomepageSetting(list);list.requestFocus();
      LinearLayout browsing=settingsGroup(list,"브라우징");
      Switch[] switches=new Switch[EXT_PATH.length];settingSwitches=switches;
      for(int i=0;i<EXT_PATH.length;i++){
        final int n=i;Switch sw=new Switch(this);sw.setText(labels[i]);sw.setTextColor(INK);sw.setTextSize(15);
        tintSettingSwitch(sw);sw.setPadding(dp(14),dp(6),dp(14),dp(6));sw.setMinHeight(dp(56));
        switches[i]=sw;refreshSettingSwitch(i);sw.setOnCheckedChangeListener((button,checked)->requestExtensionSetting(n,checked));
        if(browsing.getChildCount()>0)settingsDivider(browsing);browsing.addView(sw,new LinearLayout.LayoutParams(-1,-2));
      }
      settingsDivider(browsing);addAndroidAutofillSetting(browsing);
      LinearLayout security=settingsGroup(list,"보안 및 연결");
      addSecureDnsSetting(security);settingsDivider(security);
      Switch https=new Switch(this);https.setText("HTTPS 전용 모드");https.setTextSize(15);https.setTextColor(INK);https.setPadding(dp(14),0,dp(14),0);tintSettingSwitch(https);https.setChecked(prefs.getBoolean("https_only",false));security.addView(https,new LinearLayout.LayoutParams(-1,dp(56)));
      https.setOnCheckedChangeListener((v,checked)->{prefs.edit().putBoolean("https_only",checked).apply();runtime.getSettings().setAllowInsecureConnections(httpsMode());});
      settingsDivider(security);settingsAction(security,"사이트 권한 관리",()->{d.dismiss();sitePermissions.manage(null);});
      settingsDivider(security);settingsAction(security,"전체 개인정보 삭제",()->{d.dismiss();confirmFullReset();});
      d.setOnDismissListener(v->{if(settingSwitches==switches)settingSwitches=null;});
      showSheet(d);Window w=d.getWindow();if(w!=null)w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }

    private void settingsAction(LinearLayout group,String name,Runnable action){TextView v=sheetText(name,15,INK);v.setPadding(dp(14),0,dp(14),0);group.addView(v,new LinearLayout.LayoutParams(-1,dp(54)));v.setOnClickListener(w->action.run());}
    private void showConnectionInfo(){
      Tab t=active;if(t==null)return;String origin=PrivacyRules.origin(t.url);
      PopupStyle.alert(this).setTitle(t.privateMode?"시크릿 탭":"연결 정보").setMessage((origin.isEmpty()?"":origin+"\n\n")+(verifiedConnection(t)?"HTTPS 연결이 암호화되었습니다. 사이트 자체의 신뢰성을 보증하지는 않습니다.":t.home?"방문 기록을 저장하지 않는 시크릿 탭입니다.":"보안 연결이 확인되지 않았습니다. 민감한 정보를 입력하지 마세요.")+(t.privateMode?"\n시크릿 탭은 앱 기록 및 세션 복원에서 제외됩니다.":"")).setPositiveButton("닫기",null).setNeutralButton("사이트 권한",(d,w)->sitePermissions.manage(origin)).show();
    }
    private void toast(String s){if(!closing)Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);Uri u=i.getData();if(u!=null&&BrowserRules.webUrl(u.toString())){linkedAppReturn=null;go(u.toString());}}
    private void restoreForegroundDisplay(){
      if(!foregroundReady())return;
      boolean returning=overviewReturn;
      finishOverviewReturn();
      if(restoreLinkedAppReturn())return;
      // Keep an already-bound live surface untouched while the native address
      // editor has focus; replay the pending foreground repair on focus loss.
      if(address!=null&&address.hasFocus()&&liveTab(active)&&!active.home&&!active.deferred
        &&!active.recovery.lost()&&active.session.isOpen()&&gecko.getSession()==active.session
        &&gecko.getVisibility()==View.VISIBLE&&gecko.isAttachedToWindow()){
        addressDisplayRestoreDeferred=true;return;
      }
      boolean refreshDisplay=foregroundDisplay.take(foreground,hasWindowFocus(),tabsDialog!=null);
      if(!liveTab(active)||active.home||active.deferred||tabsDialog!=null)return;
      Tab t=active;
      if(t.recovery.lost()){recoverLostTab(t,false);return;}
      if(!t.session.isOpen()){
        // A previously live session may have been killed while the Activity was hidden.
        if(t.wasOpened&&(BrowserRules.webUrl(t.url)||BrowserRules.webUrl(t.pendingUrl)))onTabEngineLost(t,t.session);
        return;
      }
      if(refreshDisplay||gecko.getSession()!=t.session||gecko.getVisibility()!=View.VISIBLE||!gecko.isAttachedToWindow()){
        displayGeneration++;
        if(!bindTabDisplay(t.session,true)){retryTabDisplay(t,true);return;}
        sync();
      }
      activateBoundDisplay(t);
      if(t.progress<100)t.verifyAfterLoad=true;
      if(t.waitingRecoveryPage)armRecoveryWatchdog(t);
      if(!returning||refreshDisplay)scheduleDisplayCheck(t);
    }
    @Override protected void onResume(){
      super.onResume();foregroundDisplay.resume();handler.post(this::restoreForegroundDisplay);
    }
    @Override protected void onPause(){
      cancelAddressImeRequest();
      if(linkedAppReturn!=null)linkedAppReturn.left=true;
      foregroundDisplay.pause();displayGeneration++;applyChromeVisibility();
      if(active!=null){active.restoreWatchdog.disarm();active.appLinkGesture.clear();}persistTabs();
      if(gecko!=null)gecko.resetPullVisual();scrollChrome.cancelGesture();
      super.onPause();
    }
    @Override public void onWindowFocusChanged(boolean focused){
      super.onWindowFocusChanged(focused);
      if(!focused&&linkedAppReturn!=null)linkedAppReturn.left=true;
      if(!focused)cancelAddressImeRequest();
      if(!focused&&gecko!=null){if(active!=null)active.restoreWatchdog.disarm();gecko.resetPullVisual();scrollChrome.cancelGesture();}
      if(focused&&!closing)handler.post(this::restoreForegroundDisplay);
    }
    @Override protected void onSaveInstanceState(Bundle outState){persistTabs();super.onSaveInstanceState(outState);}
    @Override protected void onStart(){super.onStart();foreground=true;if(updater!=null)updater.foreground(true);if(active!=null&&!active.home&&active.session.isOpen())active.session.setActive(true);if(desired[1]&&mediaOwner!=null&&mediaOwner.playing)PlaybackService.update(this,mediaOwner.media,mediaLabel(mediaOwner),true,true);}
    @Override protected void onStop(){persistTabs();foreground=false;gecko.resetPullVisual();resetScrollChrome();displayGeneration++;if(updater!=null)updater.foreground(false);if(mediaOwner!=null&&mediaOwner.media!=null){if(desired[1]&&mediaOwner.playing){mediaOwner.session.setActive(true);}else if(!desired[1])mediaOwner.media.pause();}super.onStop();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(browserFiles!=null&&browserFiles.onActivityResult(request,result,data))return;if(updater!=null)updater.onActivityResult(request,result,data);}
    @Override public void onBackPressed(){if(address.hasFocus()||(homeSearch!=null&&homeSearch.hasFocus())){hideKey();return;}if(!backPage())super.onBackPressed();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(sitePermissions!=null)sitePermissions.onRequestPermissionsResult(request);}
    @Override protected void onDestroy(){closing=true;if(browserFiles!=null)browserFiles.close();if(sitePermissions!=null)sitePermissions.cancelPending();cancelChromeAnimation();if(gecko!=null)gecko.resetPullVisual();offlineCapture.close();if(offlinePages!=null)offlinePages.close();if(updater!=null)updater.close();if(tabsDialog!=null)tabsDialog.dismiss();if(bookmarkDialog!=null)bookmarkDialog.dismiss();bookmarkIconViews.clear();if(clearingDialog!=null)clearingDialog.dismiss();handler.removeCallbacksAndMessages(null);PlaybackService.clear(this);if(gecko!=null&&gecko.getSession()!=null)gecko.releaseSession();for(Tab t:tabs)if(t.session.isOpen())t.session.close();tabs.clear();for(GeckoSession s:resetPendingSessions)try{if(s.isOpen())s.close();}catch(RuntimeException ignored){}resetPendingSessions.clear();super.onDestroy();}
}
