package de.ortspunkt.app;

import android.app.*;
import android.content.*;
import android.location.*;
import android.location.provider.ProviderProperties;
import android.os.*;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.List;

public final class MockService extends Service {
    static final String STOP = "de.ortspunkt.app.STOP";
    private static final String CHANNEL = "simulation";
    private static final int NOTICE = 1;
    private static final long INTERVAL = 2000;
    // Both visible screens run in the UI process. A package update can stop the
    // publisher just before the UI opens, while its last fix still looks fresh.
    private static String checkedSession="";
    private static long nextRecovery;
    static void ensureRunning(Activity activity,SessionStore.State saved,boolean manual){
        if(!saved.open())return;
        long now=SystemClock.elapsedRealtime();
        boolean failed=saved.late() || saved.phase.equals("held") || saved.phase.equals("retry") || saved.phase.equals("starting");
        if(!manual && saved.id.equals(checkedSession) && (!failed || now<nextRecovery))return;
        SharedPreferences prefs=activity.getSharedPreferences("places",MODE_PRIVATE);
        if(!saved.id.equals(prefs.getString("restartId","")))return;
        if(Build.VERSION.SDK_INT>=28 && !activity.getSystemService(LocationManager.class).isLocationEnabled())return;
        if(MockOutputs.hasPlay(activity) && activity.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                !=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        checkedSession=saved.id;
        nextRecovery=now+15000;
        try{
            Intent command=Intent.parseUri(prefs.getString("restartCommand",""),Intent.URI_INTENT_SCHEME);
            if(saved.id.equals(command.getStringExtra("session")))
                activity.startForegroundService(command.setClass(activity,MockService.class));
        }catch(java.net.URISyntaxException | RuntimeException e){
            android.util.Log.w("Ortspunkt","Session recovery",e);
            if(manual)android.widget.Toast.makeText(activity,R.string.start_failed,android.widget.Toast.LENGTH_LONG).show();
        }
    }
    private HandlerThread serviceThread;
    private Handler timer;
    private MockOutputs outputs;
    private TourPlan tour;
    private long geometryLeg=-1;
    private int latestStart;
    private String lastNoticeLabel="";
    private final List<String> providers = new ArrayList<>();
    private SessionStore store;
    private SessionStore.State state;
    private LocationManager manager;
    private PowerManager.WakeLock wake;
    private DriveRoute route;
    private float speed;
    private int cruiseAltitude, baseAltitude;
    private boolean keepAwake, useTerrain;
    private Terrain terrain;
    private Intent restart;
    private Place fixed;
    private volatile boolean attached;

    private boolean guardBound;
    private final ServiceConnection guardConnection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName name,IBinder binder){}
        @Override public void onServiceDisconnected(ComponentName name){}
    };

    @Override public void onCreate() {
        super.onCreate();
        serviceThread=new HandlerThread("Ortspunkt-publisher");serviceThread.start();timer=new Handler(serviceThread.getLooper());
        outputs=new MockOutputs(this);
        store = new SessionStore(this);
        state = store.read();
        manager = getSystemService(LocationManager.class);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,getString(R.string.simulation),NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("interruptions",getString(R.string.interruptions),NotificationManager.IMPORTANCE_HIGH));
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        boolean stop=intent==null || STOP.equals(intent.getAction());
        if(!stop && !attached){
            try{
                foreground(new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_pin)
                        .setContentTitle(getString(R.string.simulation)).setOngoing(true).build());
            }catch(SecurityException | IllegalStateException deferred){
                android.util.Log.i("Ortspunkt","Foreground start deferred until permitted",deferred);
                stopSelfResult(startId);
                return START_NOT_STICKY;
            }
        }
        timer.post(()->{latestStart=startId;handle(intent,startId);});
        return stop?START_NOT_STICKY:START_REDELIVER_INTENT;
    }
    private void foreground(Notification notice){
        if(Build.VERSION.SDK_INT>=29){
            int type=Build.VERSION.SDK_INT>=34?android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE:0;
            if(MockOutputs.hasPlay(this) && locationOn() &&
                checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED)
                type|=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            startForeground(NOTICE,notice,type);
        }else startForeground(NOTICE,notice);
    }
    private int handle(Intent intent,int startId) {
        if(intent==null || STOP.equals(intent.getAction())) {
            String requested=intent==null?null:intent.getStringExtra("session");
            if(requested==null || requested.equals(state.id))endSession();
            else if(!attached)stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        String id=intent.getStringExtra("session");
        boolean restore=id!=null && id.equals(state.id);
        if(id==null || (restore && !state.open()) || (state.open() && !restore)) {
            if(!attached) stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        if(attached) return START_REDELIVER_INTENT;
        providers.clear();tour=null;route=null;geometryLeg=-1;
        if(!restore) {
            state=new SessionStore.State(); state.id=id; state.phase="starting";
            state.lat=intent.getDoubleExtra("lat",0); state.lon=intent.getDoubleExtra("lon",0);
            state.label=intent.getStringExtra("name");
            state.guard=intent.getBooleanExtra("guard",false);
            state.driving=intent.hasExtra("route"); state.flight=intent.getBooleanExtra("flight",false);
            state.repeat=intent.getBooleanExtra("repeat",false);
        }
        attached=true;
        getSystemService(NotificationManager.class).notify(NOTICE,notice(false));
        try {
            restart=new Intent(intent);
            Intent latest=store.motion(id,"");
            setPlan(latest!=null?latest:intent,restore);
            Place legacy=store.target(id);
            if(legacy!=null)setPlan(legacy.putInto(new Intent()),false);
            keepAwake=intent.getBooleanExtra("awake",true);
            baseAltitude=intent.getIntExtra("baseAltitude",0);
            cruiseAltitude=intent.getIntExtra("altitude",10000);
            speed=intent.getIntExtra("speed",35)/3.6f;
            if(!restore)store.save(state);
            refreshSettings();
            if(restore) interrupt("restart");
            tick.run();
        } catch(RuntimeException e) {
            android.util.Log.w("Ortspunkt","Start",e);
            interrupt("provider");
            timer.postDelayed(tick,INTERVAL);
        }
        return START_REDELIVER_INTENT;
    }

    private void setPlan(Intent plan,boolean restore){
        String revision=plan.getStringExtra("revision");
        if(revision==null)revision="";
        boolean same=restore && revision.equals(state.revision);
        TourPlan newTour=plan.hasExtra("tour")?TourPlan.decode(plan.getStringExtra("tour")):null;
        long leg=same?state.leg:plan.getLongExtra("firstLeg",0);
        DriveRoute newRoute=newTour!=null?newTour.segment(leg):
                plan.hasExtra("route")?new DriveRoute(plan.getStringExtra("route")):null;
        Place destination=new Place(plan.getStringExtra("name"),plan.getDoubleExtra("lat",0),plan.getDoubleExtra("lon",0));
        if(!same){
            state.leg=leg;state.meters=plan.getDoubleExtra("firstMeters",0);state.visited=plan.getIntExtra("firstVisited",0);
        }
        fixed=destination;route=newRoute;tour=newTour;geometryLeg=leg;
        state.revision=revision;state.driving=route!=null;state.flight=state.driving && plan.getBooleanExtra("flight",false);
        state.repeat=plan.getBooleanExtra("repeat",false);
        state.label=destination.name;state.tourKey=tour!=null?tour.checkpointKey():"";state.seed=tour!=null?tour.seed:0;
    }
    private void refreshSettings(){
        try(android.database.Cursor c=store.options()){
            if(c.moveToFirst()){
                boolean guard=c.getInt(0)!=0;
                if(guard!=state.guard){store.changeGuard(state.id,guard);state.guard=guard;}
                keepAwake=c.getInt(1)!=0;speed=c.getInt(state.flight?3:2)/3.6f;
                cruiseAltitude=c.getInt(4);baseAltitude=c.getInt(5);useTerrain=c.getInt(6)!=0;
            }
        }
        state.speedKmh=Math.round(speed*3.6f);
        if(route!=null && tour==null)state.repeat=store.loop(state.id,state.revision,state.repeat);
        if(state.guard && !guardBound)guardBound=bindService(new Intent(restart).setClass(this,GuardService.class),guardConnection,BIND_AUTO_CREATE);
        if(!state.guard && guardBound){unbindService(guardConnection);guardBound=false;}
        if(keepAwake)acquireWake();else releaseWake();
    }
    private void altitude(Location fix,double aboveGround){
        state.terrain=false;
        if(useTerrain)try{
            if(terrain==null)terrain=new Terrain(getAssets());
            state.ground=terrain.ground(fix.getLatitude(),fix.getLongitude());
            double msl=state.ground+aboveGround;
            fix.setAltitude(msl+terrain.separation(fix.getLatitude(),fix.getLongitude()));
            if(Build.VERSION.SDK_INT>=34)fix.setMslAltitudeMeters(msl);
            state.terrain=true;
            return;
        }catch(java.io.IOException e){android.util.Log.w("Ortspunkt","Terrain unavailable",e);}
        fix.setAltitude(baseAltitude+aboveGround);
        fix.setVerticalAccuracyMeters(5);
    }

    private void acquireWake() {
        if(!keepAwake || wake!=null) return;
        wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Ortspunkt:session");
        wake.acquire(); // Released on stop, a latched interruption, or process death.
    }
    private void releaseWake() { if(wake!=null && wake.isHeld()) wake.release(); wake=null; }

    @SuppressWarnings("deprecation")
    private void install(String provider) {
        manager.addTestProvider(provider,false,false,false,false,true,true,true,ProviderProperties.POWER_USAGE_LOW,ProviderProperties.ACCURACY_FINE);
        manager.setTestProviderEnabled(provider,true);
        providers.add(provider);
    }
    private void ensureProviders() {
        List<String> available=manager.getAllProviders();
        for(String p:MockOutputs.platformNames()){
            if(providers.contains(p)){
                if(!manager.isProviderEnabled(p))manager.setTestProviderEnabled(p,true);
            }else if(p.equals(LocationManager.GPS_PROVIDER)||available.contains(p))install(p);
        }
    }
    private boolean locationOn() {
        if(Build.VERSION.SDK_INT>=28) return manager.isLocationEnabled();
        return Settings.Secure.getInt(getContentResolver(),Settings.Secure.LOCATION_MODE,0)!=0;
    }

    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if(!state.open()) return;
            long started=SystemClock.uptimeMillis();
            long now=SystemClock.elapsedRealtime();
            try {
                Intent nextPlan=store.motion(state.id,state.revision);
                if(nextPlan!=null)setPlan(nextPlan,false);
                refreshSettings();
                String latched=state.guard?store.latch(state.id):null;
                if(latched!=null) {interrupt(latched); return;}
                if(state.late()) interrupt("gap");
                if(!locationOn()) { interrupt("location_off"); return; }
                double aboveGround=0;
                ensureProviders();
                boolean continuous=state.phase.equals("live");
                double distance=state.meters;
                Location fix=new Location(LocationManager.GPS_PROVIDER);
                long leg=state.leg;
                if(route!=null) {
                    if(tour!=null && geometryLeg!=leg){route=tour.segment(leg);geometryLeg=leg;}
                    boolean next=continuous && distance>=route.length() && (tour!=null?tour.hasNext(leg):state.repeat);
                    if(next){leg++;distance=0;if(tour!=null){route=tour.segment(leg);geometryLeg=leg;}}
                    float velocity=speed;
                    if(state.flight) {
                        double fraction=route.altitude(distance,cruiseAltitude)/cruiseAltitude;
                        velocity=(float)(speed*(0.30+0.70*fraction));
                    }
                    if(continuous && nextPlan==null) distance=Math.min(route.length(),distance+velocity*(now-state.last)/1000d);
                    boolean reverse=tour==null && (leg%2==1);
                    route.position(reverse?route.length()-distance:distance,fix);
                    if(reverse)fix.setBearing((fix.getBearing()+180)%360);
                    fix.setSpeed(distance>=route.length()?0:velocity);
                    if(state.flight)aboveGround=route.altitude(distance,cruiseAltitude);
                } else {
                    fix.setLatitude(fixed.lat); fix.setLongitude(fixed.lon); fix.setSpeed(0);
                }
                altitude(fix,aboveGround);
                if(!continuous && state.last>0)fix.setSpeed(0);
                fix.setAccuracy(5); fix.setTime(System.currentTimeMillis()); fix.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
                java.util.Iterator<String> active=providers.iterator();
                while(active.hasNext()){
                    String provider=active.next();
                    try{
                        if(!manager.isProviderEnabled(provider))throw new IllegalStateException("provider disabled");
                        fix.setProvider(provider);manager.setTestProviderLocation(provider,fix);
                    }catch(RuntimeException e){
                        active.remove();
                        throw e;
                    }
                }
                boolean play=outputs.publish(fix);
                if(state.guard && store.latch(state.id)!=null){interrupt("gap");return;}
                now=SystemClock.elapsedRealtime();
                if(continuous && now-state.last>SessionStore.GAP_MS){
                    interrupt("gap");if(state.guard)return;continuous=false;
                }
                boolean switched=state.leg!=leg;
                state.leg=leg;state.play=play;
                if(tour!=null){
                    state.label=tour.at(leg+1).name;
                    state.visited=(int)Math.min(tour.stops.size(),leg+(distance>=route.length()?2:1));
                }
                if(!continuous) state.since=now;
                state.last=now; state.wall=fix.getTime(); state.meters=distance;
                state.altitude=fix.getAltitude(); state.lat=fix.getLatitude(); state.lon=fix.getLongitude(); state.phase="live";
                state.arrived=route!=null && distance>=route.length() && !(tour!=null?tour.hasNext(leg):state.repeat);
                if(!store.saveConfirmed(state)){
                    state=store.read();interrupt(state.reason);return;
                }

                if(!continuous)getSystemService(NotificationManager.class).cancel(2);
                if(!continuous || switched || !state.label.equals(lastNoticeLabel)) getSystemService(NotificationManager.class).notify(NOTICE,notice(false));
            } catch(RuntimeException e) {
                android.util.Log.w("Ortspunkt","Update",e);
                boolean playFailure=e instanceof MockOutputs.PlayFailure;
                interrupt(playFailure?"play":"provider");
            } finally {
                if(state.open())timer.postAtTime(this,Math.max(SystemClock.uptimeMillis()+100,started+INTERVAL));
            }
        }
    };

    private void interrupt(String reason) {
        boolean alreadyInterrupted=state.phase.equals("held") || state.phase.equals("retry");
        if(!alreadyInterrupted)state.gaps++;
        boolean notify=!alreadyInterrupted || !reason.equals(state.reason);
        state.reason=reason;
        state.phase=state.guard?"held":"retry";
        if(state.guard){
            // Preserve test overrides while paused. Re-enable them for the next probe.
            for(String p:MockOutputs.platformNames()){
                try{manager.setTestProviderEnabled(p,false);}
                catch(IllegalArgumentException | SecurityException ignored){}
            }
        }
        store.save(state);
        if(notify){
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.notify(NOTICE,notice(false));
            if(state.guard)nm.notify(2,notice(true));
        }
    }

    private Notification notice(boolean alert) {
        lastNoticeLabel=state.label;
        boolean held=state.phase.equals("held");
        boolean retry=state.phase.equals("retry");
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),flags);
        Notification.Builder b=new Notification.Builder(this,alert?"interruptions":CHANNEL).setSmallIcon(R.drawable.ic_pin)
                .setContentIntent(open).setOngoing(!alert).setOnlyAlertOnce(!alert)
                .setContentTitle(getString(held?R.string.held:retry?R.string.retry:R.string.simulation))
                .setContentText(held?getString(R.string.guard_short):state.label);
        if(held) {
            PendingIntent settings=PendingIntent.getActivity(this,2,new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),flags);
            b.addAction(new Notification.Action.Builder(null,getString(R.string.location_settings),settings).build());
        } else {
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,MockService.class).setAction(STOP).putExtra("session",state.id),flags);
            b.addAction(new Notification.Action.Builder(null,getString(R.string.stop),stop).build());
        }
        return b.build();
    }
    private void endSession() {
        timer.removeCallbacks(tick);
        boolean wasOpen=state.open();
        state.phase="idle";store.save(state);
        if(wasOpen) {
            for(String p:MockOutputs.platformNames()) {
                try {manager.removeTestProvider(p);}
                catch(IllegalArgumentException | SecurityException ignored) { }
            }
        }
        try{outputs.release(wasOpen && state.play);}
        catch(RuntimeException e){android.util.Log.w("Ortspunkt","Play mock mode cleanup",e);}
        releaseWake(); attached=false;
        if(guardBound){unbindService(guardConnection);guardBound=false;}
        getSystemService(NotificationManager.class).cancel(2);
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelfResult(latestStart);
    }
    @Override public void onDestroy() {
        timer.post(()->{
        timer.removeCallbacks(tick);
        if(attached && state.open() && !state.phase.equals("held")) interrupt("restart");
        if(guardBound) unbindService(guardConnection);
        releaseWake(); store.close(); serviceThread.quitSafely();}); super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
