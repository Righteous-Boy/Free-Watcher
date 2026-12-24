package com.freewatcher.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class Store {
    private static final String FEED = "https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions?locale=en-US&country=US&allowCountries=US";

    static final class Game {
        String id, title, url, image;
        long start, end;
        boolean upcoming;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("fw", Context.MODE_PRIVATE); }

    static String time(long millis, String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis));
    }

    static synchronized void refresh(Context c) throws Exception {
        String json = new String(get(FEED), StandardCharsets.UTF_8);
        List<Game> games = parse(json);
        for (Game g : games) {
            File f = file(c, g);
            if (!f.exists() && !g.image.isEmpty()) {
                try { Files.write(f.toPath(), get(g.image)); } catch (IOException ignored) { }
            }
        }
        SharedPreferences p = prefs(c);
        Set<String> seen = new HashSet<>(p.getStringSet("seen", new HashSet<>()));
        Set<String> claimed = p.getStringSet("claimed", new HashSet<>());
        for (Game g : games)
            if (!g.upcoming && seen.add(g.id + g.start) && !claimed.contains(g.id)) alert(c, g);
        p.edit().putString("json", json).putStringSet("seen", seen).putLong("updated", System.currentTimeMillis()).apply();
        FreeWidget.render(c);
        long next = Long.MAX_VALUE;
        for (Game g : games) next = Math.min(next, g.upcoming ? g.start : g.end);
        if (next != Long.MAX_VALUE) RefreshJob.at(c, next);
    }

    static List<Game> visible(Context c) {
        SharedPreferences p = prefs(c);
        try {
            List<Game> games = parse(p.getString("json", ""));
            if (!p.getBoolean("showClaimed", true)) {
                Set<String> claimed = p.getStringSet("claimed", new HashSet<>());
                games.removeIf(g -> !g.upcoming && claimed.contains(g.id));
            }
            return games;
        } catch (Exception e) { return new ArrayList<>(); }
    }

    private static List<Game> parse(String json) throws JSONException {
        JSONArray all = new JSONObject(json).getJSONObject("data").getJSONObject("Catalog").getJSONObject("searchStore").getJSONArray("elements");
        long now = System.currentTimeMillis();
        List<Game> out = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject e = all.getJSONObject(i), promos = e.optJSONObject("promotions");
            if (promos == null) continue;
            for (String key : new String[]{"promotionalOffers", "upcomingPromotionalOffers"}) {
                JSONArray groups = promos.optJSONArray(key);
                for (int j = 0; groups != null && j < groups.length(); j++) {
                    JSONArray offers = groups.getJSONObject(j).getJSONArray("promotionalOffers");
                    for (int k = 0; k < offers.length(); k++) {
                        JSONObject o = offers.getJSONObject(k);
                        if (o.getJSONObject("discountSetting").optInt("discountPercentage", -1) != 0) continue;
                        Game g = new Game();
                        g.start = Instant.parse(o.getString("startDate")).toEpochMilli();
                        g.end = Instant.parse(o.getString("endDate")).toEpochMilli();
                        if (g.end <= now) continue;
                        g.upcoming = g.start > now;
                        g.id = e.getString("id");
                        g.title = e.getString("title");
                        g.url = page(e);
                        g.image = image(e.optJSONArray("keyImages"));
                        out.add(g);
                    }
                }
            }
        }
        out.sort(Comparator.comparing((Game g) -> g.upcoming).thenComparingLong(g -> g.start));
        return out;
    }

    private static String page(JSONObject e) {
        JSONObject ns = e.optJSONObject("catalogNs");
        String slug = slug(ns == null ? null : ns.optJSONArray("mappings"));
        if (slug.isEmpty()) slug = slug(e.optJSONArray("offerMappings"));
        if (slug.isEmpty() && !e.isNull("productSlug")) slug = e.optString("productSlug").replace("/home", "");
        if (slug.isEmpty() || slug.equals("[]")) return "https://store.epicgames.com/en-US/free-games";
        return "https://store.epicgames.com/en-US/" + ("BUNDLE".equals(e.optString("offerType")) ? "bundles/" : "p/") + slug;
    }

    private static String slug(JSONArray maps) {
        JSONObject first = maps == null ? null : maps.optJSONObject(0);
        return first == null ? "" : first.optString("pageSlug");
    }

    private static String image(JSONArray images) {
        if (images == null) return "";
        JSONObject pick = images.optJSONObject(0);
        search:
        for (String type : new String[]{"OfferImageTall", "DieselStoreFrontTall", "Thumbnail", "OfferImageWide"})
            for (int i = 0; i < images.length(); i++) {
                JSONObject m = images.optJSONObject(i);
                if (m != null && type.equals(m.optString("type"))) { pick = m; break search; }
            }
        return pick == null ? "" : pick.optString("url").replace(" ", "%20");
    }

    private static File file(Context c, Game g) { return new File(c.getCacheDir(), "img" + g.image.hashCode()); }

    static Bitmap cover(Context c, Game g) {
        String path = file(c, g).getPath();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        o.inSampleSize = Math.max(1, o.outWidth / 300);
        o.inJustDecodeBounds = false;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(path, o);
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(15000);
        h.setRequestProperty("User-Agent", "Mozilla/5.0");
        try (InputStream in = h.getInputStream()) { return in.readAllBytes(); }
        finally { h.disconnect(); }
    }

    private static void alert(Context c, Game g) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("free", "New free games", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, g.id.hashCode(), new Intent(Intent.ACTION_VIEW, Uri.parse(g.url)), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(g.id.hashCode(), new Notification.Builder(c, "free").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Free on Epic: " + g.title)
                .setContentText("Free until " + time(g.end, "MMM d, h:mm a"))
                .setContentIntent(open).setAutoCancel(true).build());
    }
}
