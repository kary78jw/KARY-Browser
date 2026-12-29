package app.kary.browser.gecko;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/**
 * KARY release channel. No trust is placed in a downloaded manifest for APK identity:
 * an APK must be a higher version of this package signed by the installed app's signers.
 * The Android installer performs its own verification and always requests user consent.
 */
final class SelfUpdate {
    private static final int REQUEST_PICK=4101, REQUEST_PERMISSION=4102, REQUEST_INSTALL=4103;
    private static final long CHECK_INTERVAL=24L*60*60*1000;
    private static final int INK=0xff3a3a3a, MINT=0xff65ddc5, DARK_MINT=0xff17483f, SECONDARY=0xff686868;
    private final Activity host;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final PackageManager pm;
    private final String packageName;
    private final long currentCode;
    private final String currentName;
    private final JSONObject components;
    private final String defaultFeed;
    private boolean closed, busy, foreground;
    private Release available;
    private String status="";
    private AlertDialog dialog;
    private EditText feedInput;
    private TextView statusView, releaseView, lastCheckView, savedFeedView, releaseNotesView;
    private Button checkButton, downloadButton, importButton, installButton, saveButton;
    private Switch automatic;
    private ProgressBar progress;
    private File ready;
    private String readyName="";
    private long readyCode;
    private long lastProgressAt;

    private static final class Release {
        final long versionCode, size;
        final String name, sha, notes;
        final URI apk;
        final JSONObject components;
        Release(JSONObject j,String packageName) throws Exception {
            if(j.getInt("schema")!=1 || !packageName.equals(j.getString("packageName")))
                throw new IOException("KARY 업데이트 정보가 아닙니다.");
            versionCode=j.getLong("versionCode");name=j.getString("versionName").trim();
            size=j.getLong("sizeBytes");sha=UpdatePolicy.hash(j.getString("sha256"));
            apk=UpdatePolicy.https(j.getString("apkUrl"));
            if(versionCode<=0 || versionCode>Integer.MAX_VALUE || name.isEmpty() || name.length()>80 ||
                    !UpdatePolicy.validSize(size))throw new IOException("버전 또는 파일 크기가 올바르지 않습니다.");
            notes=limit(j.optString("releaseNotes",""),2000);
            JSONObject c=j.optJSONObject("components");components=c==null?new JSONObject():c;
        }
    }
    private static final class Candidate {
        final File file;final PackageInfo info;
        Candidate(File file,PackageInfo info){this.file=file;this.info=info;}
    }
    private static String limit(String s,int n){return s.length()>n?s.substring(0,n):s;}
    SelfUpdate(Activity host) {
        this.host=host;pm=host.getPackageManager();packageName=host.getPackageName();
        prefs=host.getSharedPreferences("self_update",Activity.MODE_PRIVATE);
        PackageInfo info;
        try{info=pm.getPackageInfo(packageName,0);}catch(PackageManager.NameNotFoundException e){throw new IllegalStateException(e);}
        currentCode=info.getLongVersionCode();currentName=info.versionName;
        JSONObject versions;
        try(InputStream in=host.getAssets().open("kary-engine-versions.json")){
            versions=new JSONObject(new String(readBounded(in,UpdatePolicy.MAX_FEED_BYTES),StandardCharsets.UTF_8));
        }catch(Exception e){versions=new JSONObject();}
        components=versions;
        String configured="";
        try(InputStream in=host.getAssets().open("kary-release-channel.txt")){
            configured=UpdatePolicy.feed(new String(readBounded(in,4096),StandardCharsets.UTF_8));
        }catch(Exception ignored){}
        defaultFeed=configured;
        restoreReady();
        status=feed().isEmpty()?"배포 주소를 등록하시면 자동 확인을 사용할 수 있습니다.":"업데이트를 확인해 주세요.";
    }
    String currentName(){return currentName;}
    String componentSummary(){return "GeckoView "+component(components,"geckoView")+"\nuBlock Origin "+component(components,"uBlockOrigin")+"\nVideo Background Play Fix "+component(components,"videoBackgroundPlayFix");}
    private static String component(JSONObject c,String key){return limit(c.optString(key,"정보 없음"),100);}
    private String feed(){return prefs.getString("feed",defaultFeed);}
    private int dp(int n){return Math.round(n*host.getResources().getDisplayMetrics().density);}
    private void restoreReady(){
        String saved=prefs.getString("ready","");
        long code=prefs.getLong("ready_code",0);
        if(UpdatePolicy.validFileName(saved)&&UpdatePolicy.newer(currentCode,code)){
            File f=new File(UpdateFileProvider.directory(host),saved);
            if(f.isFile()){ready=f;readyCode=code;readyName=prefs.getString("ready_name","");}
        }
        if(ready==null)prefs.edit().remove("ready").remove("ready_code").remove("ready_name").apply();
        // An old APK can be removed once its version is installed; retain the latest
        // verified candidate when installation was canceled.
        File dir=UpdateFileProvider.directory(host);
        File[] files=dir.listFiles();
        if(files!=null)for(File f:files){
            if(f.getName().endsWith(".part.apk") || (UpdatePolicy.validFileName(f.getName()) && (ready==null || !f.equals(ready)))) f.delete();
        }
    }
    void foreground(boolean state){
        foreground=state;
        if(!state||closed||busy||feed().isEmpty()||!prefs.getBoolean("automatic",true))return;
        long last=prefs.getLong("last_attempt",0),now=System.currentTimeMillis();
        if(last==0||now<last||now-last>=CHECK_INTERVAL)check(true);
    }
    void close(){closed=true;worker.shutdownNow();if(dialog!=null)dialog.dismiss();}
    private TextView label(String s,int sp,int color){
        TextView t=new TextView(host);t.setText(s);t.setTextSize(sp);t.setTextColor(color);t.setGravity(Gravity.START);
        t.setPadding(0,dp(3),0,dp(3));return t;
    }
    private void add(LinearLayout parent,View v){parent.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private Button btn(String s,boolean primary){
        Button b=new Button(host);b.setText(s);b.setTextSize(14);b.setAllCaps(false);
        b.setTextColor(primary?DARK_MINT:INK);b.setBackground(PopupStyle.pressable(host,primary?MINT:0xffeef3f4,14));
        b.setMinimumHeight(dp(46));b.setPadding(dp(12),dp(8),dp(12),dp(8));return b;
    }
    private void addButton(LinearLayout p,Button b){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(48));lp.topMargin=dp(5);p.addView(b,lp);
    }
    void show(){
        if(closed||host.isFinishing()||dialog!=null&&dialog.isShowing())return;
        LinearLayout body=new LinearLayout(host);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(4),dp(16),dp(12));
        body.setFocusableInTouchMode(true);
        TextView installed=label("KARY Browser "+currentName+" ("+currentCode+")",17,INK);
        installed.setTypeface(null,Typeface.BOLD);
        LinearLayout info=new LinearLayout(host);info.setOrientation(LinearLayout.VERTICAL);info.setPadding(dp(14),dp(12),dp(14),dp(12));info.setBackground(PopupStyle.card(host));
        add(info,installed);add(info,label(componentSummary(),13,SECONDARY));add(info,label("독립 개발 앱",12,SECONDARY));add(body,info);

        checkButton=btn("업데이트 확인",true);addButton(body,checkButton);checkButton.setOnClickListener(v->check(false));
        statusView=label("",14,INK);add(body,statusView);
        progress=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));add(body,progress);
        releaseView=label("",14,SECONDARY);add(body,releaseView);
        downloadButton=btn("다운로드 및 검증",true);addButton(body,downloadButton);downloadButton.setOnClickListener(v->download());
        installButton=btn("검증된 APK 설치",true);addButton(body,installButton);installButton.setOnClickListener(v->install());
        automatic=new Switch(host);automatic.setText("앱 자동 업데이트 확인");automatic.setTextColor(INK);
        automatic.setChecked(prefs.getBoolean("automatic",true));automatic.setMinHeight(dp(44));
        automatic.setOnCheckedChangeListener((button,value)->prefs.edit().putBoolean("automatic",value).apply());add(body,automatic);
        lastCheckView=label("",12,SECONDARY);add(body,lastCheckView);

        // Keep the default app-information page compact. The existing custom feed
        // and local APK import remain accessible without a second popup.
        Button advancedButton=btn("배포 설정 및 APK 선택",false);addButton(body,advancedButton);
        LinearLayout advanced=new LinearLayout(host);advanced.setOrientation(LinearLayout.VERTICAL);advanced.setVisibility(View.GONE);add(body,advanced);
        advancedButton.setOnClickListener(v->{
            boolean open=advanced.getVisibility()!=View.VISIBLE;
            advanced.setVisibility(open?View.VISIBLE:View.GONE);
            advancedButton.setText(open?"배포 설정 접기":"배포 설정 및 APK 선택");
        });
        TextView server=label("업데이트 배포 주소",15,INK);server.setTypeface(null,Typeface.BOLD);add(advanced,server);
        feedInput=new EditText(host);feedInput.setTextSize(14);feedInput.setSingleLine(true);
        feedInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        feedInput.setHint("GitHub 사용자/저장소 또는 HTTPS 주소");feedInput.setText(feed());add(advanced,feedInput);
        saveButton=btn("배포 주소 저장",false);addButton(advanced,saveButton);saveButton.setOnClickListener(v->saveFeed());
        savedFeedView=label("",12,SECONDARY);add(advanced,savedFeedView);
        importButton=btn("저장된 APK 선택하여 업데이트",false);addButton(advanced,importButton);importButton.setOnClickListener(v->pick());
        releaseNotesView=label("",13,SECONDARY);add(advanced,releaseNotesView);
        add(advanced,label("엔진과 내장 확장은 새 APK에 포함됩니다. 앱과 동일한 서명, 더 높은 버전만 설치할 수 있습니다.",12,SECONDARY));
        ScrollView scroll=new ScrollView(host);scroll.setFillViewport(false);scroll.addView(body);
        dialog=PopupStyle.alert(host).setTitle("앱 정보").setView(scroll).create();
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(x->{dialog=null;feedInput=null;statusView=null;});
        body.requestFocus();dialog.show();PopupStyle.finishAlert(dialog);dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        android.content.res.Configuration config=host.getResources().getConfiguration();
        resizeDialog(new ResponsiveLayout(config.screenWidthDp,config.screenHeightDp));
        render();
    }
    void resizeDialog(ResponsiveLayout layout){
        if(dialog==null||!dialog.isShowing()||dialog.getWindow()==null)return;
        dialog.getWindow().setLayout(dp(layout.expanded?layout.dialogWidth:Math.max(1,layout.width-24)),-2);
    }
    private void render(){
        if(dialog==null||!dialog.isShowing()||statusView==null)return;
        savedFeedView.setText(feed().isEmpty()?"등록된 주소 없음":"등록됨: "+feed());
        long last=prefs.getLong("last_success",0);
        lastCheckView.setText(last==0?"마지막 성공 확인: 없음":"마지막 성공 확인: "+DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(new Date(last)));
        statusView.setText(status+(ready==null?"":"\n설치 대기: "+readyName+" ("+readyCode+")"));
        if(available!=null){
            releaseView.setText("새 버전 "+available.name+" · "+String.format(Locale.KOREA,"%.1f MB",available.size/1000000d)+
              "\nGeckoView "+component(available.components,"geckoView")+
              "\nuBlock Origin "+component(available.components,"uBlockOrigin")+
              "\nVideo Background Play Fix "+component(available.components,"videoBackgroundPlayFix"));
        } else releaseView.setText("");
        releaseView.setVisibility(available==null?View.GONE:View.VISIBLE);
        releaseNotesView.setText(available==null?"":available.notes);
        releaseNotesView.setVisibility(available!=null&&!available.notes.isEmpty()?View.VISIBLE:View.GONE);
        progress.setVisibility(busy?View.VISIBLE:View.GONE);
        checkButton.setEnabled(!busy&&!feed().isEmpty());saveButton.setEnabled(!busy);feedInput.setEnabled(!busy);
        importButton.setEnabled(!busy);automatic.setEnabled(!busy);
        downloadButton.setVisibility(available==null?View.GONE:View.VISIBLE);
        downloadButton.setEnabled(!busy&&(ready==null||readyCode!=availableCode()));
        installButton.setVisibility(ready==null?View.GONE:View.VISIBLE);installButton.setEnabled(!busy);
        for(Button b:new Button[]{checkButton,saveButton,importButton,downloadButton,installButton})b.setAlpha(b.isEnabled()?1f:.55f);
    }
    private long availableCode(){return available==null?-1:available.versionCode;}
    private void saveFeed(){
        String value=feedInput.getText().toString().trim();
        try{
            value=UpdatePolicy.feed(value);
            if(!value.equals(feed())){
                prefs.edit().putString("feed",value).remove("last_attempt").remove("last_success").apply();
                available=null;
            }
            status=value.isEmpty()?"배포 주소를 제거했습니다.":"주소를 저장했습니다. 업데이트 확인을 누르세요.";
            feedInput.setText(value);render();
        }catch(Exception e){feedInput.setError("GitHub 저장소 또는 유효한 HTTPS 주소를 입력해 주세요.");}
    }
    private void ui(Runnable action){host.runOnUiThread(()->{if(!closed&&!host.isFinishing())action.run();});}
    private void begin(String message,boolean determinate){
        busy=true;status=message;lastProgressAt=0;
        if(progress!=null){progress.setIndeterminate(!determinate);progress.setProgress(0);}render();
    }
    private void finish(String message){busy=false;status=message;render();}
    private void check(boolean auto){
        if(closed||busy||feed().isEmpty())return;
        String url=feed();available=null;begin("새 버전 확인 중…",false);
        prefs.edit().putLong("last_attempt",System.currentTimeMillis()).apply();
        worker.execute(()->{
            try{
                Release release=fetchRelease(url,packageName);
                ui(()->{
                    prefs.edit().putLong("last_success",System.currentTimeMillis()).apply();
                    available=UpdatePolicy.newer(currentCode,release.versionCode)?release:null;
                    finish(available==null?"설치된 버전이 현재 배포판과 같거나 더 최신입니다.":"새 업데이트가 있습니다.");
                    if(auto&&available!=null&&foreground&&dialog==null)
                        Toast.makeText(host,"KARY Browser "+available.name+" 업데이트가 있습니다. 앱 정보에서 확인하세요.",Toast.LENGTH_LONG).show();
                });
            }catch(Exception e){ui(()->finish("업데이트 확인 실패: "+friendly(e)));}
        });
    }
    private static Release fetchRelease(String url,String packageName)throws Exception{
        HttpsURLConnection c=open(UpdatePolicy.https(url),"application/json");
        try(InputStream in=c.getInputStream()){
            return new Release(new JSONObject(new String(readBounded(in,UpdatePolicy.MAX_FEED_BYTES),StandardCharsets.UTF_8)),packageName);
        }finally{c.disconnect();}
    }
    private static HttpsURLConnection open(URI start,String accept)throws Exception{
        URI uri=start;
        for(int hop=0;hop<=5;hop++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            HttpsURLConnection c=(HttpsURLConnection)UpdatePolicy.https(uri.toString()).toURL().openConnection();
            c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);c.setRequestProperty("Accept",accept);c.setRequestProperty("Accept-Encoding","identity");
            int status;
            try{status=c.getResponseCode();}catch(Exception e){c.disconnect();throw e;}
            if(status==200)return c;
            if(status==301||status==302||status==303||status==307||status==308){
                String loc=c.getHeaderField("Location");c.disconnect();
                if(loc==null)throw new IOException("잘못된 리디렉션입니다.");
                uri=UpdatePolicy.https(uri.resolve(loc).toString());continue;
            }
            c.disconnect();throw new IOException("서버 응답 HTTP "+status);
        }
        throw new IOException("리디렉션 횟수가 너무 많습니다.");
    }
    private static byte[] readBounded(InputStream in,int limit)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] bytes=new byte[8192];int n,total=0;
        while((n=in.read(bytes))!=-1){
            if(n==0)continue;total+=n;if(total>limit)throw new IOException("업데이트 정보가 너무 큽니다.");
            out.write(bytes,0,n);
        }
        return out.toByteArray();
    }
    private void download(){
        if(closed||busy||available==null)return;
        Release release=available;begin("APK 다운로드 중…",true);
        worker.execute(()->{
            HttpsURLConnection c=null;
            try{
                c=open(release.apk,"application/vnd.android.package-archive, application/octet-stream");
                long declared=c.getContentLengthLong();
                if(declared>=0&&declared!=release.size)throw new IOException("서버 파일 크기가 배포 정보와 다릅니다.");
                try(InputStream in=c.getInputStream()){Candidate candidate=copyAndVerify(in,release);ui(()->markReady(candidate));}
            }catch(Exception e){ui(()->finish("다운로드 실패: "+friendly(e)));}
            finally{if(c!=null)c.disconnect();}
        });
    }
    private void pick(){
        if(closed||busy)return;
        try{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");
            host.startActivityForResult(i,REQUEST_PICK);
        }catch(ActivityNotFoundException e){finish("파일 선택기를 열 수 없습니다.");}
    }
    boolean onActivityResult(int request,int result,Intent data){
        if(request==REQUEST_PICK){
            if(result==Activity.RESULT_OK&&data!=null&&data.getData()!=null&&!busy){
                Uri uri=data.getData();
                if(!"content".equals(uri.getScheme())){finish("지원하지 않는 파일 주소입니다.");return true;}
                begin("APK 파일 확인 중…",false);
                worker.execute(()->{
                    try(InputStream in=host.getContentResolver().openInputStream(uri)){
                        if(in==null)throw new IOException("파일을 열 수 없습니다.");
                        Candidate candidate=copyAndVerify(in,null);ui(()->markReady(candidate));
                    }catch(Exception e){ui(()->finish("APK 검증 실패: "+friendly(e)));}
                });
            }
            return true;
        }
        if(request==REQUEST_PERMISSION){
            if(pm.canRequestPackageInstalls()){install();}
            else finish("설치 권한이 허용되지 않았습니다. 다시 설치를 선택할 수 있습니다.");
            return true;
        }
        if(request==REQUEST_INSTALL){
            finish(result==Activity.RESULT_OK?"설치가 완료되었습니다.":"설치를 마치지 않았습니다. 필요하면 다시 설치하세요.");
            return true;
        }
        return false;
    }
    private Candidate copyAndVerify(InputStream in,Release release)throws Exception{
        File dir=UpdateFileProvider.directory(host);
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("업데이트 저장 공간을 만들 수 없습니다.");
        long expected=release==null?0:release.size;
        if(expected>0&&dir.getUsableSpace()<expected+32L*1024*1024)throw new IOException("저장 공간이 부족합니다.");
        File temp=File.createTempFile("update-", ".part.apk",dir);
        try{
            MessageDigest hash=MessageDigest.getInstance("SHA-256");long total=0;
            try(FileOutputStream out=new FileOutputStream(temp)){
                byte[] buf=new byte[65536];int n;
                while((n=in.read(buf))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    if(n==0)continue;
                    total+=n;
                    if(total>UpdatePolicy.MAX_APK_BYTES||(expected>0&&total>expected))throw new IOException("허용 파일 크기를 초과했습니다.");
                    out.write(buf,0,n);hash.update(buf,0,n);
                    long now=System.currentTimeMillis();
                    if(expected>0&&now-lastProgressAt>=250){
                        lastProgressAt=now;int fraction=(int)(100*total/expected);
                        ui(()->{status="다운로드 중 · "+fraction+"%";if(progress!=null)progress.setProgress(fraction);render();});
                    }
                }
                out.getFD().sync();
            }
            if(!UpdatePolicy.validSize(total)||expected>0&&total!=expected)throw new IOException("파일 크기가 올바르지 않습니다.");
            String digest=UpdatePolicy.hex(hash.digest());
            if(release!=null&&!release.sha.equals(digest))throw new SecurityException("SHA-256이 일치하지 않습니다.");
            ui(()->{status="APK 패키지 및 서명 검증 중…";if(progress!=null)progress.setIndeterminate(true);render();});
            PackageInfo candidate=validatePackage(temp,release);
            File target=new File(dir,digest+".apk");
            // The private content URI is hash-specific; never replace the content behind a previously granted URI.
            if(target.exists()){
                if(!digest.equals(fileHash(target)))throw new SecurityException("기존 파일의 무결성이 손상되었습니다.");
            }else if(!temp.renameTo(target))throw new IOException("검증 파일 저장에 실패했습니다.");
            return new Candidate(target,candidate);
        }finally{temp.delete();}
    }
    private PackageInfo validatePackage(File apk,Release release)throws Exception{
        PackageInfo installed=pm.getPackageInfo(packageName,PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(candidate==null||!packageName.equals(candidate.packageName))throw new SecurityException("KARY Browser APK가 아닙니다.");
        long code=candidate.getLongVersionCode();
        if(!UpdatePolicy.newer(installed.getLongVersionCode(),code))throw new SecurityException("현재 버전보다 높은 APK만 설치할 수 있습니다.");
        if(candidate.applicationInfo==null||candidate.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT||
                candidate.splitNames!=null&&candidate.splitNames.length>0)throw new SecurityException("기기와 호환되는 단일 APK가 아닙니다.");
        if(!sameSigners(installed,candidate))throw new SecurityException("현재 앱과 서명이 다른 APK입니다.");
        if(release!=null&&(code!=release.versionCode||!release.name.equals(candidate.versionName)))throw new SecurityException("APK 버전이 배포 정보와 다릅니다.");
        return candidate;
    }
    private static boolean sameSigners(PackageInfo a,PackageInfo b){
        if(a.signingInfo==null||b.signingInfo==null)return false;
        Signature[] x=a.signingInfo.getApkContentsSigners(),y=b.signingInfo.getApkContentsSigners();
        if(x==null||y==null||x.length==0||x.length!=y.length)return false;
        return new HashSet<>(Arrays.asList(x)).equals(new HashSet<>(Arrays.asList(y)));
    }
    private static String fileHash(File file)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){
            byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if(n>0)md.update(buf,0,n);
            }
        }
        return UpdatePolicy.hex(md.digest());
    }
    private void markReady(Candidate candidate){
        ready=candidate.file;readyName=candidate.info.versionName;readyCode=candidate.info.getLongVersionCode();
        prefs.edit().putString("ready",ready.getName()).putString("ready_name",readyName).putLong("ready_code",readyCode).apply();
        finish("APK 검증 완료. 설치 버튼을 눌러 Android 설치 화면으로 이동하세요.");
        if(dialog==null&&foreground)show();
    }
    private void install(){
        if(closed||busy||ready==null)return;
        if(!pm.canRequestPackageInstalls()){
            try{
                status="Android 설정에서 이 앱의 설치 권한을 허용하고 돌아오세요.";render();
                host.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+packageName)),REQUEST_PERMISSION);
            }catch(ActivityNotFoundException e){finish("설치 권한 설정을 열 수 없습니다.");}
            return;
        }
        File file=ready;begin("설치 전 무결성 재검증 중…",false);
        worker.execute(()->{
            try{
                if(!UpdatePolicy.validFileName(file.getName())||!fileHash(file).equals(file.getName().substring(0,64)))
                    throw new SecurityException("저장 파일의 SHA-256이 일치하지 않습니다.");
                PackageInfo candidate=validatePackage(file,null);
                ui(()->{
                    finish("Android 설치 화면에서 "+candidate.versionName+" 업데이트를 확인하세요.");
                    if(!foreground){status="다시 설치를 누르세요.";render();return;}
                    try{
                        Uri uri=UpdateFileProvider.uri(host,file);
                        Intent i=new Intent(Intent.ACTION_INSTALL_PACKAGE);
                        i.setDataAndType(uri,"application/vnd.android.package-archive");
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        i.putExtra(Intent.EXTRA_RETURN_RESULT,true);
                        host.startActivityForResult(i,REQUEST_INSTALL);
                    }catch(Exception e){finish("Android 설치 화면을 열 수 없습니다: "+friendly(e));}
                });
            }catch(Exception e){ui(()->{ready=null;prefs.edit().remove("ready").remove("ready_code").remove("ready_name").apply();file.delete();finish("설치 차단: "+friendly(e));});}
        });
    }
    private static String friendly(Exception e){
        if(e instanceof java.net.SocketTimeoutException)return "연결 시간이 초과되었습니다.";
        if(e instanceof java.net.UnknownHostException)return "서버 주소를 찾을 수 없습니다.";
        if(e instanceof javax.net.ssl.SSLException)return "보안 연결을 확인할 수 없습니다.";
        if(e instanceof SecurityException||e instanceof IllegalArgumentException||e instanceof IOException){
            String m=e.getMessage();return m==null?"파일 또는 연결을 확인하세요.":limit(m,180);
        }
        return "배포 정보 또는 파일 형식이 올바르지 않습니다.";
    }
}
