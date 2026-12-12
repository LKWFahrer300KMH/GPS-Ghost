package de.ortspunkt.app;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class RoadRouter {
    static final String USER_AGENT="GPSGhost/"+BuildConfig.VERSION_NAME+
            " ("+BuildConfig.APPLICATION_ID+"; https://github.com/LKWFahrer300KMH/GPS-Ghost)";
    // All route requests originate from the user's route button. No live location is read.
    private static long lastRequest;
    private static synchronized void rateLimit() throws IOException {
        long now=android.os.SystemClock.elapsedRealtime();
        if(lastRequest!=0 && now-lastRequest<1100) throw new IOException("rate");
        lastRequest=now;
    }
    static DriveRoute fetch(Place start, Place end) throws IOException, JSONException {
        rateLimit();
        URL url=new URL("https://routing.openstreetmap.de/routed-car/route/v1/driving/"
                +start.lon+","+start.lat+";"+end.lon+","+end.lat
                +"?overview=full&geometries=polyline&steps=false&radiuses=1000;1000");
        HttpURLConnection conn=(HttpURLConnection)url.openConnection();
        conn.setConnectTimeout(8000); conn.setReadTimeout(12000);
        conn.setRequestProperty("User-Agent",USER_AGENT);
        try {
            if(conn.getResponseCode()!=200) throw new IOException("routing unavailable");
            try(InputStream input=conn.getInputStream(); ByteArrayOutputStream body=new ByteArrayOutputStream()) {
                byte[] buf=new byte[8192];
                int n;
                while((n=input.read(buf))!=-1) {
                    if(body.size()+n>400000) throw new IOException("route too long");
                    body.write(buf,0,n);
                }
                JSONObject json=new JSONObject(body.toString(StandardCharsets.UTF_8.name()));
                if(!"Ok".equals(json.optString("code"))) throw new IOException("no route");
                return new DriveRoute(json.getJSONArray("routes").getJSONObject(0).getString("geometry"));
            }
        } finally {conn.disconnect();}
    }
}
