package app.kary.browser.gecko;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.widget.Toast;
import org.mozilla.geckoview.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Uses the original Gecko response, not a second unauthenticated network request.
 * Storage access is granted only for the document explicitly chosen by the user. */
final class BrowserFiles {
    static final int DOWNLOAD=6201,UPLOAD=6202;
    private final Activity activity;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private WebResponse pendingDownload;
    private boolean downloadPicker,uploadPicker,copying;
    private volatile boolean closed;
    private volatile InputStream currentStream;
    private GeckoSession.PromptDelegate.FilePrompt pendingPrompt;
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> pendingResult;
    private BooleanSupplier validUpload;
    BrowserFiles(Activity activity){this.activity=activity;}
    void bind(GeckoSession session,BooleanSupplier current,Supplier<String> url,LongSupplier navigation){
        session.setPromptDelegate(new GeckoSession.PromptDelegate(){
            @Override public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s,FilePrompt prompt){
                if(closed||downloadPicker||uploadPicker||!current.getAsBoolean()||!BrowserRules.webUrl(url.get())||prompt.type==FilePrompt.Type.FOLDER)return GeckoResult.fromValue(prompt.dismiss());
                String page=url.get();long generation=navigation.getAsLong();GeckoResult<PromptResponse> result=new GeckoResult<>();
                pendingPrompt=prompt;pendingResult=result;validUpload=()->current.getAsBoolean()&&page.equals(url.get())&&generation==navigation.getAsLong();
                Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,prompt.type==FilePrompt.Type.MULTIPLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if(prompt.mimeTypes!=null){
                    ArrayList<String> mimes=new ArrayList<>();
                    for(String mime:prompt.mimeTypes)if(mime!=null&&mime.contains("/"))mimes.add(mime);
                    if(mimes.size()==1)intent.setType(mimes.get(0));
                    else if(!mimes.isEmpty())intent.putExtra(Intent.EXTRA_MIME_TYPES,mimes.toArray(new String[0]));
                }
                uploadPicker=true;
                try{activity.startActivityForResult(intent,UPLOAD);}
                catch(RuntimeException e){uploadPicker=false;finishUpload(null);}
                return result;
            }
        });
    }
    void download(WebResponse response,BooleanSupplier current){
        if(response==null||response.body==null)return;
        if(closed||downloadPicker||uploadPicker||copying||!current.getAsBoolean()){closeStream(response.body);return;}
        String name=PrivacyRules.fileName(PrivacyRules.header(response.headers,"Content-Disposition"),response.uri);
        String mime=PrivacyRules.mime(PrivacyRules.header(response.headers,"Content-Type"));
        pendingDownload=response;downloadPicker=true;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime)
            .putExtra(Intent.EXTRA_TITLE,name).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try{activity.startActivityForResult(intent,DOWNLOAD);}
        catch(RuntimeException e){downloadPicker=false;pendingDownload=null;closeStream(response.body);toast("파일 저장 위치를 열 수 없습니다.");return;}
        handler.postDelayed(()->{if(pendingDownload==response){pendingDownload=null;closeStream(response.body);toast("저장 위치 선택 시간이 초과되었습니다.");}},120000);
    }
    private boolean safeUri(Uri uri){
        if(uri==null||!"content".equals(uri.getScheme())||uri.getAuthority()==null)return false;
        String authority=uri.getAuthority();return !authority.equals(activity.getPackageName())&&!authority.startsWith(activity.getPackageName()+".");
    }
    boolean onActivityResult(int request,int result,Intent data){
        if(request==UPLOAD){uploadPicker=false;finishUpload(result==Activity.RESULT_OK?data:null);return true;}
        if(request!=DOWNLOAD)return false;
        downloadPicker=false;WebResponse response=pendingDownload;pendingDownload=null;
        if(response==null)return true;
        Uri uri=data==null?null:data.getData();
        if(result!=Activity.RESULT_OK||!safeUri(uri)||closed){closeStream(response.body);return true;}
        copying=true;currentStream=response.body;
        try{io.execute(()->{
            boolean ok=false;
            try(InputStream in=response.body;OutputStream out=activity.getContentResolver().openOutputStream(uri,"w")){
                if(out==null)throw new IOException("no destination");
                byte[] buffer=new byte[64*1024];int n;while((n=in.read(buffer))!=-1){if(closed)throw new IOException("closed");out.write(buffer,0,n);}out.flush();ok=true;
            }catch(Exception e){try{DocumentsContract.deleteDocument(activity.getContentResolver(),uri);}catch(Exception ignored){}}
            finally{currentStream=null;}
            final boolean success=ok;handler.post(()->{copying=false;toast(success?"파일 저장 완료":"파일 저장 실패 · 저장 위치를 확인해 주세요.");});
        });}catch(RejectedExecutionException e){copying=false;currentStream=null;closeStream(response.body);}
        return true;
    }
    private void finishUpload(Intent data){
        GeckoSession.PromptDelegate.FilePrompt prompt=pendingPrompt;GeckoResult<GeckoSession.PromptDelegate.PromptResponse> result=pendingResult;
        BooleanSupplier valid=validUpload;pendingPrompt=null;pendingResult=null;validUpload=null;
        if(prompt==null||result==null||prompt.isComplete())return;
        try{
            ArrayList<Uri> uris=new ArrayList<>();
            if(!closed&&data!=null&&valid!=null&&valid.getAsBoolean()){
                ClipData clip=data.getClipData();
                if(clip!=null){for(int i=0;i<clip.getItemCount()&&i<100;i++){Uri u=clip.getItemAt(i).getUri();if(safeUri(u))uris.add(u);}}
                else if(safeUri(data.getData()))uris.add(data.getData());
            }
            if(uris.isEmpty())result.complete(prompt.dismiss());
            else if(prompt.type==GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE)result.complete(prompt.confirm(activity,uris.toArray(new Uri[0])));
            else result.complete(prompt.confirm(activity,uris.get(0)));
        }catch(RuntimeException e){if(!prompt.isComplete())result.complete(prompt.dismiss());else result.completeExceptionally(e);}
    }
    void cancelPending(){WebResponse r=pendingDownload;pendingDownload=null;if(r!=null)closeStream(r.body);finishUpload(null);closeStream(currentStream);}
    void close(){closed=true;cancelPending();handler.removeCallbacksAndMessages(null);io.shutdownNow();}
    private static void closeStream(InputStream in){if(in!=null)try{in.close();}catch(IOException ignored){}}
    private void toast(String s){if(!closed)Toast.makeText(activity,s,Toast.LENGTH_SHORT).show();}
}
