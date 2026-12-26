package com.freewatcher.app;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;

/** Shared look: aubergine and marigold, light or dark. */
final class Ui {
    static final int ACCENT = 0xFFFFB43A, INK = 0xFF1B1726;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(24 << 20) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };
    final Activity a;
    final boolean dark;
    final int bg, card, fg, sub;

    Ui(Activity a) {
        this.a = a;
        dark = Store.prefs(a).getBoolean("dark", true);
        bg = dark ? 0xFF17141F : 0xFFF4F2F8;
        card = dark ? 0xFF221E2E : 0xFFFFFFFF;
        fg = dark ? 0xFFF5F2FF : INK;
        sub = dark ? 0xFFA59DB8 : 0xFF6B6380;
    }

    static void theme(Activity a) {
        a.setTheme(Store.prefs(a).getBoolean("dark", true) ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
    }

    int dp(int v) { return (int) (v * a.getResources().getDisplayMetrics().density); }

    GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    TextView pill(String s, boolean strong, Runnable action) {
        TextView t = text(s, 14, strong ? INK : fg, true);
        t.setBackground(round(strong ? ACCENT : card, 24));
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setGravity(Gravity.CENTER);
        if (action != null) t.setOnClickListener(v -> action.run());
        return t;
    }

    ImageView image(String url, int radius) {
        ImageView v = new ImageView(a);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(round(dark ? 0xFF2E2840 : 0xFFE6E2EF, radius));
        v.setClipToOutline(true);
        Bitmap cached = MEMORY.get(url);
        if (cached != null) v.setImageBitmap(cached);
        else if (!url.isEmpty()) POOL.execute(() -> {
            Bitmap b = Store.bitmap(a, url, 500);
            if (b == null) return;
            MEMORY.put(url, b);
            v.post(() -> v.setImageBitmap(b));
        });
        return v;
    }

    void show(View root) {
        root.setBackgroundColor(bg);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets s = in.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return in;
        });
        a.setContentView(root);
        root.requestApplyInsets();
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        a.getWindow().getInsetsController().setSystemBarsAppearance(dark ? 0 : light, light);
    }
}
