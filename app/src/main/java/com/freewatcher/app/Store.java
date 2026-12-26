package com.freewatcher.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.text.Html;
import android.util.Xml;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;

final class Store {
    private static final String EPIC = "https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions?locale=en-US&country=US&allowCountries=US";
    private static final String GP_LIST = "https://catalog.gamepass.com/sigls/v2?id=29a81209-df6f-41fd-a528-2ae6b91f719c&language=en-us&market=US";

    static final class Game {
        String source, id, title, url, image = "", desc = "";
        long start, end;
        boolean upcoming;

        String label() {
            if (upcoming) return "Free from " + time(start, "MMM d, h:mm a");
            if (end > 0) return "Free until " + time(end, "MMM d, h:mm a");
            if (source.equals("steam")) return "Free to keep on Steam";
            if (source.equals("itch")) return "Free on itch.io";
            return "In the Game Pass library";
        }
        String badge() {
            if (upcoming) return "Soon";
            if (end == 0) return null;
            long hours = (end - System.currentTimeMillis()) / 3_600_000L;
            return hours < 1 ? "Ending now" : hours < 48 ? hours + "h left" : hours / 24 + "d left";
        }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("fw", Context.MODE_PRIVATE); }

    static String time(long millis, String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis));
    }

    static Uri link(Game g) { return new Uri.Builder().scheme("fw").authority(g.source).appendPath(g.id).build(); }
    static Intent detail(Context c, Game g) { return new Intent(c, DetailActivity.class).setData(link(g)); }

    static synchronized List<Game> fetch(Context c, String src, boolean more) throws Exception {
        List<Game> list = src.equals("epic") ? epic() : src.equals("steam") ? steam() : src.equals("itch") ? itch()
                : gamePass(c, more ? cached(c, src) : new ArrayList<Game>());
        JSONArray a = new JSONArray();
        for (Game g : list) a.put(new JSONObject().put("id", g.id).put("t", g.title).put("u", g.url).put("i", g.image)
                .put("d", g.desc).put("s", g.start).put("e", g.end));
        prefs(c).edit().putString("c_" + src, a.toString()).putLong("updated", System.currentTimeMillis()).apply();
        return list;
    }

    static List<Game> cached(Context c, String src) {
        List<Game> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("c_" + src, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Game g = new Game();
                g.source = src;
                g.id = j.getString("id");
                g.title = j.getString("t");
                g.url = j.getString("u");
                g.image = j.optString("i");
                g.desc = j.optString("d");
                g.start = j.optLong("s");
                g.end = j.optLong("e");
                g.upcoming = g.start > now;
                if (g.end == 0 || g.end > now) out.add(g);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    static List<Game> filter(Context c, List<Game> list) {
        if (!prefs(c).getBoolean("showClaimed", true)) {
            Set<String> claimed = prefs(c).getStringSet("claimed", new HashSet<>());
            list.removeIf(g -> !g.upcoming && claimed.contains(g.id));
        }
        return list;
    }

    /** Time-limited giveaways, used by the widget. */
    static List<Game> visible(Context c) {
        List<Game> list = cached(c, "epic");
        list.addAll(cached(c, "steam"));
        return filter(c, list);
    }

    static Game find(Context c, String src, String id) {
        for (Game g : cached(c, src)) if (g.id.equals(id)) return g;
        return null;
    }

    static synchronized void refresh(Context c) throws Exception {
        List<Game> games = new ArrayList<>(fetch(c, "epic", false));
        try { games.addAll(fetch(c, "steam", false)); } catch (Exception ignored) { }
        SharedPreferences p = prefs(c);
        Set<String> seen = new HashSet<>(p.getStringSet("seen", new HashSet<>()));
        Set<String> claimed = p.getStringSet("claimed", new HashSet<>());
        long next = Long.MAX_VALUE;
        for (Game g : games) {
            bitmap(c, g.image, 300);
            if (!g.upcoming && seen.add(g.id + g.start) && !claimed.contains(g.id)) alert(c, g);
            long t = g.upcoming ? g.start : g.end;
            if (t > 0) next = Math.min(next, t);
        }
        p.edit().putStringSet("seen", seen).apply();
        FreeWidget.render(c);
        if (next != Long.MAX_VALUE) RefreshJob.at(c, next);
    }

    private static List<Game> epic() throws Exception {
        JSONArray all = new JSONObject(text(EPIC)).getJSONObject("data").getJSONObject("Catalog").getJSONObject("searchStore").getJSONArray("elements");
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
                        g.source = "epic";
                        g.start = Instant.parse(o.getString("startDate")).toEpochMilli();
                        g.end = Instant.parse(o.getString("endDate")).toEpochMilli();
                        if (g.end <= now) continue;
                        g.upcoming = g.start > now;
                        g.id = e.getString("id");
                        g.title = e.getString("title");
                        g.desc = e.optString("description");
                        g.url = epicPage(e);
                        g.image = epicImage(e.optJSONArray("keyImages"));
                        out.add(g);
                    }
                }
            }
        }
        out.sort(Comparator.comparing((Game g) -> g.upcoming).thenComparingLong(g -> g.start));
        return out;
    }

    private static String epicPage(JSONObject e) {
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

    private static String epicImage(JSONArray images) {
        if (images == null) return "";
        for (String type : new String[]{"OfferImageTall", "DieselStoreFrontTall", "Thumbnail", "OfferImageWide"})
            for (int i = 0; i < images.length(); i++) {
                JSONObject m = images.optJSONObject(i);
                if (m != null && type.equals(m.optString("type"))) return m.optString("url").replace(" ", "%20");
            }
        return "";
    }

    private static JSONObject steamApp(String id) throws Exception {
        return new JSONObject(text("https://store.steampowered.com/api/appdetails?cc=us&l=english&appids=" + id)).getJSONObject(id).optJSONObject("data");
    }

    private static List<Game> steam() throws Exception {
        Matcher m = Pattern.compile("data-ds-appid=\"(\\d+)\"")
                .matcher(text("https://store.steampowered.com/search/results/?maxprice=free&specials=1&cc=us&l=english"));
        List<Game> out = new ArrayList<>();
        for (int tries = 0; tries < 15 && m.find(); tries++) {
            JSONObject a = steamApp(m.group(1));
            JSONObject price = a == null ? null : a.optJSONObject("price_overview");
            if (price == null || price.optInt("discount_percent") != 100) continue;
            Game g = new Game();
            g.source = "steam";
            g.id = m.group(1);
            g.title = a.getString("name");
            g.desc = plain(a.optString("short_description"));
            g.image = a.optString("header_image");
            g.url = "https://store.steampowered.com/app/" + g.id + "/";
            out.add(g);
        }
        return out;
    }

    private static List<Game> itch() throws Exception {
        XmlPullParser x = Xml.newPullParser();
        x.setInput(new ByteArrayInputStream(get("https://itch.io/games/free.xml")), null);
        List<Game> out = new ArrayList<>();
        Game g = null;
        Pattern src = Pattern.compile("src=\"([^\"]+)\"");
        for (int e = x.next(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
            if (e == XmlPullParser.END_TAG && g != null && "item".equals(x.getName())) {
                if (g.id != null && g.title != null) out.add(g);
                g = null;
            }
            if (e != XmlPullParser.START_TAG) continue;
            String n = x.getName();
            if (n.equals("item")) { g = new Game(); g.source = "itch"; }
            else if (g != null && (n.equals("title") || n.equals("plainTitle") || n.equals("link") || n.equals("imageurl") || n.equals("description"))) {
                String v = x.nextText().trim();
                if (n.equals("plainTitle")) g.title = v;
                else if (n.equals("title") && g.title == null) g.title = v.replaceAll("\\s*\\[[^\\]]*\\]", "");
                else if (n.equals("link")) g.id = g.url = v;
                else if (n.equals("imageurl")) g.image = v;
                else if (n.equals("description")) {
                    Matcher m = src.matcher(v);
                    if (g.image.isEmpty() && m.find()) g.image = m.group(1);
                    g.desc = plain(v);
                }
            }
        }
        return out;
    }

    private static List<Game> gamePass(Context c, List<Game> have) throws Exception {
        JSONArray list = new JSONArray(text(GP_LIST));
        int from = have.isEmpty() ? 1 : prefs(c).getInt("gp_next", 1), to = Math.min(list.length(), from + 30);
        prefs(c).edit().putString("gp_name", list.getJSONObject(0).optString("title")).putInt("gp_total", list.length()).apply();
        if (from >= to) return have;
        StringJoiner ids = new StringJoiner(",");
        for (int i = from; i < to; i++) ids.add(list.getJSONObject(i).getString("id"));
        JSONArray products = new JSONObject(text("https://displaycatalog.mp.microsoft.com/v7.0/products?market=US&languages=en-us&MS-CV=DGU1mcuYo0WMMp+F.1&bigIds=" + ids)).getJSONArray("Products");
        for (int i = 0; i < products.length(); i++) {
            JSONObject pr = products.getJSONObject(i), lp = pr.getJSONArray("LocalizedProperties").getJSONObject(0);
            Game g = new Game();
            g.source = "gamepass";
            g.id = pr.getString("ProductId");
            g.title = lp.optString("ProductTitle");
            String d = lp.optString("ShortDescription");
            if (d.isEmpty()) d = lp.optString("ProductDescription");
            g.desc = d.length() > 1500 ? d.substring(0, 1500) + "…" : d;
            g.url = "https://www.xbox.com/en-US/games/store/x/" + g.id;
            JSONArray images = lp.optJSONArray("Images");
            String best = "";
            for (int k = 0; images != null && k < images.length(); k++) {
                JSONObject m = images.getJSONObject(k);
                if (best.isEmpty() || m.optString("ImagePurpose").equals("Poster")) best = m.optString("Uri");
            }
            if (!best.isEmpty()) g.image = (best.startsWith("//") ? "https:" + best : best) + "?w=400";
            have.add(g);
        }
        prefs(c).edit().putInt("gp_next", to).apply();
        return have;
    }

    /** Uses the store's own text, or Steam's page for the same title when Epic only repeats the name. */
    static String describe(Game g) {
        if (g.desc.length() > 60 && !norm(g.desc).equals(norm(g.title))) return g.desc;
        try {
            String name = g.title.replaceAll("(?i)\\s*[:\\-]?\\s*\\(?[\\w']+ edition\\)?$", "");
            JSONArray items = new JSONObject(text("https://store.steampowered.com/api/storesearch/?cc=us&l=english&term="
                    + URLEncoder.encode(name, "UTF-8"))).getJSONArray("items");
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.getJSONObject(i);
                if (!norm(it.getString("name")).startsWith(norm(name))) continue;
                String d = steamApp(it.getString("id")).optString("short_description");
                if (!d.isEmpty()) return plain(d) + "\n\nDescription from Steam.";
            }
        } catch (Exception ignored) { }
        return "No description yet. Open the store page for details.";
    }

    private static String norm(String s) { return s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", ""); }
    private static String plain(String html) { return Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().replace("\uFFFC", "").trim(); }
    private static File file(Context c, String url) { return new File(c.getCacheDir(), "img" + url.hashCode()); }

    private static Bitmap decode(File f, int width) {
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = Math.max(1, o.outWidth / width);
        o.inJustDecodeBounds = false;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    /** Cache only, safe on the main thread. */
    static Bitmap cover(Context c, Game g) { return decode(file(c, g.image), 300); }

    /** Downloads if needed. Background threads only. */
    static Bitmap bitmap(Context c, String url, int width) {
        if (url.isEmpty()) return null;
        File f = file(c, url);
        try {
            if (!f.exists()) {
                File tmp = File.createTempFile("dl", null, c.getCacheDir());
                Files.write(tmp.toPath(), get(url));
                tmp.renameTo(f);
            }
        } catch (IOException e) { return null; }
        return decode(f, width);
    }

    private static String text(String url) throws IOException { return new String(get(url), StandardCharsets.UTF_8); }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) FreeWatcher");
        try (InputStream in = h.getInputStream()) { return in.readAllBytes(); }
        finally { h.disconnect(); }
    }

    private static void alert(Context c, Game g) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("free", "New free games", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, g.id.hashCode(), detail(c, g), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(g.id.hashCode(), new Notification.Builder(c, "free").setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("New free game: " + g.title).setContentText(g.label())
                .setContentIntent(open).setAutoCancel(true).build());
    }
}
