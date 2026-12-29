package app.kary.browser.gecko;

import android.app.*;
import android.content.ClipData;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import android.webkit.*;
import java.nio.charset.StandardCharsets;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;
import java.io.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** App-private original HTML snapshots and read-only legacy PDF viewer. */
final class OfflinePages {
    private static final int BG=0xffffffff,PANEL=0xffeef3f4,INK=0xff3a3a3a,MUTED=0xff686868;
    private final Activity host;
    private final OfflineArchive archive;
    private final Predicate<String> openOriginal;
    private final OfflineCapture capture;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private boolean closed,busy,suppressReturn;
    private int generation;
    private Dialog listing,reading;
    private PopupWindow actionsPopup;
    private SavedAdapter savedAdapter;
    private SavedDrag savedDrag;
    private TextView empty;
    private ReaderSession reader;
    OfflinePages(Activity host,Predicate<String> openOriginal,OfflineCapture capture){
        this.host=host;this.openOriginal=openOriginal;this.capture=capture;
        archive=new OfflineArchive(new File(host.getFilesDir(),"offline_pages"));
        io.execute(archive::cleanup);
    }
    private int dp(int n){return Math.round(n*host.getResources().getDisplayMetrics().density);}
    private TextView text(String s,int sp,int color){
        TextView t=new TextView(host);t.setText(s);t.setTextSize(sp);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    private GradientDrawable rounded(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    private LinearLayout column(){LinearLayout v=new LinearLayout(host);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(host);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void ui(Runnable r){host.runOnUiThread(()->{if(!closed&&!host.isFinishing())r.run();});}
    private void toast(String s){if(!closed)Toast.makeText(host,s,Toast.LENGTH_LONG).show();}
    private Dialog fullDialog(LinearLayout screen){
        Dialog d=new Dialog(host);d.requestWindowFeature(Window.FEATURE_NO_TITLE);d.setContentView(screen);d.setCanceledOnTouchOutside(false);
        return d;
    }
    private ResponsiveLayout readableLayout(int widthPixels){
        android.content.res.Configuration c=host.getResources().getConfiguration();
        int w=widthPixels>0?Math.round(widthPixels/host.getResources().getDisplayMetrics().density):c.screenWidthDp;
        return new ResponsiveLayout(w,c.screenHeightDp);
    }
    // Let saved HTML use the whole web viewport; cap only reading lists/PDF columns.
    private void constrainReaderList(FrameLayout body,ListView list,int cap){
        Runnable apply=()->{
            ResponsiveLayout l=readableLayout(body.getWidth());
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)list.getLayoutParams();
            int target=l.expanded?dp(l.readableWidth(cap)):-1;
            if(lp.width!=target||lp.gravity!=Gravity.CENTER_HORIZONTAL){
                lp.width=target;lp.gravity=Gravity.CENTER_HORIZONTAL;list.setLayoutParams(lp);
                if(list.getAdapter() instanceof SavedAdapter)((SavedAdapter)list.getAdapter()).notifyDataSetChanged();
            }
        };
        body.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)apply.run();});
        apply.run();
    }
    private void showFull(Dialog d){
        d.show();Window w=d.getWindow();
        if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-1);
            w.setStatusBarColor(BG);w.setNavigationBarColor(BG);
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
    }
    // Preserve the original full-size list; round only its outer surface.
    void resizeListing(ResponsiveLayout l){
        if(listing==null||!listing.isShowing())return;
        dismissActions();if(savedDrag!=null)savedDrag.finish();Window w=listing.getWindow();if(w!=null)w.setLayout(-1,-1);
    }
    private void showRoundedListing(Dialog d){
        showFull(d);Window w=d.getWindow();
        if(w!=null){w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams a=w.getAttributes();a.dimAmount=PopupStyle.DIM;w.setAttributes(a);}
    }
    private static Bitmap smallPreview(Bitmap source){
        if(source==null||source.isRecycled()||source.getWidth()<1||source.getHeight()<1)return null;
        float scale=Math.min(1f,Math.min(320f/source.getWidth(),440f/source.getHeight()));
        Bitmap preview=Bitmap.createScaledBitmap(source,Math.max(1,Math.round(source.getWidth()*scale)),Math.max(1,Math.round(source.getHeight()*scale)),true);
        // Ignore transient blank black/white frames rather than persist them.
        boolean hasLight=false,hasDark=false;
        for(int y=0;y<preview.getHeight()&&!(hasLight&&hasDark);y+=2)for(int x=0;x<preview.getWidth();x+=2){
            int c=preview.getPixel(x,y);
            hasLight|=Color.red(c)>15||Color.green(c)>15||Color.blue(c)>15;
            hasDark|=Color.red(c)<240||Color.green(c)<240||Color.blue(c)<240;
            if(hasLight&&hasDark)break;
        }
        return hasLight&&hasDark?preview:null;
    }
    private void savePreview(OfflineArchive.Entry entry,Bitmap bitmap){
        if(bitmap==null)return;
        try{ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            if(bitmap.compress(Bitmap.CompressFormat.JPEG,82,bytes))archive.saveThumbnail(entry,bytes.toByteArray());
        }catch(RuntimeException ignored){} // Optional thumbnail must not prevent HTML/PDF saving.
    }
    void save(GeckoSession session,String title,String url,GeckoView source,BooleanSupplier stillCurrent){
        if(closed||busy){toast("페이지 저장 중입니다.");return;}
        if(session==null||!session.isOpen()||!BrowserRules.webUrl(url)){toast("저장할 웹페이지를 먼저 열어 주세요.");return;}
        busy=true;int token=++generation;toast("현재 페이지 원본 HTML 저장 중…");
        final boolean[] started={false};final Bitmap[] preview={null};
        // Take an actual Gecko page image, not a screenshot of the Android UI.
        // If the compositor is unavailable, continue saving the HTML normally.
        Runnable begin=()->{
            if(closed||token!=generation||started[0])return;started[0]=true;
            if(!stillCurrent.getAsBoolean()||!session.isOpen()){busy=false;toast("저장 중 페이지가 변경되었습니다. 다시 시도해 주세요.");return;}
            capture.request(session,url,result->{
                if(closed||token!=generation)return;
                if(!stillCurrent.getAsBoolean()){busy=false;toast("저장 중 페이지가 변경되었습니다. 다시 시도해 주세요.");return;}
                try{io.execute(()->{
                    try(InputStream in=new ByteArrayInputStream(result.html.getBytes(StandardCharsets.UTF_8))){
                        OfflineArchive.Entry e=archive.saveHtml(in,BrowserRules.articleTitle(result.title,title,url),url,System.currentTimeMillis(),result.missing);
                        savePreview(e,preview[0]);
                        ui(()->{busy=false;toast(e.missing==0?"원본 HTML 오프라인 저장 완료":"HTML 저장 완료 · 일부 외부 리소스는 제외되었습니다.");refreshList();});
                    }catch(Exception ex){ui(()->{busy=false;toast("페이지 저장 실패: "+errorMessage(ex));});}
                });}catch(RejectedExecutionException ex){busy=false;}
            },message->{if(!closed&&token==generation){busy=false;toast(message);}});
        };
        if(source==null||source.getSession()!=session||!source.isAttachedToWindow()){begin.run();return;}
        handler.postDelayed(begin,1000);
        try{source.capturePixels().accept(bitmap->ui(()->{
            if(started[0]||closed||token!=generation)return;
            try{if(stillCurrent.getAsBoolean()&&source.getSession()==session)preview[0]=smallPreview(bitmap);}catch(RuntimeException ignored){}
            begin.run();
        }),error->ui(begin));}catch(RuntimeException e){begin.run();}
    }
    private static String errorMessage(Exception ex){
        String s=ex.getMessage();return s==null||s.isEmpty()?"저장본을 만들 수 없습니다.":s.length()>120?s.substring(0,120):s;
    }
    private static PdfRenderer renderer(File file)throws IOException{
        ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
        try{return new PdfRenderer(fd);}catch(IOException|RuntimeException e){fd.close();throw e;}
    }
    private static Bitmap renderBitmap(PdfRenderer.Page p,int maxWidth,int maxHeight,int maxPixels){
        float pw=p.getWidth(),ph=p.getHeight();
        if(pw<=0||ph<=0)throw new IllegalArgumentException("Invalid PDF page size");
        double scale=Math.min(Math.min(maxWidth/pw,maxHeight/ph),Math.sqrt(maxPixels/(pw*ph)));
        int w=Math.max(1,(int)(pw*scale)),h=Math.max(1,(int)(ph*scale));
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);b.eraseColor(Color.WHITE);
        try{p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);return b;}
        catch(RuntimeException ex){b.recycle();throw ex;}
    }
    void showList(Runnable returnToTabs){
        if(closed||listing!=null)return;
        suppressReturn=false;
        LinearLayout screen=column();screen.setBackground(rounded(BG,26));screen.setClipToOutline(true);
        Dialog d=fullDialog(screen);listing=d;
        LinearLayout h=row();h.setPadding(dp(14),0,dp(14),0);screen.addView(h,new LinearLayout.LayoutParams(-1,dp(64)));
        TextView heading=text("저장한 페이지",18,INK);heading.setTypeface(null,Typeface.BOLD);heading.setGravity(Gravity.CENTER);heading.setPadding(dp(8),0,dp(8),0);
        heading.setSingleLine(true);heading.setEllipsize(TextUtils.TruncateAt.END);h.addView(heading,new LinearLayout.LayoutParams(0,-1,1));
        FrameLayout body=new FrameLayout(host);screen.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        ListView list=new ListView(host);list.setDivider(new android.graphics.drawable.ColorDrawable(PANEL));list.setDividerHeight(dp(1));
        list.setPadding(dp(12),0,dp(12),0);list.setClipToPadding(false);body.addView(list,new FrameLayout.LayoutParams(-1,-1));constrainReaderList(body,list,900);
        empty=text("저장한 페이지를 불러오는 중…",15,MUTED);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(24),dp(24),dp(24),dp(24));
        body.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        savedDrag=new SavedDrag(list,d);savedAdapter=new SavedAdapter(savedDrag);list.setAdapter(savedAdapter);list.setEmptyView(empty);
        d.setOnDismissListener(v->{
            if(listing==d){dismissActions();if(savedDrag!=null)savedDrag.finish();savedDrag=null;listing=null;savedAdapter=null;empty=null;}
            if(!closed&&!suppressReturn&&returnToTabs!=null)handler.post(returnToTabs);
        });
        showRoundedListing(d);refreshList();
    }
    private void refreshList(){
        if(closed||listing==null)return;
        Dialog expected=listing;
        io.execute(()->{
            List<OfflineArchive.Entry> entries=archive.list();
            ui(()->{if(listing==expected&&savedAdapter!=null){
                empty.setText("저장한 페이지가 없습니다.\n하단 메뉴에서 현재 페이지를 추가하세요.");
                if(savedDrag!=null&&savedDrag.saving)return;
                if(savedDrag!=null&&savedDrag.source!=null)savedDrag.finish();
                savedAdapter.entries=new ArrayList<>(entries);savedAdapter.notifyDataSetChanged();
            }});
        });
    }
    private void delete(OfflineArchive.Entry e){
        PopupStyle.alert(host).setTitle("저장한 페이지 삭제").setMessage(e.title+"\n이 기기의 오프라인 저장본을 삭제할까요?")
            .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{
                io.execute(()->{boolean ok=archive.delete(e);ui(()->{toast(ok?"저장본을 삭제했습니다.":"삭제에 실패했습니다.");refreshList();});});
            }).show();
    }
    private void dismissActions(){if(actionsPopup!=null){PopupWindow p=actionsPopup;actionsPopup=null;p.dismiss();}}
    private void actions(OfflineArchive.Entry e,View anchor){
        if(closed||listing==null||!listing.isShowing()||!anchor.isAttachedToWindow())return;
        dismissActions();
        LinearLayout menu=column();menu.setPadding(dp(6),dp(6),dp(6),dp(6));
        menu.setBackground(PopupStyle.background(host));menu.setClipToOutline(true);
        int width=Math.min(dp(180),Math.max(dp(120),listing.getWindow().getDecorView().getWidth()-dp(24)));
        PopupWindow popup=new PopupWindow(menu,width,ViewGroup.LayoutParams.WRAP_CONTENT,true);
        popup.setBackgroundDrawable(PopupStyle.background(host));popup.setElevation(dp(8));
        popup.setOutsideTouchable(true);popup.setClippingEnabled(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        String[] labels={"온라인으로 보기","삭제"};
        for(int i=0;i<labels.length;i++){
            final int action=i;TextView row=text(labels[i],15,INK);row.setPadding(dp(14),0,dp(14),0);
            row.setBackground(PopupStyle.pressable(host,Color.TRANSPARENT,12));row.setFocusable(true);
            menu.addView(row,new LinearLayout.LayoutParams(-1,dp(48)));
            row.setOnClickListener(v->{popup.dismiss();if(action==0)original(e);else delete(e);});
        }
        actionsPopup=popup;popup.setOnDismissListener(()->{if(actionsPopup==popup)actionsPopup=null;});
        // Use the row's overflow button as the anchor, aligning the right edge;
        // Android automatically places the menu above if there is no room below.
        popup.showAsDropDown(anchor,0,dp(4),Gravity.RIGHT);
    }
    private void original(OfflineArchive.Entry e){
        if(closed||!BrowserRules.webUrl(e.url)||!openOriginal.test(e.url))return;
        suppressReturn=true;if(reading!=null)reading.dismiss();if(listing!=null)listing.dismiss();
    }
    private final class SavedDragToken{
        final SavedDrag owner;final String id;SavedDragToken(SavedDrag owner,String id){this.owner=owner;this.id=id;}
    }
    private final class SavedDrag{
        final ListView list;final Dialog dialog;String source,target;float pointY;boolean saving;
        final Runnable tick=this::autoScroll;
        SavedDrag(ListView list,Dialog dialog){this.list=list;this.dialog=dialog;list.setOnDragListener(this::onDrag);}
        boolean start(OfflineArchive.Entry entry,View card){
            if(saving||savedAdapter==null||savedAdapter.getCount()<2||!dialog.isShowing()||!card.isAttachedToWindow())return true;
            dismissActions();if(card.startDragAndDrop(ClipData.newPlainText("KARY saved page",""),new View.DragShadowBuilder(card),new SavedDragToken(this,entry.id),0))
                card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);return true;
        }
        void style(View card){
            Object id=card.getTag();boolean selected=Objects.equals(id,target)&&!Objects.equals(id,source);
            if(selected){GradientDrawable bg=rounded(PANEL,12);bg.setStroke(dp(2),0xff279e87);card.setBackground(bg);}else card.setBackgroundColor(BG);
            card.setAlpha(Objects.equals(id,source)?.45f:1f);
        }
        void styleVisible(){for(int i=0;i<list.getChildCount();i++)style(list.getChildAt(i));}
        void setTarget(String id){if(!Objects.equals(id,target)){target=id;styleVisible();}}
        String nearest(){
            String id=null;float best=Float.MAX_VALUE;
            for(int i=0;i<list.getChildCount();i++){View row=list.getChildAt(i);if(!(row.getTag() instanceof String))continue;
                float distance=Math.abs(pointY-(row.getTop()+row.getHeight()/2f));if(distance<best){best=distance;id=(String)row.getTag();}}
            return id;
        }
        int direction(){if(source==null)return 0;int edge=Math.min(dp(54),list.getHeight()/4);
            if(pointY<edge&&list.canScrollVertically(-1))return -1;
            if(pointY>list.getHeight()-edge&&list.canScrollVertically(1))return 1;return 0;}
        void autoScroll(){int dir=direction();if(dir==0||!dialog.isShowing())return;list.scrollListBy(dir*dp(12));setTarget(nearest());handler.postDelayed(tick,32);}
        void finish(){handler.removeCallbacks(tick);source=null;target=null;styleVisible();}
        void persist(String from,String to){
            if(from==null||to==null||from.equals(to)||saving||savedAdapter==null)return;
            SavedAdapter adapter=savedAdapter;OfflineArchive.Entry a=null,b=null;
            for(OfflineArchive.Entry e:adapter.entries){if(from.equals(e.id))a=e;if(to.equals(e.id))b=e;}
            if(!TabSessionBinding.moveTo(adapter.entries,a,b))return;
            saving=true;adapter.notifyDataSetChanged();
            try{io.execute(()->{boolean ok=archive.move(from,to);List<OfflineArchive.Entry> entries=archive.list();ui(()->{
                saving=false;if(listing==dialog&&savedAdapter==adapter){adapter.entries=new ArrayList<>(entries);adapter.notifyDataSetChanged();if(!ok)toast("순서 저장에 실패했습니다.");}
            });});}
            catch(RejectedExecutionException ex){saving=false;}
        }
        boolean onDrag(View v,DragEvent e){
            switch(e.getAction()){
                case DragEvent.ACTION_DRAG_STARTED:
                    if(!(e.getLocalState() instanceof SavedDragToken))return false;SavedDragToken token=(SavedDragToken)e.getLocalState();
                    if(token.owner!=this||saving)return false;source=token.id;target=source;styleVisible();return true;
                case DragEvent.ACTION_DRAG_ENTERED:return source!=null;
                case DragEvent.ACTION_DRAG_LOCATION:
                    if(source==null)return false;pointY=e.getY();setTarget(nearest());handler.removeCallbacks(tick);if(direction()!=0)handler.postDelayed(tick,32);return true;
                case DragEvent.ACTION_DRAG_EXITED:handler.removeCallbacks(tick);setTarget(null);return true;
                case DragEvent.ACTION_DROP:
                    if(source==null)return false;pointY=e.getY();String from=source,to=nearest();finish();persist(from,to);return true;
                case DragEvent.ACTION_DRAG_ENDED:finish();return true;
                default:return false;
            }
        }
    }
    private final class SavedAdapter extends BaseAdapter{
        final SavedDrag drag;SavedAdapter(SavedDrag drag){this.drag=drag;}
        List<OfflineArchive.Entry> entries=new ArrayList<>();
        @Override public int getCount(){return entries.size();}
        @Override public Object getItem(int position){return entries.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public View getView(int index,View recycled,ViewGroup parent){
            OfflineArchive.Entry e=entries.get(index);boolean large=readableLayout(0).expanded;
            LinearLayout r=row();r.setPadding(dp(4),dp(10),dp(2),dp(10));r.setMinimumHeight(dp(large?112:92));r.setBackgroundColor(BG);
            ImageView thumb=new ImageView(host);thumb.setBackground(rounded(PANEL,12));thumb.setClipToOutline(true);thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            thumb.setPadding(dp(3),dp(3),dp(3),dp(3));Bitmap bitmap=BitmapFactory.decodeFile(archive.thumb(e).getAbsolutePath());
            if(bitmap!=null){thumb.setPadding(0,0,0,0);thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.setImageBitmap(bitmap);}else{thumb.setImageResource(android.R.drawable.ic_menu_view);thumb.setPadding(dp(13),dp(13),dp(13),dp(13));}
            r.addView(thumb,new LinearLayout.LayoutParams(dp(large?72:58),dp(large?92:72)));
            LinearLayout labels=column();labels.setPadding(dp(12),0,dp(4),0);r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            TextView title=text(e.title,large?16:15,INK);title.setTypeface(null,Typeface.BOLD);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);labels.addView(title);
            String domain=Uri.parse(e.url).getHost();TextView from=text(domain==null?e.url:domain,large?13:12,MUTED);from.setSingleLine(true);from.setEllipsize(TextUtils.TruncateAt.END);labels.addView(from);
            String date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(e.created));
            TextView detail=text(date+" · "+android.text.format.Formatter.formatFileSize(host,e.size)+" · "+(e.html?"HTML":e.pages+"쪽 PDF"),11,MUTED);detail.setMaxLines(2);labels.addView(detail);
            TextView more=text("⋮",24,INK);more.setGravity(Gravity.CENTER);more.setContentDescription("저장한 페이지 메뉴");more.setBackground(PopupStyle.pressable(host,Color.TRANSPARENT,12));more.setFocusable(true);more.setOnClickListener(v->actions(e,more));
            r.addView(more,new LinearLayout.LayoutParams(dp(42),dp(50)));
            r.setTag(e.id);drag.style(r);r.setOnClickListener(v->showReader(e));r.setOnLongClickListener(v->drag.start(e,r));
            r.setFocusable(true);r.setContentDescription(e.title+" 저장본");return r;
        }
    }
    // Android's system Back cancels/dismisses Dialogs directly. Use the same
    // closing behavior in both HTML and legacy PDF dismissal handlers.
    private void readerDismissed(Dialog d){
        if(reading!=d)return;
        reading=null;reader=null;
        if(listing!=null&&listing.isShowing())listing.dismiss();
    }
    private void showReader(OfflineArchive.Entry e){
        if(closed||reading!=null)return;
        LinearLayout screen=column();screen.setBackgroundColor(PANEL);Dialog d=fullDialog(screen);reading=d;
        // Render only the saved page; online actions remain in the saved-list menu.
        FrameLayout body=new FrameLayout(host);screen.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        if(e.html){showHtml(d,body,e);return;}
        ListView list=new ListView(host);list.setPadding(dp(8),dp(8),dp(8),dp(8));list.setClipToPadding(false);
        list.setDivider(new android.graphics.drawable.ColorDrawable(PANEL));list.setDividerHeight(dp(8));list.setSelector(android.R.color.transparent);
        body.addView(list,new FrameLayout.LayoutParams(-1,-1));constrainReaderList(body,list,960);
        TextView status=text("저장본을 여는 중…",15,MUTED);status.setGravity(Gravity.CENTER);body.addView(status,new FrameLayout.LayoutParams(-1,-1));
        ReaderSession session=new ReaderSession(e,list,status);reader=session;
        d.setOnDismissListener(v->{session.close();readerDismissed(d);});
        showFull(d);session.open();
    }
    @SuppressWarnings("deprecation")
    private void showHtml(Dialog d,FrameLayout body,OfflineArchive.Entry e){
        WebView web=new WebView(host);
        // Saved HTML is read-only; never autofill credentials into an offline snapshot.
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(false);settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setBlockNetworkLoads(true);settings.setDomStorageEnabled(false);settings.setCacheMode(WebSettings.LOAD_NO_CACHE);settings.setBuiltInZoomControls(true);settings.setDisplayZoomControls(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public void onPageFinished(WebView view,String url){
                if(reading!=d||archive.thumb(e).isFile()||!"https://offline.invalid/".equals(url))return;
                view.postVisualStateCallback(1,new WebView.VisualStateCallback(){
                    @Override public void onComplete(long id){view.postDelayed(()->captureReaderPreview(d,e,view),120);}
                });
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView view,String url){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest req){
                if(req.getUrl()!=null&&"data".equals(req.getUrl().getScheme()))return null;
                return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            }
        });
        body.addView(web,new FrameLayout.LayoutParams(-1,-1));
        TextView status=text("저장본을 여는 중…",15,MUTED);status.setGravity(Gravity.CENTER);body.addView(status,new FrameLayout.LayoutParams(-1,-1));
        d.setOnDismissListener(v->{try{web.stopLoading();web.clearHistory();body.removeView(web);web.destroy();}finally{readerDismissed(d);}});
        showFull(d);
        io.execute(()->{
            try{
                File file=archive.html(e);if(!OfflineArchive.isHtml(file)||file.length()!=e.size)throw new IOException("HTML 저장본이 손상되었습니다.");
                String html=new String(java.nio.file.Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);
                ui(()->{if(reading==d){status.setVisibility(View.GONE);web.loadDataWithBaseURL("https://offline.invalid/",html,"text/html","UTF-8",null);}});
            }catch(Exception ex){ui(()->{if(reading==d)status.setText("저장본을 열 수 없습니다.\n"+errorMessage(ex));});}
        });
    }
    // Backfill existing HTML entries using only their already saved, offline
    // document. No network request or hidden visit to the original website.
    private void captureReaderPreview(Dialog dialog,OfflineArchive.Entry entry,WebView web){
        if(closed||reading!=dialog||archive.thumb(entry).isFile()||web.getWidth()<1||web.getHeight()<1)return;
        try{
            float scale=Math.min(1f,Math.min(320f/web.getWidth(),440f/web.getHeight()));
            Bitmap bitmap=Bitmap.createBitmap(Math.max(1,Math.round(web.getWidth()*scale)),Math.max(1,Math.round(web.getHeight()*scale)),Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(bitmap);canvas.drawColor(Color.WHITE);canvas.scale(scale,scale);web.draw(canvas);
            Bitmap preview=smallPreview(bitmap);if(preview==null)return;
            io.execute(()->{savePreview(entry,preview);ui(this::refreshList);});
        }catch(RuntimeException ignored){}
    }
    private final class ReaderSession{
        final OfflineArchive.Entry entry;final ListView list;final TextView status;
        final ExecutorService rendering=Executors.newSingleThreadExecutor();
        final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(24*1024*1024){
            @Override protected int sizeOf(String key,Bitmap b){return b.getByteCount();}
        };
        volatile boolean done;PdfRenderer pdf;int[] widths,heights;PageAdapter adapter;
        ReaderSession(OfflineArchive.Entry e,ListView list,TextView status){this.entry=e;this.list=list;this.status=status;}
        void open(){
            rendering.execute(()->{
                try{
                    if(!OfflineArchive.isPdf(archive.pdf(entry)))throw new IOException("저장본이 손상되었습니다.");
                    pdf=renderer(archive.pdf(entry));int n=pdf.getPageCount();
                    if(n<1||n>OfflineArchive.MAX_PAGES)throw new IOException("열 수 없는 저장본입니다.");
                    widths=new int[n];heights=new int[n];
                    for(int i=0;i<n;i++){
                        if(done)return;
                        try(PdfRenderer.Page p=pdf.openPage(i)){widths[i]=Math.max(1,p.getWidth());heights[i]=Math.max(1,p.getHeight());}
                    }
                    ui(()->{if(done)return;status.setVisibility(View.GONE);adapter=new PageAdapter();list.setAdapter(adapter);
                        list.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol&&adapter!=null)adapter.notifyDataSetChanged();});});
                }catch(Exception ex){ui(()->{if(!done)status.setText("저장본을 열 수 없습니다.\n"+errorMessage(ex));});}
            });
        }
        void close(){
            if(done)return;done=true;cache.evictAll();
            rendering.execute(()->{if(pdf!=null){try{pdf.close();}catch(RuntimeException ignored){}pdf=null;}});
            rendering.shutdown();
        }
        private final class Request{
            final int page,w;final String key;final ImageView view;final TextView hint;volatile boolean canceled;
            Request(int page,int w,String key,ImageView v,TextView h){this.page=page;this.w=w;this.key=key;view=v;hint=h;}
        }
        private final class PageAdapter extends BaseAdapter{
            @Override public int getCount(){return widths.length;}
            @Override public Object getItem(int position){return position;}
            @Override public long getItemId(int position){return position;}
            @Override public View getView(int pos,View recycled,ViewGroup parent){
                FrameLayout frame;ImageView image;TextView hint;
                if(recycled instanceof FrameLayout&&((FrameLayout)recycled).getChildCount()==2){
                    frame=(FrameLayout)recycled;if(frame.getTag() instanceof Request)((Request)frame.getTag()).canceled=true;
                    image=(ImageView)frame.getChildAt(0);hint=(TextView)frame.getChildAt(1);
                }else{
                    frame=new FrameLayout(host);frame.setBackgroundColor(Color.WHITE);
                    image=new ImageView(host);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    frame.addView(image,new FrameLayout.LayoutParams(-1,-1));
                    hint=text("",13,MUTED);hint.setGravity(Gravity.CENTER);frame.addView(hint,new FrameLayout.LayoutParams(-1,-1));
                }
                int available=list.getWidth()-list.getPaddingLeft()-list.getPaddingRight();
                if(available<=0)available=host.getResources().getDisplayMetrics().widthPixels-dp(16);
                int w=Math.max(1,available);int h=(int)Math.min(dp(3200),Math.max(dp(64),(double)w*heights[pos]/widths[pos]));
                frame.setLayoutParams(new AbsListView.LayoutParams(-1,h));image.setContentDescription((pos+1)+"쪽");
                int renderW=Math.max(240,Math.min(1600,w));String key=pos+":"+renderW;
                Request req=new Request(pos,renderW,key,image,hint);frame.setTag(req);image.setImageDrawable(null);hint.setText((pos+1)+" / "+widths.length);hint.setVisibility(View.VISIBLE);
                Bitmap cached=cache.get(key);
                if(cached!=null){image.setImageBitmap(cached);hint.setVisibility(View.GONE);return frame;}
                if(!done)rendering.execute(()->render(req));
                return frame;
            }
        }
        void render(Request req){
            if(done||req.canceled||pdf==null)return;
            try(PdfRenderer.Page p=pdf.openPage(req.page)){
                Bitmap b=renderBitmap(p,req.w,2600,2400000);
                if(req.page==0&&!archive.thumb(entry).isFile())try{savePreview(entry,smallPreview(b));}catch(RuntimeException ignored){}
                ui(()->{if(done||req.canceled){b.recycle();return;}cache.put(req.key,b);req.view.setImageBitmap(b);req.hint.setVisibility(View.GONE);});
            }catch(Exception|OutOfMemoryError e){ui(()->{if(!done&&!req.canceled)req.hint.setText("이 페이지를 표시할 수 없습니다.");});}
        }
    }
    // Preserve saved archives, cookies and login-related storage in the
    // separate Android WebView profile. Clear browsing history/cache only.
    void clearViewerHistoryAndCache(Runnable success,Runnable failure){
        if(closed){failure.run();return;}
        suppressReturn=true;
        try{
            if(reading!=null)reading.dismiss();else if(reader!=null)reader.close();
            if(listing!=null)listing.dismiss();
            WebView web=new WebView(host);
            try{web.clearCache(true);web.clearHistory();}
            finally{web.destroy();}
            success.run();
        }catch(RuntimeException e){failure.run();}
    }
    void close(){
        closed=true;generation++;dismissActions();if(savedDrag!=null)savedDrag.finish();handler.removeCallbacksAndMessages(null);
        if(reading!=null)reading.dismiss();else if(reader!=null)reader.close();
        if(listing!=null)listing.dismiss();io.shutdownNow();
    }
}
