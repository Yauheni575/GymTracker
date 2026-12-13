package com.gym.tracker;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
import static com.gym.tracker.Panel.*;

final class Analytics {
    final Context ctx;
    final Plans p;
    final LocalDate now = LocalDate.now();

    Analytics(Context ctx) {
        this.ctx = ctx;
        p = new Plans(ctx);
    }

    void body(Runnable choose) {
        Panel a = new Panel(ctx);
        String[] parts = {"Грудь","Талия","Рука","Бедро"};
        List<EditText> fields = new ArrayList<>();
        for (String part : parts) fields.add(a.field(part + ", см","",true));
        a.button("Сохранить за сегодня", () -> {
            List<String> values = new ArrayList<>();
            try {
                for (int i=0;i<parts.length;i++) {
                    if (value(fields.get(i)).isEmpty()) continue;
                    double n = number(fields.get(i));
                    if (n <= 0 || n > 400) throw new NumberFormatException();
                    values.add(parts[i] + " " + Coach.kg(n));
                }
                if (values.isEmpty()) throw new NumberFormatException();
                String key = "body:" + now + " " + java.time.LocalTime.now().withNano(0);
                p.prefs.edit().putString(key,String.join(" · ",values)).apply();
                a.close();
                body(choose);
            } catch (NumberFormatException e) { a.error("Проверьте замеры в сантиметрах"); }
        });
        if (!p.prefs.contains("photo:" + now)) a.button("Прикрепить фото за сегодня", () -> { a.close(); choose.run(); });
        label(a.box, "Фото остаются в вашей галерее. Приложение хранит только ссылку на выбранный снимок.");
        List<String> keys = new ArrayList<>(p.prefs.getAll().keySet());
        keys.sort(Collections.reverseOrder());
        for (String key : keys) {
            if (key.startsWith("body:")) label(a.box, key.substring(5) + "\n" + p.prefs.getString(key,""));
            if (key.startsWith("photo:")) a.button("Фото · " + key.substring(6), () -> {
                try {
                    Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(p.prefs.getString(key,"")),"image/*");
                    ctx.startActivity(view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (RuntimeException e) { a.error("Снимок недоступен"); }
            });
        }
        a.show("Замеры и фото");
    }

    void show() {
        Panel a = new Panel(ctx);
        Map<String,Integer> activity = new HashMap<>();
        Map<String,Integer> sets = new TreeMap<>();
        Set<String> main = new HashSet<>(), secondary = new HashSet<>();
        Map<String,Double> best = new TreeMap<>();
        Map<String,Integer> reps = new HashMap<>();
        double month = 0, prev = 0;
        LocalDate first = now.withDayOfMonth(1);
        try (Cursor c = p.sql.rawQuery("SELECT e.name,en.date,en.weight,en.reps FROM entry en JOIN exercise e ON e.id=en.exercise_id WHERE e.user_id=? AND en.warm=0",new String[]{p.user})) {
            while (c.moveToNext()) {
                String name = c.getString(0);
                LocalDate date = LocalDate.parse(c.getString(1));
                double w = c.getDouble(2);
                int r = c.getInt(3);
                activity.merge(date.toString(),1,Integer::sum);
                if (w > best.getOrDefault(name,-1.0) || (w == best.get(name) && r > reps.get(name))) {
                    best.put(name,w);
                    reps.put(name,r);
                }
                if (!date.isBefore(first)) month += w*r;
                else if (!date.isBefore(first.minusMonths(1))) prev += w*r;
                if (date.isBefore(now.minusDays(6))) continue;
                main.addAll(Catalog.primary(name));
                secondary.addAll(Catalog.secondary(name));
                String group = Catalog.group(name);
                sets.merge(group == null ? "Другие" : group,1,Integer::sum);
            }
        }
        try (Cursor c = p.sql.rawQuery("SELECT date,COUNT(*) FROM cardio WHERE owner=? AND date IS NOT NULL GROUP BY date",new String[]{p.user})) {
            while (c.moveToNext()) activity.merge(c.getString(0),c.getInt(1),Integer::sum);
        }
        label(a.box,"За месяц  " + Coach.kg(month) + " кг\nЗа прошлый месяц  " + Coach.kg(prev) + " кг");
        label(a.box,"Активность · последние 12 недель");
        for (int i=0;i<7;i++) {
            LinearLayout row = new LinearLayout(ctx);
            a.box.addView(row);
            for (int j=0;j<12;j++) {
                LocalDate day = now.minusDays(83 - j*7 - i);
                int count = activity.getOrDefault(day.toString(),0);
                TextView cell = new TextView(ctx);
                cell.setBackgroundColor(Palette.color(ctx, count == 0 ? Palette.SURFACE_HIGHEST : count < 10 ? Palette.PRIMARY_CONTAINER : Palette.PRIMARY));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,a.dp(17),1);
                lp.setMargins(3,3,3,3);
                cell.setContentDescription(Coach.day(day.toString()) + " · " + count);
                cell.setOnClickListener(v -> a.error(cell.getContentDescription().toString()));
                row.addView(cell,lp);
            }
        }
        label(a.box,"Мышцы за 7 дней");
        MuscleMapView map = new MuscleMapView(ctx,null);
        map.setMuscles(main,secondary);
        a.box.addView(map,-1,a.dp(210));
        if (p.enabled("volume")) for (String group : sets.keySet()) label(a.box,group + " · " + sets.get(group) + " подх.");
        label(a.box,"Достижения · " + activity.size() + " дней в зале");
        for (int n : new int[]{1,10,25,50,100,250}) if (activity.size() >= n) label(a.box,"★  " + n + " " + Coach.plural(n,"тренировка","тренировки","тренировок"));
        label(a.box,"Личные рекорды");
        for (String name : best.keySet()) label(a.box,name + "   " + Coach.set(best.get(name),reps.get(name)));
        a.show("Прогресс");
    }
}
