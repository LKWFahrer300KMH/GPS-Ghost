package de.ortspunkt.app;

import android.content.res.AssetManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

final class CityIndex {
    static List<Place> search(AssetManager assets, String query) throws IOException {
        String key = Normalizer.normalize(query.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace("ß", "ss").trim();
        ArrayList<Place> exact = new ArrayList<>(), prefix = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(assets.open("cities.tsv"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null && !Thread.currentThread().isInterrupted()) {
                String[] row = line.split("\t", -1);
                boolean match = row[4].equals(key) || row[5].equals(key);
                if (!match && (prefix.size() >= 6 || !(row[4].startsWith(key) || row[5].startsWith(key)))) continue;
                String country = new Locale("", row[1]).getDisplayCountry(Locale.getDefault());
                Place place = new Place(row[0] + ", " + country, Double.parseDouble(row[2]), Double.parseDouble(row[3]));
                (match ? exact : prefix).add(place);
                if (exact.size() >= 6) break;
            }
        }
        exact.addAll(prefix);
        return exact.subList(0, Math.min(6, exact.size()));
    }
}