package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Weather on the second line of the date on Home, e.g. "31\u00B0C  SUNNY". Fetched over Wi-Fi from Open-Meteo (no account, no key);
 * the place comes from the city set in Settings, or from the connection's own location when none is set.
 * The last reading is kept, so Home shows it straight away and again when offline.
 */
final class Weather {
    private static final String PREFS = "weather";
    private static final long FRESH_MS = 20L * 60 * 1000;
    private static final long SHOW_MS = 6L * 60 * 60 * 1000;
    private static volatile boolean loading;

    private Weather() {}

    static String city(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("city", "");
    }

    /** An empty name means automatic. The next time Home is shown it fetches again. */
    static void setCity(Context c, String name) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("city", name.trim()).remove("place_key").remove("time").apply();
    }

    /** Calls show with the weather text now (the last reading, or empty) and again when a fresh one arrives. */
    static void show(Context c, final Consumer<String> show) {
        final Context app = c.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long age = System.currentTimeMillis() - p.getLong("time", 0);
        String text = p.getString("text", "");
        show.accept(!text.isEmpty() && age < SHOW_MS ? text : "");
        if (age < FRESH_MS || loading) return;
        loading = true;
        new Thread(() -> {
            String result = null;
            try {
                result = fetch(app);
            } catch (Exception ignored) {
            }
            if (result != null) {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("text", result).putLong("time", System.currentTimeMillis()).apply();
            }
            loading = false;
            final String r = result;
            if (r != null) new Handler(Looper.getMainLooper()).post(() -> show.accept(r));
        }).start();
    }

    private static String fetch(Context c) throws Exception {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String city = p.getString("city", "").trim();
        String key = city.isEmpty() ? "ip" : city.toLowerCase(Locale.ROOT);
        double lat, lon;
        if (key.equals(p.getString("place_key", "")) && p.contains("lat")) {
            lat = Double.longBitsToDouble(p.getLong("lat", 0));
            lon = Double.longBitsToDouble(p.getLong("lon", 0));
        } else {
            if (city.isEmpty()) {
                JSONObject o = new JSONObject(get("https://ipwho.is/?fields=success,latitude,longitude"));
                if (!o.optBoolean("success", false)) return null;
                lat = o.getDouble("latitude");
                lon = o.getDouble("longitude");
            } else {
                JSONObject o = new JSONObject(get(
                        "https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + URLEncoder.encode(city, "UTF-8")));
                JSONArray results = o.optJSONArray("results");
                if (results == null || results.length() == 0) return null;
                lat = results.getJSONObject(0).getDouble("latitude");
                lon = results.getJSONObject(0).getDouble("longitude");
            }
            p.edit().putString("place_key", key).putLong("lat", Double.doubleToRawLongBits(lat))
                    .putLong("lon", Double.doubleToRawLongBits(lon)).apply();
        }
        JSONObject now = new JSONObject(get("https://api.open-meteo.com/v1/forecast?current=temperature_2m,weather_code"
                + "&latitude=" + lat + "&longitude=" + lon)).getJSONObject("current");
        long temp = Math.round(now.getDouble("temperature_2m"));
        return temp + "\u00B0C  " + label(now.getInt("weather_code"));
    }

    private static String get(String address) throws Exception {
        HttpURLConnection http = (HttpURLConnection) new URL(address).openConnection();
        http.setConnectTimeout(8000);
        http.setReadTimeout(8000);
        try {
            if (http.getResponseCode() != 200) throw new java.io.IOException("HTTP " + http.getResponseCode());
            StringBuilder sb = new StringBuilder();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(http.getInputStream(), "UTF-8"))) {
                char[] buf = new char[2048];
                int n;
                while ((n = in.read(buf)) > 0 && sb.length() < 40000) sb.append(buf, 0, n);
            }
            return sb.toString();
        } finally {
            http.disconnect();
        }
    }

    /** WMO weather codes, in a word or two. */
    private static String label(int code) {
        if (code == 0) return "Sunny";
        if (code <= 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Foggy";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code == 85 || code == 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "Cloudy";
    }
}
