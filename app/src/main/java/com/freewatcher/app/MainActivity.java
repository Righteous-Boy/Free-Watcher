package com.freewatcher.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private SharedPreferences p;
    private boolean dark;

    @Override protected void onCreate(Bundle state) {
        p = Store.prefs(this);
        dark = p.getBoolean("dark", true);
        setTheme(dark ? android.R.style.Theme_DeviceDefault_NoActionBar : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        super.onCreate(state);
        if (getIntent().getData() != null) { open(getIntent().getData().toString()); finish(); return; }
        RefreshJob.daily(this);
        draw();
        if (state == null) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
            refresh();
        }
    }

    private void refresh() {
        Toast.makeText(this, "Checking Epic…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String err = null;
            try { Store.refresh(this); } catch (Exception e) { err = "Couldn’t load Epic’s feed. Showing saved games."; }
            String msg = err;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                draw();
                if (msg != null) Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private void draw() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(16));
        text(box, "Free Watcher", 28);
        long t = p.getLong("updated", 0);
        text(box, t == 0 ? "Not updated yet" : "Updated " + Store.time(t, "MMM d, h:mm a"), 13);
        boolean covers = p.getBoolean("covers", true);
        LinearLayout r1 = row(box);
        button(r1, "Refresh", this::refresh);
        button(r1, covers ? "List view" : "Cover view", () -> flip("covers"));
        LinearLayout r2 = row(box);
        button(r2, dark ? "Light theme" : "Dark theme", () -> flip("dark"));
        button(r2, p.getBoolean("showClaimed", true) ? "Hide claimed" : "Show claimed", () -> flip("showClaimed"));
        Set<String> claimed = p.getStringSet("claimed", Collections.emptySet());
        List<Store.Game> games = Store.visible(this);
        if (games.isEmpty()) text(box, "No games to show. Tap Refresh.", 16);
        for (Store.Game g : games) {
            Bitmap b = covers ? Store.cover(this, g) : null;
            if (b != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(b);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(260));
                lp.topMargin = dp(16);
                box.addView(iv, lp);
            }
            text(box, g.title, 19);
            text(box, (g.upcoming ? "Coming soon: " : "Free now: ") + Store.time(g.start, "MMM d, h:mm a")
                    + " to " + Store.time(g.end, "MMM d, h:mm a"), 13);
            LinearLayout r = row(box);
            button(r, "Store page", () -> open(g.url));
            if (!g.upcoming) button(r, claimed.contains(g.id) ? "✓ Claimed" : "Mark claimed", () -> toggleClaim(g.id));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        sv.setBackgroundColor(dark ? 0xFF000000 : 0xFFFFFFFF);
        sv.setOnApplyWindowInsetsListener((v, in) -> {
            Insets s = in.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return in;
        });
        setContentView(sv);
        sv.requestApplyInsets();
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : light, light);
    }

    private void text(LinearLayout parent, String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setPadding(0, dp(4), 0, 0);
        parent.addView(t);
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        parent.addView(r);
        return r;
    }

    private void button(LinearLayout row, String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void flip(String key) {
        p.edit().putBoolean(key, !p.getBoolean(key, true)).apply();
        FreeWidget.render(this);
        recreate();
    }

    private void toggleClaim(String id) {
        Set<String> s = new HashSet<>(p.getStringSet("claimed", new HashSet<>()));
        if (!s.remove(id)) s.add(id);
        p.edit().putStringSet("claimed", s).apply();
        FreeWidget.render(this);
        draw();
    }

    private void open(String url) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
