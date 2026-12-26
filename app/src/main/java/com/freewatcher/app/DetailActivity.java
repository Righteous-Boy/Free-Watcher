package com.freewatcher.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

public class DetailActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        Ui.theme(this);
        super.onCreate(state);
        Uri data = getIntent().getData();
        Store.Game g = data == null ? null : Store.find(this, data.getAuthority(), data.getLastPathSegment());
        if (g == null) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        draw(g);
    }

    private void draw(Store.Game g) {
        Ui ui = new Ui(this);
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(32));
        boolean wide = g.source.equals("steam") || g.source.equals("itch");
        box.addView(ui.image(g.image, 18), -1, ui.dp(wide ? 210 : 420));
        TextView title = ui.text(g.title, 28, ui.fg, true);
        title.setPadding(0, ui.dp(18), 0, ui.dp(4));
        box.addView(title);
        box.addView(ui.text(g.label(), 15, ui.dark ? Ui.ACCENT : ui.sub, true));

        String store = g.source.equals("epic") ? "Epic" : g.source.equals("steam") ? "Steam" : g.source.equals("itch") ? "itch.io" : "Xbox";
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = ui.dp(16);
        box.addView(ui.pill("Open on " + store, true, () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(g.url)))), lp);
        if ((g.source.equals("epic") || g.source.equals("steam")) && !g.upcoming) {
            boolean claimed = Store.prefs(this).getStringSet("claimed", new HashSet<>()).contains(g.id);
            box.addView(ui.pill(claimed ? "✓ Claimed (tap to undo)" : "Mark claimed", false, () -> {
                Set<String> set = new HashSet<>(Store.prefs(this).getStringSet("claimed", new HashSet<>()));
                if (!set.remove(g.id)) set.add(g.id);
                Store.prefs(this).edit().putStringSet("claimed", set).apply();
                FreeWidget.render(this);
                draw(g);
            }), lp);
        }
        TextView about = ui.text("Loading description…", 16, ui.fg, false);
        about.setLineSpacing(0, 1.25f);
        about.setPadding(0, ui.dp(20), 0, 0);
        box.addView(about);
        new Thread(() -> {
            String s = Store.describe(g);
            runOnUiThread(() -> about.setText(s));
        }).start();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        ui.show(scroll);
    }
}
