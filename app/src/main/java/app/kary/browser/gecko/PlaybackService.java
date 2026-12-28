package app.kary.browser.gecko;

import android.app.*;
import android.content.*;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.os.*;
import org.mozilla.geckoview.MediaSession;

public class PlaybackService extends Service {
    private static MediaSession engine;
    private static String title="KARY Browser";
    private static boolean playing;
    private static PlaybackService instance;
    private android.media.session.MediaSession system;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable expire=()->{if(!playing)stopSelf();};
    private static final int ID=612;
    static void update(Context c, MediaSession s, String label, boolean play, boolean mayStart){
        engine=s; title=label==null||label.isEmpty()?"KARY Browser":label;playing=play;
        if(instance!=null)instance.render();
        else if(play&&mayStart)try{c.startForegroundService(new Intent(c,PlaybackService.class));}catch(RuntimeException ignored){}
    }
    static void clear(Context c){
        engine=null;playing=false;title="KARY Browser";
        if(instance!=null){
            instance.handler.removeCallbacksAndMessages(null);
            if(instance.system!=null){instance.system.setMetadata(null);instance.system.setPlaybackState(null);instance.system.setActive(false);}
            instance.stopForeground(STOP_FOREGROUND_REMOVE);instance.stopSelf();
        }else c.stopService(new Intent(c,PlaybackService.class));
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(manager!=null)manager.cancel(ID);
    }
    @Override public void onCreate(){
        super.onCreate(); instance=this;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("playback","미디어 재생",NotificationManager.IMPORTANCE_LOW));
        system=new android.media.session.MediaSession(this,"KARY");
        system.setCallback(new android.media.session.MediaSession.Callback(){
            @Override public void onPlay(){if(engine!=null)engine.play();}
            @Override public void onPause(){if(engine!=null)engine.pause();}
            @Override public void onStop(){if(engine!=null)engine.stop();stopSelf();}
        });
        system.setActive(true);
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){
        render();
        if(engine!=null&&i!=null){String a=i.getAction();if("pause".equals(a))engine.pause();else if("play".equals(a))engine.play();else if("stop".equals(a)){engine.stop();stopSelf();}}
        if(engine==null)stopSelf();
        return START_NOT_STICKY;
    }
    private PendingIntent command(String action,int id){return PendingIntent.getService(this,id,new Intent(this,PlaybackService.class).setAction(action),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private void render(){
        if(system==null)return;
        system.setActive(true);
        system.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).build());
        system.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP)
            .setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,PlaybackState.PLAYBACK_POSITION_UNKNOWN,playing?1f:0f).build());
        PendingIntent launch=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n=new Notification.Builder(this,"playback").setSmallIcon(R.drawable.ic_playback).setContentTitle(title).setContentText("KARY Browser").setContentIntent(launch)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(playing)
            .addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"일시정지":"재생",command(playing?"pause":"play",1)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"종료",command("stop",2)).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(system.getSessionToken()).setShowActionsInCompactView(0,1)).build();
        try{startForeground(ID,n);}catch(RuntimeException err){stopSelf();return;}
        handler.removeCallbacks(expire);if(!playing)handler.postDelayed(expire,120000);
    }
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);if(system!=null){system.setActive(false);system.release();}if(instance==this)instance=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
