package com.gym.tracker;

import android.database.Cursor;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class TrainingWeek {
    final LocalDate monday;
    final Map<LocalDate,Map<String,Plans.Goal>> sessions = new java.util.TreeMap<>();
    final Map<LocalDate,List<Cardio.Item>> cardio = new LinkedHashMap<>();
    private final Plans plans;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM",Locale.forLanguageTag("ru"));

    TrainingWeek(Plans p, LocalDate selected) {
        plans = p;
        monday = selected.with(DayOfWeek.MONDAY);
        for (int i=0;i<7;i++) {
            LocalDate day = monday.plusDays(i);
            List<Cardio.Item> items = Cardio.load(p,day,0);
            cardio.put(day,items);
            if (!items.isEmpty()) sessions.put(day,new LinkedHashMap<>());
        }
        String query = "SELECT en.date,e.name,en.weight,en.reps,t.rest,t.step,t.kind FROM entry en "
                + "JOIN exercise e ON e.id=en.exercise_id LEFT JOIN target t ON t.id=en.slot "
                + "WHERE e.user_id=? AND en.date>=? AND en.date<? AND en.warm=0 ORDER BY en.date,en.id";
        try (Cursor c = p.sql.rawQuery(query,new String[]{p.user,monday.toString(),monday.plusDays(7).toString()})) {
            while (c.moveToNext()) {
                LocalDate date = LocalDate.parse(c.getString(0));
                Map<String,Plans.Goal> day = sessions.computeIfAbsent(date,k -> new LinkedHashMap<>());
                String name = c.getString(1);
                int reps = c.getInt(3);
                Plans.Goal g = day.get(name);
                if (g == null) {
                    g = new Plans.Goal();
                    g.name = name;
                    g.weight = c.getDouble(2);
                    g.lo = reps;
                    g.step = c.isNull(5) ? 2.5 : c.getDouble(5);
                    g.rest = c.isNull(4) ? p.prefs.getInt("rest",90) : c.getInt(4);
                    g.kind = c.isNull(6) ? 3 : c.getInt(6);
                    day.put(name,g);
                }
                g.lo = Math.min(g.lo,reps);
                g.hi = Math.max(g.hi,reps);
                g.series.add(new double[]{c.getDouble(2),reps});
                g.sets++;
            }
        }
    }

    String range() { return monday.format(DATE) + " – " + monday.plusDays(6).format(DATE); }

    String caption(LocalDate date) {
        List<String> groups = new ArrayList<>();
        for (String name : sessions.get(date).keySet()) {
            String muscle = Catalog.group(name);
            if (muscle != null && !groups.contains(muscle)) groups.add(muscle);
        }
        if (!cardio.get(date).isEmpty()) groups.add("Кардио");
        if (groups.isEmpty() || groups.size() > 3) return "Тренировка " + Plans.DAYS[date.getDayOfWeek().getValue()];
        return String.join(" + ",groups);
    }

    void save(String title, List<LocalDate> dates) {
        plans.sql.beginTransaction();
        try {
            for (LocalDate date : dates) {
                long id = plans.create(caption(date),date.getDayOfWeek().getValue(),title);
                for (Plans.Goal g : sessions.get(date).values()) plans.save(id,g);
                for (Cardio.Item item : cardio.get(date)) {
                    plans.sql.execSQL("INSERT INTO cardio(owner,routine,name,minutes,km) VALUES(?,?,?,?,?)",
                            new Object[]{plans.user,id,item.name,item.minutes,item.km});
                }
            }
            plans.sql.setTransactionSuccessful();
        } finally {
            plans.sql.endTransaction();
        }
    }
}
