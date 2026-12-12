package de.ortspunkt.app;

import android.content.Intent;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Locale;

final class Place {
    final String name;
    final double lat, lon;

    Place(String name, double lat, double lon) {
        if (!Double.isFinite(lat) || Math.abs(lat) > 90 || !Double.isFinite(lon) || Math.abs(lon) > 180) {
            throw new IllegalArgumentException("Ungültiger Kartenpunkt");
        }
        this.name = name;
        this.lat = lat;
        this.lon = lon;
    }

    Place(JSONObject json) throws JSONException {
        this(json.getString("name"), json.getDouble("lat"), json.getDouble("lon"));
    }

    JSONObject json() {
        try {
            return new JSONObject().put("name", name).put("lat", lat).put("lon", lon);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    Intent putInto(Intent intent) {
        return intent.putExtra("lat", lat).putExtra("lon", lon).putExtra("name", name);
    }

    String coordinates() { return String.format(Locale.getDefault(), "%.5f° · %.5f°", lat, lon); }

    boolean samePoint(Place other) {
        return Math.abs(lat - other.lat) < 0.000001 && Math.abs(lon - other.lon) < 0.000001;
    }
}