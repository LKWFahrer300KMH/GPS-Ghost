package de.ortspunkt.app;

import org.json.*;
import java.util.*;

final class TourPlan {
    final String key, title;
    final List<Place> stops;
    final boolean shuffle, loop, flight;
    final long seed;
    private long cachedRound=-1;
    private List<Place> ordered;

    TourPlan(String key,String title,List<Place> stops,boolean shuffle,boolean loop,boolean flight,long seed) {
        if(stops.size()<2 || stops.size()>400)throw new IllegalArgumentException("Invalid tour size");
        this.key=key;this.title=title;this.stops=Collections.unmodifiableList(new ArrayList<>(stops));
        this.shuffle=shuffle;this.loop=loop;this.flight=flight;this.seed=seed;
    }
    Place at(long number) {
        long round=number/stops.size();
        if(round!=cachedRound) {
            ordered=new ArrayList<>(stops);
            if(shuffle) {
                Collections.shuffle(ordered,new Random(seed));
                // Keep one shared boundary per tour so two successive rounds never repeat an endpoint.
                if(round>0)Collections.shuffle(ordered.subList(1,ordered.size()),new Random(seed+round*0x9E3779B97F4A7C15L));
            }
            cachedRound=round;
        }
        return ordered.get((int)(number%stops.size()));
    }
    boolean hasNext(long leg) {return loop || leg<stops.size()-2L;}
    DriveRoute segment(long leg) {return flight?DriveRoute.flight(at(leg),at(leg+1)):DriveRoute.direct(at(leg),at(leg+1));}
    String checkpointKey(){return key+(shuffle?":random":":ordered")+(flight?":flight":":line");}
    String encode() {
        JSONArray points=new JSONArray(); for(Place p:stops)points.put(p.json());
        try{return new JSONObject().put("key",key).put("title",title).put("stops",points).put("shuffle",shuffle)
                .put("loop",loop).put("flight",flight).put("seed",seed).toString();}
        catch(JSONException e){throw new IllegalArgumentException(e);}
    }
    static TourPlan decode(String data){
        try{
            JSONObject o=new JSONObject(data);JSONArray array=o.getJSONArray("stops");List<Place> stops=new ArrayList<>();
            for(int i=0;i<array.length();i++)stops.add(new Place(array.getJSONObject(i)));
            return new TourPlan(o.getString("key"),o.getString("title"),stops,o.getBoolean("shuffle"),o.getBoolean("loop"),o.getBoolean("flight"),o.getLong("seed"));
        }catch(JSONException e){throw new IllegalArgumentException(e);}
    }
}
