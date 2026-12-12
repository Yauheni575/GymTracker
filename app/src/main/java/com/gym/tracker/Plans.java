package com.gym.tracker;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class Plans {
    final Db db;
    final SQLiteDatabase sql;
    final SharedPreferences prefs;
    final String user;
    static final String[] MODES = {"Свободные тренировки", "Моя программа", "С тренером · только статистика"};
    static final String[] DAYS = {"По очереди", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};

    static void schema(SQLiteDatabase s) {
        s.execSQL("ALTER TABLE exercise ADD COLUMN archived INTEGER NOT NULL DEFAULT 0");
        s.execSQL("ALTER TABLE entry ADD COLUMN warm INTEGER NOT NULL DEFAULT 0");
        s.execSQL("ALTER TABLE entry ADD COLUMN rir INTEGER NOT NULL DEFAULT -1");
        s.execSQL("ALTER TABLE entry ADD COLUMN note TEXT NOT NULL DEFAULT ''");
        s.execSQL("ALTER TABLE entry ADD COLUMN slot INTEGER NOT NULL DEFAULT 0");
        s.execSQL("ALTER TABLE entry ADD COLUMN started INTEGER NOT NULL DEFAULT 0");
        s.execSQL("ALTER TABLE food ADD COLUMN meal INTEGER NOT NULL DEFAULT 0");
        s.execSQL("CREATE TABLE routine(id INTEGER PRIMARY KEY AUTOINCREMENT, owner INTEGER REFERENCES users(id) ON DELETE CASCADE,title TEXT,weekday INTEGER,hidden INTEGER DEFAULT 0)");
        s.execSQL("CREATE TABLE target(id INTEGER PRIMARY KEY AUTOINCREMENT, routine INTEGER REFERENCES routine(id) ON DELETE CASCADE, name TEXT, sets INTEGER, lo INTEGER, hi INTEGER, weight REAL, step REAL, rest INTEGER, kind INTEGER, UNIQUE(routine,name))");
        s.execSQL("CREATE INDEX entry_slot ON entry(slot,date,started)");
    }

    static final String DEFAULT = "Моя программа";

    static void librarySchema(SQLiteDatabase s) {
        Cardio.schema(s);
        s.execSQL("ALTER TABLE routine ADD COLUMN program TEXT NOT NULL DEFAULT 'Моя программа'");
        s.execSQL("CREATE INDEX routine_library ON routine(owner,program,hidden)");
        s.execSQL("CREATE TABLE planned_set(target_id INTEGER NOT NULL REFERENCES target(id) ON DELETE CASCADE, position INTEGER NOT NULL, weight REAL NOT NULL, reps INTEGER NOT NULL, PRIMARY KEY(target_id,position))");
    }

    Plans(Context ctx) {
        db = Db.get(ctx);
        sql = db.getWritableDatabase();
        user = String.valueOf(db.userId());
        prefs = ctx.getSharedPreferences("gym3_" + user, Context.MODE_PRIVATE);
    }

    int mode() { return prefs.getInt("mode", 0); }
    long start() { return prefs.getLong("started", 0); }
    boolean enabled(String key) { return prefs.getBoolean(key, true); }

    static final class Day {
        long id;
        String title;
        int weekday;
        String label() { return title + " · " + DAYS[weekday]; }
    }

    static final class Goal {
        long id;
        String name;
        int sets, lo, hi, rest, kind;
        double weight, step;
        final List<double[]> series = new ArrayList<>();

        String sequence() {
            List<String> values = new ArrayList<>();
            for (double[] s : series) values.add(Coach.shortSet(s[0],(int)s[1]));
            return String.join("  ·  ", values);
        }

        String label() {
            if (!series.isEmpty()) return sequence() + "  ·  " + rest + " с";
            return sets + " × " + lo + (hi == lo ? "" : "–" + hi)
                    + (weight < 0 ? "" : " · " + Coach.kg(weight) + " кг") + " · " + rest + " с";
        }
    }

    String group() { return prefs.getString("program",DEFAULT); }

    List<String> programs() {
        List<String> result = new ArrayList<>();
        try (Cursor c = sql.rawQuery("SELECT program FROM routine WHERE owner=? AND hidden=0 GROUP BY program ORDER BY MAX(id) DESC",new String[]{user})) {
            while (c.moveToNext()) result.add(c.getString(0));
        }
        return result;
    }

    String available(String title) {
        java.util.Set<String> used = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try (Cursor c = sql.rawQuery("SELECT DISTINCT program FROM routine WHERE owner=?",new String[]{user})) {
            while (c.moveToNext()) used.add(c.getString(0));
        }
        String name = title;
        for (int i = 2; used.contains(name); i++) name = title + " (" + i + ")";
        return name;
    }

    void activate(String name) {
        prefs.edit().putString("program",name).remove("day").remove("picked")
                .putInt("mode",mode() == 2 ? 2 : 1).apply();
    }

    List<Day> days() { return days(group()); }

    List<Day> days(String program) {
        List<Day> out = new ArrayList<>();
        try (Cursor c = sql.rawQuery("SELECT id,title,weekday FROM routine WHERE owner=? AND hidden=0 AND program=? ORDER BY weekday,id", new String[]{user,program})) {
            while (c.moveToNext()) {
                Day d = new Day();
                d.id = c.getLong(0);
                d.title = c.getString(1);
                d.weekday = c.getInt(2);
                out.add(d);
            }
        }
        return out;
    }

    Day current() {
        if (mode() == 0) return null;
        long choice = prefs.getLong("day", -1);
        LocalDate now = LocalDate.now();
        boolean manual = start() != 0 || now.toString().equals(prefs.getString("picked", ""));
        Day cycle = null, scheduled = null;
        for (Day d : days()) {
            if (manual && d.id == choice) return d;
            if (d.weekday == now.getDayOfWeek().getValue() && scheduled == null) scheduled = d;
            if (d.weekday == 0 && (cycle == null || d.id == choice)) cycle = d;
        }
        if (manual && choice == 0) return null;
        return scheduled != null ? scheduled : cycle;
    }

    void select(long id) {
        prefs.edit().putLong("day", id).putString("picked", LocalDate.now().toString())
                .putInt("mode", mode() == 2 ? 2 : 1).apply();
    }

    long create(String title, int weekday) {
        return create(title,weekday,group());
    }

    long create(String title, int weekday, String program) {
        ContentValues v = new ContentValues();
        v.put("owner", user);
        v.put("program",program);
        v.put("title", title);
        v.put("weekday", weekday);
        return sql.insertOrThrow("routine", null, v);
    }

    List<Goal> goals(Day d) {
        List<Goal> out = new ArrayList<>();
        if (d == null) return out;
        try (Cursor c = sql.rawQuery("SELECT id,name,sets,lo,hi,weight,step,rest,kind FROM target WHERE routine=? ORDER BY id", new String[]{"" + d.id})) {
            while (c.moveToNext()) {
                Goal g = new Goal();
                g.id = c.getLong(0);
                g.name = c.getString(1);
                g.sets = c.getInt(2);
                g.lo = c.getInt(3);
                g.hi = c.getInt(4);
                g.weight = c.getDouble(5);
                g.step = c.getDouble(6);
                g.rest = c.getInt(7);
                g.kind = c.getInt(8);
                out.add(g);
            }
        }
        java.util.Map<Long,Goal> byId = new java.util.HashMap<>();
        for (Goal g : out) byId.put(g.id,g);
        try (Cursor c = sql.rawQuery("SELECT s.target_id,s.weight,s.reps FROM planned_set s JOIN target t ON t.id=s.target_id WHERE t.routine=? ORDER BY s.target_id,s.position",new String[]{""+d.id})) {
            while (c.moveToNext()) {
                Goal g = byId.get(c.getLong(0));
                if (g != null) g.series.add(new double[]{c.getDouble(1),c.getInt(2)});
            }
        }
        return out;
    }

    Goal goal(String name, String date) {
        if (LocalDate.now().toString().equals(date)) {
            for (Goal g : goals(current())) if (name.equals(g.name)) return g;
        }
        return null;
    }

    void save(long day, Goal g) {
        long id = db.exerciseId(g.name);
        if (id < 0) id = db.addExercise(g.name);
        sql.execSQL("UPDATE exercise SET archived=0 WHERE id=?", new Object[]{id});
        ContentValues v = new ContentValues();
        v.put("routine", day);
        v.put("name", g.name);
        v.put("sets", g.sets);
        v.put("lo", g.lo);
        v.put("hi", g.hi);
        v.put("weight", g.weight);
        v.put("step", g.step);
        v.put("rest", g.rest);
        v.put("kind", g.kind);
        if (g.id > 0) sql.update("target", v, "id=?", new String[]{"" + g.id});
        else {
            long target = sql.insertOrThrow("target", null, v);
            int i = 0;
            for (double[] set : g.series) {
                sql.execSQL("INSERT INTO planned_set(target_id,position,weight,reps) VALUES(?,?,?,?)",new Object[]{target,i++,set[0],(int)set[1]});
            }
        }
    }

    List<double[]> latest(Goal g) {
        List<double[]> rows = new ArrayList<>();
        String last = "";
        try (Cursor c = sql.rawQuery("SELECT date,started,weight,reps,rir FROM entry WHERE slot=? AND warm=0 ORDER BY date DESC,started DESC,id", new String[]{"" + g.id})) {
            while (c.moveToNext()) {
                String key = c.getString(0) + "/" + c.getLong(1);
                if (!rows.isEmpty() && !key.equals(last)) break;
                last = key;
                rows.add(new double[]{c.getDouble(2), c.getInt(3), c.getInt(4)});
            }
        }
        return rows;
    }

    double[] previous(Goal g, double[] fallback) {
        if (g == null) return fallback;
        if (!g.series.isEmpty()) {
            long done = android.database.DatabaseUtils.longForQuery(sql,
                    "SELECT COUNT(*) FROM entry WHERE slot=? AND warm=0 AND date=? AND started=?",
                    new String[]{""+g.id,LocalDate.now().toString(),""+start()});
            if (done < g.series.size()) return g.series.get((int)done);
        }
        List<double[]> work = latest(g);
        if (!work.isEmpty()) return work.get(work.size() - 1);
        return g.weight < 0 ? null : new double[]{g.weight, g.lo};
    }

    long record(long exercise, String name, String date, double[] set, String note) {
        if (LocalDate.parse(date).isAfter(LocalDate.now())) return -1;
        Goal goal = goal(name, date);
        ContentValues v = values(set, note);
        v.put("exercise_id", exercise);
        v.put("date", date);
        v.put("slot", goal == null ? 0 : goal.id);
        v.put("started", date.equals(LocalDate.now().toString()) ? start() : 0);
        return sql.insert("entry", null, v);
    }

    static ContentValues values(double[] set, String note) {
        ContentValues v = new ContentValues();
        v.put("weight", set[0]);
        v.put("reps", (int) set[1]);
        v.put("warm", set.length > 2 ? (int) set[2] : 0);
        v.put("rir", set.length > 3 ? (int) set[3] : -1);
        v.put("note", note);
        return v;
    }

    void begin() {
        Day d = current();
        prefs.edit().putLong("started", System.currentTimeMillis()).putLong("day", d == null ? 0 : d.id).apply();
    }

    String finish() {
        long t = start();
        Day d = current();
        long next = 0;
        if (d != null && d.weekday == 0) {
            for (Day item : days()) {
                if (item.weekday != 0) continue;
                if (next == 0) next = item.id;
                if (item.id > d.id) { next = item.id; break; }
            }
        }
        String report;
        long cardio = android.database.DatabaseUtils.longForQuery(sql,"SELECT COALESCE(SUM(minutes),0) FROM cardio WHERE owner=? AND started=? AND date IS NOT NULL",new String[]{user,""+t});
        try (Cursor c = sql.rawQuery("SELECT COUNT(DISTINCT exercise_id),COUNT(*),SUM(weight*reps) FROM entry WHERE started=? AND warm=0 AND exercise_id IN (SELECT id FROM exercise WHERE user_id=?)", new String[]{"" + t,user})) {
            c.moveToFirst();
            report = elapsed(System.currentTimeMillis() - t) + "   ·   " + c.getInt(0) + " упр.\n"
                    + c.getInt(1) + " рабочих подходов   ·   " + Coach.kg(c.getDouble(2)) + " кг";
            if (cardio > 0) report += "\nКардио · " + cardio + " мин";
            if (cardio == 0 && c.getInt(1) == 0 && d != null) next = d.id;
        }
        prefs.edit().putLong("day", next).putLong("started", 0).putString("report", report)
                .putString("picked", LocalDate.now().toString()).apply();
        return report;
    }

    static String elapsed(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }
}
