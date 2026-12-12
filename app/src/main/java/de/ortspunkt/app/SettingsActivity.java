package de.ortspunkt.app;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;

public final class SettingsActivity extends Activity {
    private static final int EXPORT=10, IMPORT=11;
    private final java.util.concurrent.ExecutorService transfers=java.util.concurrent.Executors.newSingleThreadExecutor();
    private SessionStore store;
    private Button manualHeight;
    private final SharedPreferences.OnSharedPreferenceChangeListener changes=(p,key)->{
        store.publishOptions(p);
        if(manualHeight!=null)manualHeight.setEnabled(!p.getBoolean("terrain",false));
    };
    private LinearLayout body;
    private SharedPreferences prefs;
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs=getSharedPreferences("options", MODE_PRIVATE);
        store=new SessionStore(this);store.publishOptions(prefs);prefs.registerOnSharedPreferenceChangeListener(changes);
        ScrollView scroll=new ScrollView(this);
        body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(12),dp(20),dp(24)); scroll.addView(body); setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35) scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets edges=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            scroll.setPadding(edges.left,edges.top,edges.right,edges.bottom); return insets;
        });
        Button back=button(R.string.back); back.setOnClickListener(v->finish());
        label(R.string.settings,28); label(R.string.settings_help,14);
        toggle("guard",false,R.string.kill,R.string.kill_desc);
        toggle("awake",true,R.string.wake,R.string.wake_desc);
        label(R.string.speed,19);
        selector("speed",new int[]{5,15,35,50,80,100,130},35,R.string.next_speed,R.string.speed);
        label(R.string.base_altitude,19);
        toggle("terrain",false,R.string.auto_terrain,R.string.terrain_help);
        Button height=manualHeight=button(R.string.manual_height);
        height.setContentDescription(getString(R.string.manual_height));height.setEnabled(!prefs.getBoolean("terrain",false));
        height.setText(getString(R.string.altitude,prefs.getInt("baseAltitude",0)));
        height.setOnClickListener(v->editBaseAltitude(height));
        label(R.string.flight_speed,19);
        selector("airSpeed",new int[]{250,500,700,850,950},850,R.string.next_speed,R.string.flight_speed);
        label(R.string.flight_height,19);
        selector("altitude",new int[]{1000,3000,6000,10000,12000},10000,R.string.altitude,R.string.flight_height);
        label(R.string.flight_note,14);
        buildMonitorSettings();
    }
    @Override protected void onDestroy(){prefs.unregisterOnSharedPreferenceChangeListener(changes);transfers.shutdown();store.close();super.onDestroy();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK || data==null || data.getData()==null || (request!=IMPORT && request!=EXPORT))return;
        Uri file=data.getData();
        if(request==EXPORT)transfer(request,file);
        else new android.app.AlertDialog.Builder(this).setTitle(R.string.import_data).setMessage(R.string.import_note)
                .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.import_data,(d,w)->transfer(request,file)).show();
    }
    private void transfer(int request,Uri file){
        transfers.execute(()->{
            try{
                if(request==EXPORT)Transfer.exportFile(getApplicationContext(),file);
                else Transfer.importFile(getApplicationContext(),file);
                runOnUiThread(()->{
                    if(isDestroyed() || isFinishing())return;
                    Toast.makeText(this,request==EXPORT?R.string.export_done:R.string.import_done,Toast.LENGTH_LONG).show();
                    if(request==IMPORT)recreate();
                });
            }catch(java.io.IOException | org.json.JSONException | RuntimeException e){
                runOnUiThread(()->Toast.makeText(getApplicationContext(),R.string.transfer_error,Toast.LENGTH_LONG).show());
            }
        });
    }
    private void editBaseAltitude(Button height){
        EditText input=new EditText(this);
        input.setSingleLine(true);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        input.setText(String.valueOf(prefs.getInt("baseAltitude",0)));input.selectAll();
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle(R.string.base_altitude)
                .setMessage(R.string.altitude_range).setView(input).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,null).show();
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                int meters=Integer.parseInt(input.getText().toString().trim());
                if(meters < -500 || meters > 9000){input.setError(getString(R.string.altitude_range));return;}
                prefs.edit().putInt("baseAltitude",meters).apply();height.setText(getString(R.string.altitude,meters));dialog.dismiss();
            }catch(NumberFormatException ex){input.setError(getString(R.string.altitude_range));}
        });
    }
    private void selector(String key,int[] values,int defaultValue,int format,int title){
        int[] speeds=values;
        String[] entries=new String[speeds.length];
        int index=0;
        for(int i=0;i<speeds.length;i++){entries[i]=getString(format,speeds[i]); if(speeds[i]==prefs.getInt(key,defaultValue))index=i;}
        Spinner speed=new Spinner(this); speed.setContentDescription(getString(title));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,entries);
        speed.setAdapter(adapter); body.addView(speed,-1,dp(48)); speed.setSelection(index);
        speed.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int i,long id){prefs.edit().putInt(key,speeds[i]).apply();}
            public void onNothingSelected(AdapterView<?> p){}
        });
    }
    private void buildMonitorSettings(){
        label(R.string.transfer_data,19);label(R.string.export_note,14);
        button(R.string.export_data).setOnClickListener(v->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"GPS-Ghost.json"),EXPORT));
        button(R.string.import_data).setOnClickListener(v->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),IMPORT));
        label(R.string.monitor,19); label(R.string.monitor_desc,15);
        button(R.string.location_settings).setOnClickListener(v->startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        label(R.string.sources,19); label(R.string.sources_text,15);
        button(R.string.fix_map).setOnClickListener(v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.openstreetmap.org/fixthemap")));}
            catch(ActivityNotFoundException e){Toast.makeText(this,R.string.open_error,Toast.LENGTH_SHORT).show();}
        });
    }
    private void label(int text,int size){
        TextView t=new TextView(this); t.setText(text); t.setTextSize(size); t.setTextColor(0xff263e34);
        t.setPadding(0,dp(size>16?15:4),0,dp(5)); body.addView(t);
    }
    private Button button(int title){
        Button b=new Button(this,null,android.R.attr.borderlessButtonStyle); b.setText(title); b.setAllCaps(false);
        b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL); body.addView(b); return b;
    }
    private void toggle(String key,boolean fallback,int title,int note){
        Switch sw=new Switch(this); sw.setText(title); sw.setMinHeight(dp(52)); sw.setChecked(prefs.getBoolean(key,fallback));
        body.addView(sw); label(note,14); sw.setOnCheckedChangeListener((b,on)->prefs.edit().putBoolean(key,on).apply());
    }
}
