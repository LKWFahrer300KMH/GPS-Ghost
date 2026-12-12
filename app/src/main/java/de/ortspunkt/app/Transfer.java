package de.ortspunkt.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;

/** Portable, user-selected data only. Session commands and provider state stay on the device. */
final class Transfer {
    private static final int LIMIT = 2 * 1024 * 1024;
    private static final String[] FLAGS = {"guard", "awake", "terrain"};
    private static final String[] MODES = {".shuffle", ".repeat", ".flight"};

    static void exportFile(Context context, Uri uri) throws IOException, JSONException {
        SharedPreferences places = context.getSharedPreferences("places", Context.MODE_PRIVATE);
        SharedPreferences options = context.getSharedPreferences("options", Context.MODE_PRIVATE);
        JSONArray sets = new JSONArray(places.getString("customTours", "[]"));
        for (int i = 0; i < sets.length(); i++) {
            JSONObject set = sets.getJSONObject(i);
            for (String mode : MODES) {
                set.put(mode, places.getBoolean(set.getString("id") + mode, true));
            }
        }
        JSONObject settings = new JSONObject()
                .put("speed", options.getInt("speed", 35))
                .put("airSpeed", options.getInt("airSpeed", 850))
                .put("altitude", options.getInt("altitude", 10000))
                .put("baseAltitude", options.getInt("baseAltitude", 0))
                .put("pendulum", places.getBoolean("pendulum", false));
        for (String flag : FLAGS) settings.put(flag, options.getBoolean(flag, flag.equals("awake")));
        byte[] data = new JSONObject().put("format", "gps-ghost-1")
                .put("favorites", new JSONArray(places.getString("favorites", "[]")))
                .put("sets", sets).put("settings", settings).toString().getBytes(StandardCharsets.UTF_8);
        if (data.length > LIMIT) throw new IOException("Backup too large");
        try (OutputStream out = context.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("No output stream");
            out.write(data);
        }
    }

    private static JSONObject read(Context context, Uri uri) throws IOException, JSONException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("No input stream");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] block = new byte[8192];
            for (int n; (n = in.read(block)) != -1;) {
                if (buffer.size() + n > LIMIT) throw new IOException("Backup too large");
                buffer.write(block, 0, n);
            }
            JSONObject data = new JSONObject(buffer.toString("UTF-8"));
            if (!"gps-ghost-1".equals(data.getString("format"))) throw new JSONException("Format");
            return data;
        }
    }

    private static int choice(JSONObject data, String key, int... allowed) throws JSONException {
        int value = data.getInt(key);
        for (int option : allowed) if (value == option) return value;
        throw new JSONException(key);
    }

    static void importFile(Context context, Uri uri) throws IOException, JSONException {
        JSONObject data = read(context, uri);
        SharedPreferences places = context.getSharedPreferences("places", Context.MODE_PRIVATE);
        SharedPreferences.Editor saved = places.edit();
        JSONArray favorites = new JSONArray(places.getString("favorites", "[]"));
        JSONArray incoming = data.getJSONArray("favorites");
        if (incoming.length() > 4096) throw new JSONException("Too many favorites");
        ArrayList<Place> known = new ArrayList<>();
        for (int i = 0; i < favorites.length(); i++) known.add(new Place(favorites.getJSONObject(i)));
        for (int i = 0; i < incoming.length(); i++) {
            Place p = new Place(incoming.getJSONObject(i));
            if (known.stream().noneMatch(p::samePoint)) {
                known.add(p);
                favorites.put(p.json());
            }
        }
        JSONArray sets = new JSONArray(places.getString("customTours", "[]"));
        HashSet<String> ids = new HashSet<>();
        for (int i = 0; i < sets.length(); i++) ids.add(sets.getJSONObject(i).getString("id"));
        JSONArray additions = data.getJSONArray("sets");
        for (int i = 0; i < additions.length(); i++) {
            JSONObject set = additions.getJSONObject(i);
            String id = UUID.fromString(set.getString("id")).toString();
            if (!ids.add(id)) continue;
            JSONArray stops = set.getJSONArray("stops");
            if (stops.length() < 2 || stops.length() > 64) throw new JSONException("Route size");
            JSONArray clean = new JSONArray();
            ArrayList<Place> members = new ArrayList<>();
            for (int j = 0; j < stops.length(); j++) {
                Place point = new Place(stops.getJSONObject(j));
                for (Place other : members) {
                    if (ToursActivity.tooClose(point, other)) throw new JSONException("Duplicate stop");
                }
                members.add(point);
                clean.put(point.json());
            }
            sets.put(new JSONObject().put("id", id).put("name", set.getString("name")).put("stops", clean));
            for (String mode : MODES) saved.putBoolean(id + mode, set.getBoolean(mode));
        }
        JSONObject settings = data.getJSONObject("settings");
        int base = settings.getInt("baseAltitude");
        if (base < -500 || base > 9000) throw new JSONException("Height");
        SharedPreferences.Editor options = context.getSharedPreferences("options", Context.MODE_PRIVATE).edit()
                .putInt("speed", choice(settings, "speed", 5, 15, 35, 50, 80, 100, 130))
                .putInt("airSpeed", choice(settings, "airSpeed", 250, 500, 700, 850, 950))
                .putInt("altitude", choice(settings, "altitude", 1000, 3000, 6000, 10000, 12000))
                .putInt("baseAltitude", base);
        for (String flag : FLAGS) options.putBoolean(flag, settings.getBoolean(flag));
        saved.putBoolean("pendulum", settings.getBoolean("pendulum"))
                .putString("favorites", favorites.toString()).putString("customTours", sets.toString());
        // Validate the entire file before writing. Retrying merges by location and set ID.
        if (!saved.commit() || !options.commit()) throw new IOException("Could not save preferences");
    }
}
