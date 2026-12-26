package com.freewatcher.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private static final String[] IDS = {"epic", "steam", "itch", "gamepass", "luna", "horizon"};
    private static final String[] NAMES = {"Epic", "Steam", "itch.io", "Game Pass", "Luna", "Horizon"};
    private SharedPreferences p;
    private Ui ui;
    private GridView grid;
    private String tab = "epic", busy = null, error = null;

    @Override protected void onCreate(Bundle state) {
        Ui.theme(this);
        super.onCreate(state);
        p = Store.prefs(this);
        ui = new Ui(this);
        if (state != null) tab = state.getString("tab", "epic");
        RefreshJob.daily(this);
        draw();
        if (state == null) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);
            load(false);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!web()) draw();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("tab", tab);
    }

    private boolean web() { return tab.equals("luna") || tab.equals("horizon"); }

    private void load(boolean more) {
        if (web() || busy != null) return;
        String src = tab;
        busy = src;
        error = null;
        draw();
        new Thread(() -> {
            String failed = null;
            try {
                if (src.equals("epic")) Store.refresh(this);
                else {
                    Store.fetch(this, src, more);
                    if (src.equals("steam")) FreeWidget.render(this);
                }
            } catch (Exception e) { failed = "Couldn’t load this store. Showing what was saved."; }
            String message = failed;
            runOnUiThread(() -> {
                busy = null;
                error = message;
                if (!isDestroyed()) draw();
            });
        }).start();
    }

    private void select(String id) {
        tab = id;
        grid = null;
        error = null;
        draw();
        if (!p.contains("c_" + id)) load(false);
    }

    private void draw() {
        int position = grid == null ? 0 : grid.getFirstVisiblePosition();
        grid = null;
        LinearLayout root = ui.column(), content = ui.column();
        content.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), 0);
        root.addView(content, -1, -1);

        LinearLayout head = new LinearLayout(this), titles = ui.column();
        head.setGravity(Gravity.CENTER_VERTICAL);
        titles.addView(ui.text("Free Watcher", 28, ui.fg, true));
        long updated = p.getLong("updated", 0);
        titles.addView(ui.text(busy != null ? "Checking…" : updated == 0 ? "Not updated yet" : "Updated " + Store.time(updated, "MMM d, h:mm a"), 12, ui.sub, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(ui.pill("↻", false, () -> load(false)));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-2, -2);
        gap.leftMargin = ui.dp(8);
        head.addView(ui.pill("⚙", false, this::settings), gap);
        content.addView(head);

        LinearLayout chips = new LinearLayout(this);
        for (int i = 0; i < IDS.length; i++) {
            String id = IDS[i];
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = ui.dp(8);
            chips.addView(ui.pill(NAMES[i], id.equals(tab), () -> select(id)), lp);
        }
        HorizontalScrollView bar = new HorizontalScrollView(this);
        bar.setHorizontalScrollBarEnabled(false);
        bar.setPadding(0, ui.dp(14), 0, ui.dp(12));
        bar.addView(chips);
        content.addView(bar);
        if (error != null) content.addView(ui.text(error, 13, Ui.ACCENT, false));

        if (web()) showWeb(content);
        else showGames(content, position);
        ui.show(root);
    }

    private void showWeb(LinearLayout content) {
        boolean luna = tab.equals("luna");
        String url = luna ? "https://luna.amazon.com/" : "https://www.meta.com/experiences/section/684148857741704/";
        content.addView(ui.text(luna ? "Amazon doesn’t share this list with apps, so here is Luna’s own site."
                : "Meta doesn’t share this list with apps, so here is its free games page.", 13, ui.sub, false));
        content.addView(ui.pill("Open in browser", false, () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)))));
        WebView w = new WebView(this);
        w.setWebViewClient(new WebViewClient());
        w.getSettings().setJavaScriptEnabled(true);
        w.getSettings().setDomStorageEnabled(true);
        w.loadUrl(url);
        content.addView(w, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void showGames(LinearLayout content, int position) {
        List<Store.Game> games = Store.filter(this, Store.cached(this, tab));
        if (tab.equals("gamepass") && !games.isEmpty())
            content.addView(ui.text(p.getString("gp_name", "Game Pass"), 13, ui.sub, false));
        if (games.isEmpty()) {
            TextView empty = ui.text(busy != null ? "Loading games…" : tab.equals("steam") ? "Nothing free to keep on Steam right now."
                    : "No games yet. Tap ↻ to check again.", 16, ui.sub, false);
            empty.setGravity(Gravity.CENTER);
            content.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
            return;
        }
        boolean covers = p.getBoolean("covers", true), wide = tab.equals("steam") || tab.equals("itch");
        Set<String> claimed = p.getStringSet("claimed", new HashSet<>());
        grid = new GridView(this);
        grid.setNumColumns(covers && !wide ? 2 : 1);
        grid.setHorizontalSpacing(ui.dp(12));
        grid.setVerticalSpacing(ui.dp(12));
        grid.setSelector(android.R.color.transparent);
        grid.setVerticalScrollBarEnabled(false);
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return games.size(); }
            public Object getItem(int i) { return games.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                Store.Game g = games.get(i);
                LinearLayout box = ui.column();
                box.setBackground(ui.round(ui.card, 18));
                box.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(12));
                String badge = claimed.contains(g.id) ? "✓ Claimed" : g.badge();
                if (covers) {
                    FrameLayout art = new FrameLayout(MainActivity.this);
                    art.addView(ui.image(g.image, 12), -1, ui.dp(wide ? 165 : 220));
                    if (badge != null) {
                        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2);
                        lp.setMargins(ui.dp(8), ui.dp(8), 0, 0);
                        art.addView(ui.pill(badge, true, null), lp);
                    }
                    box.addView(art);
                }
                TextView title = ui.text(g.title, 15, ui.fg, true);
                title.setLines(2);
                title.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), 0);
                box.addView(title);
                TextView label = ui.text(!covers && badge != null ? badge + ", " + g.label() : g.label(), 12, ui.sub, false);
                label.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), 0);
                box.addView(label);
                box.setOnClickListener(v -> startActivity(Store.detail(MainActivity.this, g)));
                return box;
            }
        });
        content.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        grid.setSelection(position);
        if (tab.equals("gamepass") && p.getInt("gp_next", 0) < p.getInt("gp_total", 0))
            content.addView(ui.pill(busy != null ? "Loading…" : "Load more games", false, () -> load(true)));
    }

    private void settings() {
        String[] names = {"Dark theme", "Cover art", "Show claimed games"}, keys = {"dark", "covers", "showClaimed"};
        boolean[] on = new boolean[3];
        for (int i = 0; i < 3; i++) on[i] = p.getBoolean(keys[i], true);
        new AlertDialog.Builder(this).setTitle("Settings")
                .setMultiChoiceItems(names, on, (d, i, value) -> p.edit().putBoolean(keys[i], value).apply())
                .setPositiveButton("Done", null)
                .setOnDismissListener(d -> { FreeWidget.render(this); recreate(); })
                .show();
    }
}
