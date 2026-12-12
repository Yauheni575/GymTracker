package com.gym.tracker;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class GymWidget extends AppWidgetProvider {
    static void refresh(Context ctx) {
        AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
        int[] ids = manager.getAppWidgetIds(new ComponentName(ctx,GymWidget.class));
        if (ids.length > 0) new GymWidget().onUpdate(ctx,manager,ids);
    }

    @Override public void onUpdate(Context ctx, AppWidgetManager manager, int[] ids) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(),R.layout.gym_widget);
        Plans p = new Plans(ctx);
        String message = "Открыть дневник";
        if (p.db.userId() > 0 && p.db.hasProfile()) {
            Plans.Day day = p.current();
            message = (day == null ? "Открыть дневник" : day.title) + "\nЗа неделю  " + p.db.workoutsThisWeek() + " / " + p.db.person().perWeek;
        }
        v.setTextViewText(R.id.widget_text,"GymTracker\n" + message);
        Intent open = new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        v.setOnClickPendingIntent(R.id.widget_text, PendingIntent.getActivity(ctx,77,open,PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(ids,v);
    }
}
