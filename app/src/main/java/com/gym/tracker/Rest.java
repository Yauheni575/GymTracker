package com.gym.tracker;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.time.LocalDate;

public final class Rest extends BroadcastReceiver {
    private static PendingIntent alarm(Context c) {
        return PendingIntent.getBroadcast(c, 62, new Intent(c, Rest.class), PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancel(Context c) {
        new Plans(c).prefs.edit().putLong("end", 0).apply();
        c.getSystemService(AlarmManager.class).cancel(alarm(c));
        c.getSystemService(NotificationManager.class).cancel(62);
    }

    static void after(Activity a, String date, String name) {
        if (!date.equals(LocalDate.now().toString())) return;
        Plans p = new Plans(a);
        a.getWindow().getDecorView().performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        if (!p.enabled("timer")) return;
        Plans.Goal g = p.goal(name, date);
        int seconds = g == null ? p.prefs.getInt("rest", 90) : g.rest;
        if (seconds <= 0) { cancel(a); return; }
        if (Build.VERSION.SDK_INT >= 33 && !p.prefs.getBoolean("asked", false) &&
                a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0) {
            p.prefs.edit().putBoolean("asked",true).apply();
            a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 62);
        }
        schedule(a, System.currentTimeMillis() + seconds * 1000L);
    }

    private static void schedule(Context c, long end) {
        cancel(c);
        if (end <= System.currentTimeMillis()) return;
        new Plans(c).prefs.edit().putLong("end",end).apply();
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, alarm(c));
    }

    @Override public void onReceive(Context c, Intent i) {
        Plans p = new Plans(c);
        long end = p.prefs.getLong("end",0);
        if (end <= 0 || System.currentTimeMillis() < end) return;
        cancel(c);
        if (System.currentTimeMillis() - end > 60000) return;
        NotificationManager m = c.getSystemService(NotificationManager.class);
        NotificationChannel n = new NotificationChannel("rest","Отдых", NotificationManager.IMPORTANCE_HIGH);
        n.enableVibration(true);
        m.createNotificationChannel(n);
        if (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == 0) {
            PendingIntent open = PendingIntent.getActivity(c, 62, new Intent(c, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
            m.notify(62, new Notification.Builder(c, "rest").setSmallIcon(R.drawable.ic_workouts)
                    .setContentTitle("Отдых завершён").setContentIntent(open).setAutoCancel(true).build());
        } else c.getSystemService(Vibrator.class).vibrate(VibrationEffect.createOneShot(250, -1));
    }

    static void bind(LinearLayout box) {
        Context c = box.getContext();
        Plans p = new Plans(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(android.view.Gravity.CENTER);
        TextView value = Panel.label(box, "");
        for (int delta : new int[]{-15,15,0}) {
            Button b = Panel.action(box, delta == 0 ? "Стоп" : delta < 0 ? "−15" : "+15", () -> {
                if (delta == 0) cancel(c);
                else schedule(c, p.prefs.getLong("end",0) + delta * 1000L);
            });
            b.setMinWidth(0);
            b.setMinimumWidth(0);
        }
        box.post(new Runnable() {
            @Override public void run() {
                if (!box.isAttachedToWindow()) return;
                long end = p.prefs.getLong("end",0);
                long left = end - System.currentTimeMillis();
                box.setVisibility(left > 0 ? View.VISIBLE : View.GONE);
                if (left > 0) value.setText("Отдых  " + Plans.elapsed(left + 999) + "  ");
                else if (end > 0) new Rest().onReceive(c,null);
                box.postDelayed(this, 500);
            }
        });
    }
}
