package de.ortspunkt.app;

import android.app.*;
import android.content.*;
import android.location.LocationManager;
import android.os.*;
import android.provider.Settings;

// Bound only for protected sessions. This process may still run while the simulation process is stalled.
public final class GuardService extends Service {
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Binder binder=new Binder();
    private SessionStore store;
    private String sessionId;
    private Intent resume;
    @Override public void onCreate(){super.onCreate(); store=new SessionStore(this);}
    @Override public IBinder onBind(Intent intent){
        sessionId=intent.getStringExtra("session");
        resume=new Intent(intent).setClass(this,MockService.class);
        timer.removeCallbacks(check); timer.post(check); return binder;
    }
    private final Runnable check=new Runnable(){
        public void run(){
            SessionStore.State s=store.read();
            if(s.id.equals(sessionId) && s.late()) trip("gap");
            timer.postDelayed(this,1000);
        }
    };
    private void trip(String reason){
        // Re-check the session inside the transaction: a normal stop must win over an old alarm.
        android.database.sqlite.SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try{
            SessionStore.State s=store.read();
            if(!s.id.equals(sessionId) || !s.guard || !s.open() || s.phase.equals("held"))return;
            if(reason.equals("gap") && !s.late())return;
            db.execSQL("INSERT OR REPLACE INTO latch(slot,id,reason) VALUES(1,?,?)",new Object[]{s.id,reason});
            LocationManager lm=getSystemService(LocationManager.class);
            for(String p:MockOutputs.platformNames()){
                try{lm.setTestProviderEnabled(p,false);}
                catch(IllegalArgumentException | SecurityException ignored){}
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        NotificationManager nm=getSystemService(NotificationManager.class);
        PendingIntent settings=PendingIntent.getActivity(this,2,new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification alert=new Notification.Builder(this,"interruptions").setSmallIcon(R.drawable.ic_pin)
                .setContentTitle(getString(R.string.held)).setContentText(getString(R.string.guard_short))
                .setContentIntent(settings).addAction(new Notification.Action.Builder(null,getString(R.string.location_settings),settings).build()).build();
        nm.notify(2,alert);
    }
    @Override public boolean onUnbind(Intent intent){
        timer.removeCallbacks(check);
        // Intentional stop/release was committed before unbinding.
        trip("restart");
        SessionStore.State s=store.read();
        if(s.open() && s.guard && s.id.equals(sessionId) && resume!=null && resume.hasExtra("lat")){
            // Android may defer recovery while the app is backgrounded.
            android.content.SharedPreferences attempts=getSharedPreferences("guard-recovery",MODE_PRIVATE);
            long now=SystemClock.elapsedRealtime();
            long previous=attempts.getLong("when",0);
            if(!sessionId.equals(attempts.getString("id","")) || now<previous || now-previous>=15000){
                attempts.edit().putString("id",sessionId).putLong("when",now).commit();
                try{startForegroundService(resume);}
                catch(IllegalStateException | SecurityException deferred){
                    android.util.Log.i("Ortspunkt","Android deferred the background restart",deferred);
                }
            }
        }
        return false;
    }
    @Override public void onDestroy(){timer.removeCallbacks(check); store.close();super.onDestroy();}
}
