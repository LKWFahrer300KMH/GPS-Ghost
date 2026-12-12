package de.ortspunkt.app;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public final class ToursActivity extends Activity {
    private SharedPreferences prefs;
    private SessionStore store;
    private LinearLayout list;
    private JSONArray custom;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);prefs=getSharedPreferences("places",MODE_PRIVATE);store=new SessionStore(this);
        try{custom=new JSONArray(prefs.getString("customTours","[]"));}catch(JSONException e){custom=new JSONArray();}
        ScrollView scroll=new ScrollView(this);list=column();scroll.addView(list);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35)scroll.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets edges=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            scroll.setPadding(edges.left,edges.top,edges.right,edges.bottom);return i;
        });
        draw();
    }
    private int dp(int px){return Math.round(px*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),dp(10),dp(18),dp(12));return box;}
    private void label(LinearLayout box,String text,int size){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(0xff243d32);
        v.setPadding(0,dp(9),0,dp(7));box.addView(v);
    }
    private Button button(LinearLayout box,String text,Runnable action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(text);box.addView(b);b.setOnClickListener(v->action.run());return b;
    }
    private void draw(){
        list.removeAllViews();button(list,getString(R.string.back),this::finish);label(list,getString(R.string.tours),26);
        if(custom.length()==0)label(list,getString(R.string.empty_sets),16);
        for(int i=0;i<custom.length();i++){
            final int index=i;
            try{
                JSONObject o=custom.getJSONObject(i);
                LinearLayout row=new LinearLayout(this);list.addView(row);
                String title=o.getString("name"), key=o.getString("id");
                List<Place> stops=places(o.getJSONArray("stops"));
                Button select=button(row,title+" · "+stops.size(),()->configure(key,title,stops));
                select.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
                button(row,getString(R.string.edit),()->edit(index));
            }catch(JSONException ignored){}
        }
        button(list,getString(R.string.new_set),()->edit(-1));
    }
    private static List<Place> places(JSONArray rows)throws JSONException{
        ArrayList<Place> out=new ArrayList<>();for(int i=0;i<rows.length();i++)out.add(new Place(rows.getJSONObject(i)));return out;
    }
    private Switch option(LinearLayout box,int title,boolean value){
        Switch sw=new Switch(this);sw.setText(title);sw.setMinHeight(dp(48));sw.setChecked(value);box.addView(sw);return sw;
    }
    private void configure(String key,String title,List<Place> stops){
        LinearLayout box=column();
        label(box,getString(R.string.members,stops.size()),16);
        Switch shuffle=option(box,R.string.shuffle,prefs.getBoolean(key+".shuffle",true));
        Switch repeat=option(box,R.string.repeat_tour,prefs.getBoolean(key+".repeat",true));
        Switch flight=option(box,R.string.flight_mode,prefs.getBoolean(key+".flight",true));
        new AlertDialog.Builder(this).setTitle(title).setView(box).setNegativeButton(R.string.cancel,null)
            .setPositiveButton(R.string.preview_tour,(d,w)->{
                boolean fly=flight.isChecked();
                prefs.edit().putBoolean(key+".shuffle",shuffle.isChecked()).putBoolean(key+".repeat",repeat.isChecked()).putBoolean(key+".flight",fly).apply();
                TourPlan plan=new TourPlan(key,title,stops,shuffle.isChecked(),repeat.isChecked(),fly,new Random().nextLong());
                SessionStore.State previous=store.bookmark(plan.checkpointKey());
                if(previous==null || (!plan.loop && previous.leg>=stops.size()-1L)){select(plan,null);return;}
                new AlertDialog.Builder(this).setTitle(title).setMessage(getString(R.string.resume_note,previous.visited,stops.size()))
                    .setPositiveButton(R.string.continue_trip,(dlg,btn)->{
                        TourPlan resume=new TourPlan(key,title,stops,plan.shuffle,plan.loop,plan.flight,previous.seed);
                        select(resume,previous);
                    }).setNeutralButton(R.string.new_trip,(dlg,btn)->select(plan,null)).setNegativeButton(R.string.cancel,null).show();
            }).show();
    }
    private void select(TourPlan plan,SessionStore.State checkpoint){
        Intent data=new Intent().putExtra("tour",plan.encode());
        if(checkpoint!=null)data.putExtra("leg",checkpoint.leg).putExtra("meters",checkpoint.meters).putExtra("visited",checkpoint.visited);
        setResult(RESULT_OK,data);finish();
    }
    private void edit(int index){
        try{
            JSONObject original=index<0?null:custom.getJSONObject(index);
            List<Place> existing=original==null?new ArrayList<>():places(original.getJSONArray("stops"));
            List<Place> choices=new ArrayList<>(existing);
            for(Place p:places(new JSONArray(prefs.getString("favorites","[]")))){
                boolean duplicate=false;for(Place member:choices)if(tooClose(p,member)){duplicate=true;break;}
                if(!duplicate)choices.add(p);
            }
            if(choices.size()<2){Toast.makeText(this,R.string.need_favs,Toast.LENGTH_LONG).show();return;}
            EditText input=new EditText(this);input.setHint(R.string.set_name);input.setSingleLine(true);input.setMaxLines(1);
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(64)});
            if(original!=null)input.setText(original.getString("name"));
            LinearLayout form=column();form.setFocusableInTouchMode(true);form.addView(input);
            label(form,getString(R.string.pick_members),14);
            TextView error=new TextView(this);error.setText(R.string.set_error);error.setTextColor(0xff982b28);
            error.setVisibility(View.GONE);form.addView(error);
            List<CheckBox> boxes=new ArrayList<>();
            for(int i=0;i<choices.size();i++){
                CheckBox member=new CheckBox(this);member.setMinHeight(dp(48));member.setText(choices.get(i).name);
                member.setChecked(i<existing.size());form.addView(member);boxes.add(member);
            }
            ScrollView scroll=new ScrollView(this);scroll.addView(form);
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(index<0?R.string.new_set:R.string.edit_set)
                .setView(scroll)
                .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.save,null);
            if(original!=null)dialog.setNeutralButton(R.string.delete_set,(d,w)->new AlertDialog.Builder(this)
                .setMessage(getString(R.string.delete_note,original.optString("name"))).setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.delete_set,(dlg,btn)->{custom.remove(index);save();}).show());
            AlertDialog visible=dialog.show();
            visible.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                String title=input.getText().toString().trim();JSONArray selected=new JSONArray();
                for(int i=0;i<boxes.size();i++)if(boxes.get(i).isChecked())selected.put(choices.get(i).json());
                if(title.isEmpty()||selected.length()<2||selected.length()>64){error.setVisibility(View.VISIBLE);scroll.smoothScrollTo(0,0);return;}
                try{
                    String id=original!=null && selected.toString().equals(original.getJSONArray("stops").toString())?original.getString("id"):UUID.randomUUID().toString();
                    JSONObject obj=new JSONObject().put("id",id).put("name",title).put("stops",selected);
                    if(index<0)custom.put(obj);else custom.put(index,obj);
                    save();visible.dismiss();
                }catch(JSONException e){throw new IllegalStateException(e);}
            });
        }catch(JSONException e){Toast.makeText(this,R.string.set_error,Toast.LENGTH_SHORT).show();}
    }
    static boolean tooClose(Place a,Place b){
        float[] distance=new float[1];
        android.location.Location.distanceBetween(a.lat,a.lon,b.lat,b.lon,distance);
        return distance[0]<3;
    }
    private void save(){prefs.edit().putString("customTours",custom.toString()).apply();draw();}
    @Override public void onDestroy(){store.close();super.onDestroy();}
}
