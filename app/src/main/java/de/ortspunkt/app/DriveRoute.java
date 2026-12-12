package de.ortspunkt.app;

import android.location.Location;
import org.json.*;
import java.util.Arrays;

final class DriveRoute {
    final String encoded;
    final double[] lat, lon, cumulative;

    DriveRoute(String encoded) {
        if (encoded == null || encoded.isEmpty() || encoded.length() > 90000) throw new IllegalArgumentException("geometry");
        this.encoded = encoded;
        double[] ys = new double[encoded.length()/2], xs = new double[ys.length];
        int n=0, y=0, x=0;
        int[] cursor={0};
        while(cursor[0]<encoded.length()) {
            y=Math.addExact(y,delta(encoded,cursor)); x=Math.addExact(x,delta(encoded,cursor));
            if (Math.abs((long)y)>9000000 || Math.abs((long)x)>18000000) throw new IllegalArgumentException("coordinates");
            if (n>0 && ys[n-1]==y/1e5 && xs[n-1]==x/1e5) continue;
            ys[n]=y/1e5; xs[n]=x/1e5; n++;
        }
        if(n<2) throw new IllegalArgumentException("empty route");
        lat=Arrays.copyOf(ys,n); lon=Arrays.copyOf(xs,n); cumulative=new double[n];
        float[] segment=new float[1];
        for(int i=1;i<n;i++) {
            Location.distanceBetween(lat[i-1],lon[i-1],lat[i],lon[i],segment);
            cumulative[i]=cumulative[i-1]+segment[0];
        }
        if(length()<1) throw new IllegalArgumentException("short route");
    }
    private static int delta(String s,int[] pos) {
        int value=0;
        for(int shift=0;shift<=25 && pos[0]<s.length();shift+=5) {
            int b=s.charAt(pos[0]++)-63;
            if(b<0 || b>63) break;
            value|=(b&31)<<shift;
            if(b<32) return ((value&1)==0)?value>>>1:~(value>>>1);
        }
        throw new IllegalArgumentException("broken polyline");
    }
    // Sample a great-circle arc. A fixed perpendicular handles exactly antipodal endpoints.
    static DriveRoute flight(Place a,Place b) {
        double phi=Math.toRadians(a.lat), lambda=Math.toRadians(a.lon);
        double p2=Math.toRadians(b.lat), l2=Math.toRadians(b.lon);
        double[] u={Math.cos(phi)*Math.cos(lambda),Math.cos(phi)*Math.sin(lambda),Math.sin(phi)};
        double[] v={Math.cos(p2)*Math.cos(l2),Math.cos(p2)*Math.sin(l2),Math.sin(p2)};
        double dot=Math.max(-1,Math.min(1,u[0]*v[0]+u[1]*v[1]+u[2]*v[2]));
        double theta=Math.acos(dot);
        if(theta<1e-6) return direct(a,b);
        double[] tangent={v[0]-dot*u[0],v[1]-dot*u[1],v[2]-dot*u[2]};
        double norm=Math.sqrt(tangent[0]*tangent[0]+tangent[1]*tangent[1]+tangent[2]*tangent[2]);
        if(norm<1e-10){tangent=new double[]{-Math.sin(lambda),Math.cos(lambda),0}; norm=1;}
        int steps=Math.max(2,(int)Math.ceil(theta/Math.toRadians(0.25)));
        StringBuilder geometry=new StringBuilder(); int prevLat=0,prevLon=0;
        for(int i=0;i<=steps;i++){
            double t=theta*i/steps, s=Math.sin(t)/norm, c=Math.cos(t);
            double x=c*u[0]+s*tangent[0], y=c*u[1]+s*tangent[1], z=c*u[2]+s*tangent[2];
            int lat=(int)Math.round(1e5*(i==steps?b.lat:Math.toDegrees(Math.atan2(z,Math.hypot(x,y)))));
            int lon=(int)Math.round(1e5*(i==steps?b.lon:Math.toDegrees(Math.atan2(y,x))));
            encode(geometry,lat-prevLat); encode(geometry,lon-prevLon); prevLat=lat; prevLon=lon;
        }
        return new DriveRoute(geometry.toString());
    }
    double altitude(double meters,int cruise) {
        return Math.max(0,Math.min(cruise,Math.min(meters*0.08,(length()-meters)*0.055)));
    }
    static DriveRoute direct(Place a, Place b) {
        int lat1=(int)Math.round(a.lat*1e5), lon1=(int)Math.round(a.lon*1e5);
        StringBuilder s=new StringBuilder();
        encode(s,lat1); encode(s,lon1);
        encode(s,(int)Math.round(b.lat*1e5)-lat1); encode(s,(int)Math.round(b.lon*1e5)-lon1);
        return new DriveRoute(s.toString());
    }
    private static void encode(StringBuilder s,int delta) {
        int value=delta<0?~(delta<<1):delta<<1;
        while(value>=32){s.append((char)((value&31)+95)); value>>>=5;}
        s.append((char)(value+63));
    }
    double length() { return cumulative[cumulative.length-1]; }

    void position(double meters, Location fix) {
        int at=Arrays.binarySearch(cumulative,meters);
        int next=Math.min(lat.length-1,Math.max(1,at<0?-at-1:at+1));
        int prev=next-1;
        double t=Math.min(1,Math.max(0,(meters-cumulative[prev])/(cumulative[next]-cumulative[prev])));
        double dx=((lon[next]-lon[prev]+540)%360)-180;
        fix.setLatitude(lat[prev]+(lat[next]-lat[prev])*t);
        fix.setLongitude(((lon[prev]+dx*t+540)%360)-180);
        float[] bearing=new float[2];
        Location.distanceBetween(lat[prev],lon[prev],lat[next],lon[next],bearing);
        fix.setBearing((bearing[1]+360)%360);
    }
    String mapPoints() {
        JSONArray points=new JSONArray();
        try {
            for(int i=0;i<lat.length;i++) points.put(new JSONArray().put(lat[i]).put(lon[i]));
        } catch(JSONException e) { throw new IllegalStateException(e); }
        return points.toString();
    }
}