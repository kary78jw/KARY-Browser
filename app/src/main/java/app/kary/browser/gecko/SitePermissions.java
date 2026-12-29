package app.kary.browser.gecko;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.widget.Toast;
import org.mozilla.geckoview.*;
import org.mozilla.geckoview.GeckoSession.PermissionDelegate;
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission;
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaSource;
import java.util.*;
import java.util.function.*;

/** Separate OS and web-origin grants. Never inherit normal-site decisions in private tabs. */
final class SitePermissions {
    private static final int REQUEST=6203;
    private final Activity activity;
    private final GeckoRuntime runtime;
    private final SharedPreferences media;
    private Runnable pendingAndroid,denyAndroid;
    private boolean androidDialog;
    private AlertDialog prompt;
    SitePermissions(Activity a,GeckoRuntime r){activity=a;runtime=r;media=a.getSharedPreferences("site_media_permissions",Context.MODE_PRIVATE);}
    void bind(GeckoSession session,BooleanSupplier current,Supplier<String> page,LongSupplier navigation,boolean privateMode){
        session.setPermissionDelegate(new PermissionDelegate(){
            @Override public void onAndroidPermissionsRequest(GeckoSession s,String[] permissions,Callback callback){
                if(!current.getAsBoolean()||permissions==null||permissions.length==0||androidDialog){callback.reject();return;}
                ArrayList<String> missing=new ArrayList<>();
                for(String permission:permissions){
                    if(!allowedAndroid(permission)){callback.reject();return;}
                    if(!has(permission))missing.add(permission);
                }
                if(missing.isEmpty()){callback.grant();return;}
                String url=page.get();long generation=navigation.getAsLong();
                denyAndroid=callback::reject;pendingAndroid=()->{
                    if(!current.getAsBoolean()||!url.equals(page.get())||generation!=navigation.getAsLong()){callback.reject();return;}
                    for(String p:permissions)if(!has(p)){
                        if(p.equals(Manifest.permission.ACCESS_FINE_LOCATION)&&has(Manifest.permission.ACCESS_COARSE_LOCATION))continue;
                        callback.reject();return;
                    }
                    callback.grant();
                };
                // Android requires coarse and fine to be requested together on recent releases.
                if(missing.contains(Manifest.permission.ACCESS_FINE_LOCATION)&&!missing.contains(Manifest.permission.ACCESS_COARSE_LOCATION))missing.add(Manifest.permission.ACCESS_COARSE_LOCATION);
                androidDialog=true;try{activity.requestPermissions(missing.toArray(new String[0]),REQUEST);}
                catch(RuntimeException e){androidDialog=false;cancelAndroid();}
            }
            @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s,ContentPermission perm){
                if(perm.permission!=PERMISSION_GEOLOCATION)return PermissionDelegate.super.onContentPermissionRequest(s,perm);
                if(!current.getAsBoolean()||!PrivacyRules.sameSecureOrigin(page.get(),perm.uri)||perm.privateMode!=privateMode)
                    return GeckoResult.fromValue(ContentPermission.VALUE_DENY);
                if(perm.value==ContentPermission.VALUE_ALLOW||perm.value==ContentPermission.VALUE_DENY)return GeckoResult.fromValue(perm.value);
                GeckoResult<Integer> result=new GeckoResult<>();String url=page.get();long generation=navigation.getAsLong();
                choose(PrivacyRules.origin(perm.uri),"위치 정보",()->current.getAsBoolean()&&url.equals(page.get())&&generation==navigation.getAsLong(),allow->
                    result.complete(allow?ContentPermission.VALUE_ALLOW:ContentPermission.VALUE_DENY));
                return result;
            }
            @Override public void onMediaPermissionRequest(GeckoSession s,String uri,MediaSource[] video,MediaSource[] audio,MediaCallback callback){
                MediaSource v=source(video,MediaSource.SOURCE_CAMERA),a=source(audio,MediaSource.SOURCE_MICROPHONE);
                if(!current.getAsBoolean()||!PrivacyRules.sameSecureOrigin(page.get(),uri)||(video!=null&&(v==null||!has(Manifest.permission.CAMERA)))||(audio!=null&&(a==null||!has(Manifest.permission.RECORD_AUDIO)))||(v==null&&a==null)){callback.reject();return;}
                String origin=PrivacyRules.origin(uri),url=page.get();long generation=navigation.getAsLong();
                String vk=origin+"|카메라",ak=origin+"|마이크";
                int vd=privateMode||v==null?0:media.getInt(vk,0),ad=privateMode||a==null?0:media.getInt(ak,0);
                if(vd==-1||ad==-1){callback.reject();return;}
                if((v==null||vd==1)&&(a==null||ad==1)){callback.grant(v,a);return;}
                choose(origin,v!=null&&a!=null?"카메라 및 마이크":v!=null?"카메라":"마이크",
                    ()->current.getAsBoolean()&&url.equals(page.get())&&generation==navigation.getAsLong(),allow->{
                        if(!privateMode&&current.getAsBoolean()&&url.equals(page.get())&&generation==navigation.getAsLong()){
                            SharedPreferences.Editor edit=media.edit();if(v!=null)edit.putInt(vk,allow?1:-1);if(a!=null)edit.putInt(ak,allow?1:-1);edit.apply();
                        }
                        if(allow)callback.grant(v,a);else callback.reject();
                    });
            }
        });
    }
    private void choose(String origin,String label,BooleanSupplier valid,Consumer<Boolean> done){
        if(prompt!=null||!valid.getAsBoolean()){done.accept(false);return;}
        final boolean[] completed={false};
        Consumer<Boolean> finish=allow->{if(completed[0])return;completed[0]=true;prompt=null;done.accept(allow&&valid.getAsBoolean());};
        prompt=PopupStyle.alert(activity).setTitle(label+" 권한").setMessage(origin+"\n이 사이트에서 "+label+" 사용을 허용하시겠습니까?")
            .setNegativeButton("차단",(d,w)->finish.accept(false)).setPositiveButton("허용",(d,w)->finish.accept(true)).setOnCancelListener(d->finish.accept(false)).create();
        prompt.setOnDismissListener(d->finish.accept(false));prompt.show();PopupStyle.finishAlert(prompt);
    }
    private static MediaSource source(MediaSource[] sources,int kind){if(sources!=null)for(MediaSource s:sources)if(s.source==kind)return s;return null;}
    private boolean has(String permission){return activity.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED;}
    private static boolean allowedAndroid(String s){return Manifest.permission.CAMERA.equals(s)||Manifest.permission.RECORD_AUDIO.equals(s)||Manifest.permission.ACCESS_FINE_LOCATION.equals(s)||Manifest.permission.ACCESS_COARSE_LOCATION.equals(s);}
    void onRequestPermissionsResult(int request){if(request!=REQUEST)return;androidDialog=false;Runnable next=pendingAndroid;pendingAndroid=null;denyAndroid=null;if(next!=null)next.run();}
    private void cancelAndroid(){Runnable deny=denyAndroid;pendingAndroid=null;denyAndroid=null;if(deny!=null)deny.run();}
    void cancelPending(){cancelAndroid();if(prompt!=null){AlertDialog d=prompt;prompt=null;d.dismiss();}}
    void clearMediaDecisions(){media.edit().clear().commit();}
    void manage(String filter){
        if(filter!=null&&filter.isEmpty())filter=null;
        final String selected=filter;
        try{runtime.getStorageController().getAllPermissions().accept(all->activity.runOnUiThread(()->showList(all,selected)),error->activity.runOnUiThread(()->toast("사이트 권한을 불러오지 못했습니다.")));}
        catch(RuntimeException e){toast("사이트 권한을 불러오지 못했습니다.");}
    }
    private void showList(List<ContentPermission> all,String filter){
        if(activity.isFinishing()||activity.isDestroyed())return;
        ArrayList<String> labels=new ArrayList<>();ArrayList<java.util.function.IntConsumer> edits=new ArrayList<>();
        if(all!=null)for(ContentPermission perm:all){
            if(perm.privateMode||perm.permission!=PermissionDelegate.PERMISSION_GEOLOCATION||perm.value==ContentPermission.VALUE_PROMPT)continue;
            String origin=PrivacyRules.origin(perm.uri);if(origin.isEmpty()||(filter!=null&&!filter.equals(origin)))continue;
            labels.add(origin+" · 위치 · "+(perm.value==ContentPermission.VALUE_ALLOW?"허용":"차단"));
            edits.add(value->runtime.getStorageController().setPermission(perm,value==1?ContentPermission.VALUE_ALLOW:value==-1?ContentPermission.VALUE_DENY:ContentPermission.VALUE_PROMPT));
        }
        TreeMap<String,?> sorted=new TreeMap<>(media.getAll());
        for(Map.Entry<String,?> item:sorted.entrySet()){
            String key=item.getKey();int split=key.lastIndexOf('|');if(split<0||(filter!=null&&!filter.equals(key.substring(0,split))))continue;
            labels.add(key.replace("|"," · ")+" · "+(Integer.valueOf(1).equals(item.getValue())?"허용":"차단"));
            edits.add(value->{if(value==0)media.edit().remove(key).apply();else media.edit().putInt(key,value).apply();});
        }
        AlertDialog.Builder builder=PopupStyle.alert(activity).setTitle("사이트 권한 관리").setPositiveButton("닫기",null);
        if(labels.isEmpty())builder.setMessage("저장된 일반 탭 위치·카메라·마이크 권한이 없습니다.");
        else builder.setItems(labels.toArray(new String[0]),(d,w)->PopupStyle.alert(activity).setTitle(labels.get(w)).setItems(new String[]{"허용","차단","초기화 (다시 묻기)"},(x,y)->{edits.get(w).accept(y==0?1:y==1?-1:0);toast("권한 변경 · 이미 사용 중인 권한은 해당 탭을 닫아 종료해 주세요.");manage(filter);}).setNegativeButton("취소",null).show());
        builder.show();
    }
    private void toast(String s){Toast.makeText(activity,s,Toast.LENGTH_SHORT).show();}
}
