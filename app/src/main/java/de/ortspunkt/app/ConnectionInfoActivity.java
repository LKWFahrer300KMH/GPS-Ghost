package de.ortspunkt.app;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.LinkedHashMap;

public final class ConnectionInfoActivity extends Activity {
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final LinkedHashMap<Integer,TextView> values=new LinkedHashMap<>();
    private SessionStore store;
    private LinearLayout body;
    private Button retry,location,hold,stop;
    private TextView durationTitle;
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);store=new SessionStore(this);
        ScrollView scroll=new ScrollView(this);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(10),dp(20),dp(24));scroll.addView(body);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35)scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets edges=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            scroll.setPadding(edges.left,edges.top,edges.right,edges.bottom);return insets;
        });
        button(R.string.back).setOnClickListener(v->finish());
        TextView title=text(28);title.setText(R.string.connection_info);
        for(int key:new int[]{R.string.stat_state,R.string.stat_streak,R.string.stat_age,R.string.interruptions,
                R.string.stat_position,R.string.stat_height,R.string.stat_ground,R.string.stat_providers,R.string.stat_network}){
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0,dp(9),0,dp(7));body.addView(row);
            TextView label=new TextView(this);label.setText(key);label.setTextSize(13);label.setTextColor(0xff486458);row.addView(label);
            if(key==R.string.stat_streak)durationTitle=label;
            TextView value=new TextView(this);value.setTextSize(18);value.setTextColor(0xff152e25);row.addView(value);values.put(key,value);
        }
        hold=button(R.string.hold_here);hold.setOnClickListener(v->{
            SessionStore.State s=store.read();
            if(s.open() && s.last>0)store.queueMotion(s.id,new Place(getString(R.string.current_point),s.lat,s.lon).putInto(new Intent()));
        });
        retry=button(R.string.reconnect);retry.setOnClickListener(v->MockService.ensureRunning(this,store.read(),true));
        location=button(R.string.location_settings);location.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        stop=button(R.string.stop_session);stop.setOnClickListener(v->{
            SessionStore.State s=store.read();
            if(!s.open())return;
            Runnable end=()->{startService(new Intent(this,MockService.class).setAction(MockService.STOP).putExtra("session",s.id));finish();};
            if(s.guard && (s.phase.equals("held") || s.late()))
                new android.app.AlertDialog.Builder(this).setMessage(R.string.release_warning).setNegativeButton(R.string.cancel,null)
                        .setPositiveButton(R.string.release,(d,w)->end.run()).show();
            else end.run();
        });
        TextView note=text(14);note.setText(R.string.monitor_desc);
    }
    private TextView text(int size){TextView t=new TextView(this);t.setTextSize(size);t.setTextColor(0xff253f33);body.addView(t);return t;}
    private Button button(int title){
        Button b=new Button(this,null,android.R.attr.borderlessButtonStyle);b.setText(title);b.setAllCaps(false);
        b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);body.addView(b);return b;
    }
    private void value(int key,String value){
        TextView field=values.get(key);
        ((View)field.getParent()).setVisibility(value==null?View.GONE:View.VISIBLE);
        if(value!=null && !value.contentEquals(field.getText()))field.setText(value);
    }
    private String phase(SessionStore.State s){
        if(!s.open())return getString(s.id.isEmpty()?R.string.stat_none:R.string.stat_ended);
        if(s.phase.equals("held") || s.phase.equals("retry")){
            int reason;
            switch(s.reason){
                case "play":reason=R.string.play_failed;break;
                case "gap":reason=R.string.reason_gap;break;
                case "restart":reason=R.string.reason_restart;break;
                case "location_off":reason=R.string.reason_location;break;
                default:reason=R.string.reason_provider;
            }
            return getString(s.guard?R.string.held:R.string.retry)+" · "+getString(reason);
        }
        if(s.late())return getString(R.string.stale);
        if(s.last==0)return getString(R.string.awaiting);
        if(s.arrived)return getString(R.string.arrived);
        if(s.flight)return getString(R.string.flight_now,s.meters/1000,s.altitude);
        return s.driving?getString(R.string.driving,s.meters/1000):getString(R.string.fixed);
    }
    private final Runnable update=new Runnable(){
        public void run(){
            SessionStore.State s=store.read();
            if(hasWindowFocus())MockService.ensureRunning(ConnectionInfoActivity.this,s,false);
            boolean fresh=s.open() && s.phase.equals("live") && !s.late();
            boolean has=s.last>0;
            value(R.string.stat_state,phase(s));
            durationTitle.setText(fresh?R.string.stat_streak:R.string.stat_last_streak);
            value(R.string.stat_streak,has?s.duration():null);
            long age=s.open()?SystemClock.elapsedRealtime()-s.last:System.currentTimeMillis()-s.wall;
            value(R.string.stat_age,has && age>=0?getString(R.string.stat_age_value,age/1000):null);
            value(R.string.interruptions,s.id.isEmpty()?null:String.valueOf(s.gaps));
            value(R.string.stat_position,has?new Place("",s.lat,s.lon).coordinates():null);
            value(R.string.stat_height,has?getString(R.string.altitude,(int)Math.round(s.altitude)):null);
            value(R.string.stat_ground,has && s.terrain?getString(R.string.altitude,(int)Math.round(s.ground)):null);
            value(R.string.stat_providers,has?getString(s.play?R.string.with_play:R.string.system_only):null);
            ConnectivityManager cm=getSystemService(ConnectivityManager.class);
            NetworkCapabilities net=cm.getNetworkCapabilities(cm.getActiveNetwork());
            value(R.string.stat_network,getString(net!=null && net.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?R.string.data_on:R.string.data_off));
            boolean fault=s.open() && (s.late() || s.phase.equals("held") || s.phase.equals("retry"));
            retry.setVisibility(fault?View.VISIBLE:View.GONE);location.setVisibility(fault?View.VISIBLE:View.GONE);
            stop.setVisibility(s.open()?View.VISIBLE:View.GONE);
            hold.setVisibility(s.open() && has && s.driving?View.VISIBLE:View.GONE);
            timer.postDelayed(this,1000);
        }
    };
    @Override protected void onStart(){super.onStart();update.run();}
    @Override protected void onStop(){timer.removeCallbacks(update);super.onStop();}
    @Override protected void onDestroy(){store.close();super.onDestroy();}
}
