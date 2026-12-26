package com.freewatcher.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.util.List;

public class FreeWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.freewatcher.app.REFRESH";

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (REFRESH.equals(i.getAction())) {
            Toast.makeText(c, "Checking Epic…", Toast.LENGTH_SHORT).show();
            RefreshJob.now(c);
        }
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RefreshJob.daily(c);
        if (!Store.prefs(c).contains("c_epic")) RefreshJob.now(c);
        render(c);
    }

    static void render(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, FreeWidget.class));
        if (ids.length == 0) return;
        SharedPreferences p = Store.prefs(c);
        boolean dark = p.getBoolean("dark", true), covers = p.getBoolean("covers", true);
        int fg = dark ? 0xFFFFFFFF : 0xFF111111, sub = dark ? 0xFFB5B5B5 : 0xFF555555;
        List<Store.Game> games = Store.visible(c);

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setInt(android.R.id.background, "setBackgroundColor", dark ? 0xFF17141F : 0xFFF4F2F8);
        v.setTextColor(R.id.head, fg);
        v.setTextColor(R.id.refresh, fg);
        v.setTextColor(R.id.empty, sub);
        v.setViewVisibility(R.id.empty, games.isEmpty() ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.grid, !games.isEmpty() && covers ? View.VISIBLE : View.GONE);
        v.setViewVisibility(R.id.list, !games.isEmpty() && !covers ? View.VISIBLE : View.GONE);

        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder();
        int n = 0;
        for (Store.Game g : games) {
            RemoteViews it = new RemoteViews(c.getPackageName(), covers ? R.layout.item_cover : R.layout.item_row);
            it.setTextViewText(R.id.title, g.title);
            it.setTextViewText(R.id.date, g.label());
            it.setInt(R.id.item, "setBackgroundResource", dark ? R.drawable.card_dark : R.drawable.card_light);
            it.setTextColor(R.id.title, fg);
            it.setTextColor(R.id.date, sub);
            if (covers) {
                Bitmap b = Store.cover(c, g);
                if (b != null) it.setImageViewBitmap(R.id.cover, b);
            }
            it.setOnClickFillInIntent(R.id.item, new Intent().setData(Store.link(g)));
            items.addItem(n++, it);
            if (n == 8) break;
        }
        int list = covers ? R.id.grid : R.id.list;
        v.setRemoteAdapter(list, items.build());
        v.setPendingIntentTemplate(list, PendingIntent.getActivity(c, 2,
                new Intent(c, DetailActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        v.setOnClickPendingIntent(R.id.head, PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(c, 0,
                new Intent(c, FreeWidget.class).setAction(REFRESH), PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(ids, v);
    }
}
