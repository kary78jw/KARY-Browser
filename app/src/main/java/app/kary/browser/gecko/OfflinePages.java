package app.kary.browser.gecko;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import org.mozilla.geckoview.GeckoSession;
import java.io.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Gecko print snapshots, stored and displayed without a network-dependent WebView. */
final class OfflinePages {
    private static final int BG=0xffffffff,PANEL=0xffeef3f4,INK=0xff142326,MUTED=0xff637478;
    private static final int MINT=0xff65ddc5,MINT_INK=0xff17483f;
    private final Activity host;
    private final OfflineArchive archive;
    private final Consumer<String> openOriginal;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private boolean closed,busy,waitingForPdf,suppressReturn;
    private int generation;
    private Dialog listing,reading;
    private SavedAdapter savedAdapter;
    private TextView empty;
    private ReaderSession reader;
    OfflinePages(Activity host,Consumer<String> openOriginal){
        this.host=host;this.openOriginal=openOriginal;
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
    private TextView control(String label,String desc,Runnable run){
        TextView t=text(label,27,INK);t.setGravity(Gravity.CENTER);t.setContentDescription(desc);
        t.setBackground(rounded(PANEL,14));t.setOnClickListener(v->run.run());t.setFocusable(true);return t;
    }
    private void ui(Runnable r){host.runOnUiThread(()->{if(!closed&&!host.isFinishing())r.run();});}
    private void toast(String s){if(!closed)Toast.makeText(host,s,Toast.LENGTH_LONG).show();}
    private Dialog fullDialog(LinearLayout screen){
        Dialog d=new Dialog(host);d.requestWindowFeature(Window.FEATURE_NO_TITLE);d.setContentView(screen);d.setCanceledOnTouchOutside(false);
        return d;
    }
    private void showFull(Dialog d){
        d.show();Window w=d.getWindow();
        if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setLayout(-1,-1);
            w.setStatusBarColor(BG);w.setNavigationBarColor(BG);
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
    }
    private LinearLayout header(LinearLayout screen){
        LinearLayout h=row();h.setPadding(dp(14),0,dp(14),0);h.setBackgroundColor(BG);
        screen.addView(h,new LinearLayout.LayoutParams(-1,dp(64)));return h;
    }
    private void addHeading(LinearLayout h,String title){
        TextView t=text(title,18,INK);t.setGravity(Gravity.CENTER);t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);t.setTypeface(null,Typeface.BOLD);t.setPadding(dp(8),0,dp(8),0);
        h.addView(t,new LinearLayout.LayoutParams(0,-1,1));
    }
    void save(GeckoSession session,String title,String url,BooleanSupplier stillCurrent){
        if(closed||busy){toast("페이지 저장 중입니다.");return;}
        if(session==null||!session.isOpen()||!BrowserRules.webUrl(url)){toast("저장할 웹페이지를 먼저 열어 주세요.");return;}
        busy=true;waitingForPdf=true;int token=++generation;
        toast("현재 페이지 저장 중…");
        // A failed or excessively slow engine response must not leave the save action locked.
        handler.postDelayed(()->{
            if(!closed&&token==generation&&waitingForPdf){waitingForPdf=false;busy=false;generation++;toast("페이지 저장 응답이 지연되었습니다. 다시 시도해 주세요.");}
        },90000);
        try{
            session.saveAsPdf().accept(stream->{
                if(closed){closeStream(stream);return;}
                host.runOnUiThread(()->receivePdf(stream,title,url,stillCurrent,token));
            },error->ui(()->failWaiting(token,"페이지 저장에 실패했습니다.")));
        }catch(RuntimeException e){failWaiting(token,"현재 페이지는 저장할 수 없습니다.");}
    }
    private void failWaiting(int token,String message){
        if(token!=generation||!waitingForPdf)return;
        waitingForPdf=false;busy=false;toast(message);
    }
    private static void closeStream(InputStream in){if(in!=null)try{in.close();}catch(IOException ignored){}}
    private void receivePdf(InputStream stream,String title,String url,BooleanSupplier stillCurrent,int token){
        if(closed||token!=generation||!waitingForPdf){closeStream(stream);return;}
        waitingForPdf=false;
        if(stream==null||!stillCurrent.getAsBoolean()){closeStream(stream);busy=false;toast("저장 중 페이지가 변경되었습니다. 다시 시도해 주세요.");return;}
        try{
            io.execute(()->{
                try(InputStream in=stream){
                    OfflineArchive.Entry e=archive.save(in,title,url,System.currentTimeMillis(),OfflinePages::inspectPdf);
                    makeThumbnail(e);
                    ui(()->{busy=false;toast("오프라인 저장 완료 · "+e.pages+"쪽");refreshList();});
                }catch(Exception ex){ui(()->{busy=false;toast("페이지 저장 실패: "+errorMessage(ex));});}
            });
        }catch(RejectedExecutionException ex){closeStream(stream);busy=false;}
    }
    private static String errorMessage(Exception ex){
        String s=ex.getMessage();return s==null||s.isEmpty()?"저장본을 만들 수 없습니다.":s.length()>120?s.substring(0,120):s;
    }
    private static PdfRenderer renderer(File file)throws IOException{
        ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
        try{return new PdfRenderer(fd);}catch(IOException|RuntimeException e){fd.close();throw e;}
    }
    private static int inspectPdf(File file)throws Exception{
        try(PdfRenderer r=renderer(file)){
            int n=r.getPageCount();
            if(n>0)try(PdfRenderer.Page page=r.openPage(0)){
                if(page.getWidth()<=0||page.getHeight()<=0)throw new IOException("페이지 크기가 올바르지 않습니다.");
            }
            return n;
        }
    }
    private void makeThumbnail(OfflineArchive.Entry e){
        File target=archive.thumb(e),temp=new File(target.getParentFile(),target.getName()+".part");
        try(PdfRenderer r=renderer(archive.pdf(e));PdfRenderer.Page p=r.openPage(0)){
            Bitmap b=renderBitmap(p,180,220,180*220);
            try(FileOutputStream out=new FileOutputStream(temp)){
                if(!b.compress(Bitmap.CompressFormat.JPEG,82,out))throw new IOException("thumbnail");
                out.getFD().sync();
            }finally{b.recycle();}
            if(!temp.renameTo(target))temp.delete();
        }catch(Exception | OutOfMemoryError ignored){temp.delete();}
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
        LinearLayout screen=column();screen.setBackgroundColor(BG);
        LinearLayout h=header(screen);Dialog d=fullDialog(screen);listing=d;
        h.addView(control("‹","저장한 페이지 닫기",d::dismiss),new LinearLayout.LayoutParams(dp(44),dp(44)));
        addHeading(h,"저장한 페이지");h.addView(new View(host),new LinearLayout.LayoutParams(dp(44),dp(44)));
        FrameLayout body=new FrameLayout(host);screen.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        ListView list=new ListView(host);list.setDivider(new android.graphics.drawable.ColorDrawable(PANEL));list.setDividerHeight(dp(1));
        list.setPadding(dp(12),0,dp(12),0);list.setClipToPadding(false);body.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=text("저장한 페이지를 불러오는 중…",15,MUTED);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(24),dp(24),dp(24),dp(24));
        body.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        savedAdapter=new SavedAdapter();list.setAdapter(savedAdapter);list.setEmptyView(empty);
        d.setOnDismissListener(v->{
            if(listing==d){listing=null;savedAdapter=null;empty=null;}
            if(!closed&&!suppressReturn&&returnToTabs!=null)handler.post(returnToTabs);
        });
        showFull(d);refreshList();
    }
    private void refreshList(){
        if(closed||listing==null)return;
        Dialog expected=listing;
        io.execute(()->{
            List<OfflineArchive.Entry> entries=archive.list();
            ui(()->{if(listing==expected&&savedAdapter!=null){
                empty.setText("저장한 페이지가 없습니다.\n하단 메뉴에서 현재 페이지를 추가하세요.");
                savedAdapter.entries=new ArrayList<>(entries);savedAdapter.notifyDataSetChanged();
            }});
        });
    }
    private void delete(OfflineArchive.Entry e){
        new AlertDialog.Builder(host).setTitle("저장한 페이지 삭제").setMessage(e.title+"\n이 기기의 오프라인 저장본을 삭제할까요?")
            .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{
                io.execute(()->{boolean ok=archive.delete(e);ui(()->{toast(ok?"저장본을 삭제했습니다.":"삭제에 실패했습니다.");refreshList();});});
            }).show();
    }
    private void actions(OfflineArchive.Entry e){
        new AlertDialog.Builder(host).setTitle(e.title).setItems(new String[]{"오프라인으로 열기","원본 페이지 열기","삭제"},(d,n)->{
            if(n==0)showReader(e);else if(n==1)original(e);else delete(e);
        }).show();
    }
    private void original(OfflineArchive.Entry e){
        suppressReturn=true;if(reading!=null)reading.dismiss();if(listing!=null)listing.dismiss();
        if(!closed&&BrowserRules.webUrl(e.url))openOriginal.accept(e.url);
    }
    private final class SavedAdapter extends BaseAdapter{
        List<OfflineArchive.Entry> entries=new ArrayList<>();
        @Override public int getCount(){return entries.size();}
        @Override public Object getItem(int position){return entries.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public View getView(int index,View recycled,ViewGroup parent){
            OfflineArchive.Entry e=entries.get(index);
            LinearLayout r=row();r.setPadding(dp(4),dp(10),dp(2),dp(10));r.setMinimumHeight(dp(92));r.setBackgroundColor(BG);
            ImageView thumb=new ImageView(host);thumb.setBackground(rounded(PANEL,9));thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            thumb.setPadding(dp(3),dp(3),dp(3),dp(3));Bitmap bitmap=BitmapFactory.decodeFile(archive.thumb(e).getAbsolutePath());
            if(bitmap!=null)thumb.setImageBitmap(bitmap);else{thumb.setImageResource(android.R.drawable.ic_menu_view);thumb.setPadding(dp(13),dp(13),dp(13),dp(13));}
            r.addView(thumb,new LinearLayout.LayoutParams(dp(58),dp(72)));
            LinearLayout labels=column();labels.setPadding(dp(12),0,dp(4),0);r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            TextView title=text(e.title,15,INK);title.setTypeface(null,Typeface.BOLD);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);labels.addView(title);
            String domain=Uri.parse(e.url).getHost();TextView from=text(domain==null?e.url:domain,12,MUTED);from.setSingleLine(true);from.setEllipsize(TextUtils.TruncateAt.END);labels.addView(from);
            String date=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(e.created));
            TextView detail=text(date+" · "+android.text.format.Formatter.formatFileSize(host,e.size)+" · "+e.pages+"쪽",11,MUTED);detail.setMaxLines(2);labels.addView(detail);
            TextView more=text("⋮",24,INK);more.setGravity(Gravity.CENTER);more.setContentDescription("저장한 페이지 메뉴");more.setOnClickListener(v->actions(e));
            r.addView(more,new LinearLayout.LayoutParams(dp(42),dp(50)));
            r.setOnClickListener(v->showReader(e));r.setOnLongClickListener(v->{actions(e);return true;});
            r.setFocusable(true);r.setContentDescription(e.title+" 저장본");return r;
        }
    }
    private void showReader(OfflineArchive.Entry e){
        if(closed||reading!=null)return;
        LinearLayout screen=column();screen.setBackgroundColor(PANEL);Dialog d=fullDialog(screen);reading=d;
        LinearLayout h=header(screen);h.addView(control("‹","저장한 페이지 목록으로",d::dismiss),new LinearLayout.LayoutParams(dp(44),dp(44)));
        addHeading(h,e.title);
        TextView original=text("원본",13,MINT_INK);original.setGravity(Gravity.CENTER);original.setBackground(rounded(MINT,12));
        original.setOnClickListener(v->original(e));original.setContentDescription("인터넷에서 원본 페이지 열기");
        h.addView(original,new LinearLayout.LayoutParams(dp(53),dp(40)));
        TextView offline=text("오프라인 저장본 · "+e.pages+"쪽",12,MINT_INK);offline.setPadding(dp(14),0,dp(14),0);
        offline.setBackgroundColor(0xffe5faf5);screen.addView(offline,new LinearLayout.LayoutParams(-1,dp(35)));
        FrameLayout body=new FrameLayout(host);screen.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        ListView list=new ListView(host);list.setPadding(dp(8),dp(8),dp(8),dp(8));list.setClipToPadding(false);
        list.setDivider(new android.graphics.drawable.ColorDrawable(PANEL));list.setDividerHeight(dp(8));list.setSelector(android.R.color.transparent);
        body.addView(list,new FrameLayout.LayoutParams(-1,-1));
        TextView status=text("저장본을 여는 중…",15,MUTED);status.setGravity(Gravity.CENTER);body.addView(status,new FrameLayout.LayoutParams(-1,-1));
        ReaderSession session=new ReaderSession(e,list,status);reader=session;
        d.setOnDismissListener(v->{session.close();if(reading==d){reading=null;reader=null;}});
        showFull(d);session.open();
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
                ui(()->{if(done||req.canceled){b.recycle();return;}cache.put(req.key,b);req.view.setImageBitmap(b);req.hint.setVisibility(View.GONE);});
            }catch(Exception|OutOfMemoryError e){ui(()->{if(!done&&!req.canceled)req.hint.setText("이 페이지를 표시할 수 없습니다.");});}
        }
    }
    void close(){
        closed=true;generation++;handler.removeCallbacksAndMessages(null);
        if(reading!=null)reading.dismiss();else if(reader!=null)reader.close();
        if(listing!=null)listing.dismiss();io.shutdownNow();
    }
}
