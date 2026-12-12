package com.gym.tracker;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.widget.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static com.gym.tracker.Panel.*;

final class Cardio {
    static final String[] TYPES = {"Бег","Ходьба","Велосипед","Беговая дорожка","Эллипс","Велотренажёр","Гребля","Плавание","Степпер","Скакалка","Другое"};
    final Context ctx;
    final Plans p;
    final Runnable reload;

    static void schema(SQLiteDatabase sql) {
        sql.execSQL("CREATE TABLE cardio(id INTEGER PRIMARY KEY AUTOINCREMENT,owner INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,"
                + "date TEXT,routine INTEGER REFERENCES routine(id) ON DELETE CASCADE,source INTEGER,started INTEGER NOT NULL DEFAULT 0,"
                + "name TEXT NOT NULL,minutes INTEGER NOT NULL CHECK(minutes BETWEEN 1 AND 1440),km REAL NOT NULL DEFAULT 0,note TEXT NOT NULL DEFAULT '',"
                + "CHECK((date IS NULL) != (routine IS NULL)))");
        sql.execSQL("CREATE INDEX cardio_days ON cardio(owner,date,routine)");
        sql.execSQL("CREATE VIEW workout_days AS SELECT e.user_id AS owner,en.date AS day FROM entry en JOIN exercise e ON e.id=en.exercise_id "
                + "UNION SELECT owner,date FROM cardio WHERE date IS NOT NULL");
    }

    Cardio(Context c, Runnable changed) {
        ctx = c;
        p = new Plans(c);
        reload = changed;
    }

    static final class Item {
        long id,source;
        int minutes;
        double km;
        String name,note,date;

        String label() {
            return name + " · " + minutes + " мин" + (km > 0 ? " · " + Coach.kg(km) + " км" : "");
        }
    }

    static List<Item> load(Plans p, LocalDate day, long routine) {
        List<Item> out = new ArrayList<>();
        String where = day == null ? "routine=?" : "date=?";
        try (Cursor c = p.sql.rawQuery("SELECT id,name,minutes,km,note,source,date FROM cardio WHERE owner=? AND " + where + " ORDER BY id",
                new String[]{p.user,day == null ? ""+routine : day.toString()})) {
            while (c.moveToNext()) {
                Item item = new Item();
                item.id = c.getLong(0);
                item.name = c.getString(1);
                item.minutes = c.getInt(2);
                item.km = c.getDouble(3);
                item.note = c.getString(4);
                item.source = c.getLong(5);
                item.date = c.getString(6);
                out.add(item);
            }
        }
        return out;
    }

    void form(LocalDate date, long routine, Item old) {
        boolean plan = date == null;
        if (!plan && date.isAfter(LocalDate.now())) {
            Toast.makeText(ctx,"Будущую тренировку можно добавить в программу",Toast.LENGTH_SHORT).show();
            return;
        }
        boolean edit = old != null && (plan || old.date != null);
        Panel a = new Panel(ctx);
        Spinner type = a.choice("Вид нагрузки",TYPES,old == null ? 0 : Math.max(0,Arrays.asList(TYPES).indexOf(old.name)));
        EditText mins = a.field("Время, мин",old == null ? "" : ""+old.minutes,true);
        EditText dist = a.field("Дистанция, км · необязательно",old == null || old.km == 0 ? "" : Coach.kg(old.km).replace(',','.'),true);
        EditText note = a.field("Заметка · необязательно",old == null ? "" : old.note,false);
        a.button(plan ? "Сохранить в плане" : edit ? "Сохранить" : "Записать кардио", () -> {
            int minutes;
            double km;
            try {
                minutes = Integer.parseInt(value(mins));
                if (minutes < 1 || minutes > 1440) throw new NumberFormatException();
            } catch (NumberFormatException ex) { mins.setError("От 1 до 1440 минут"); return; }
            try {
                km = value(dist).isEmpty() ? 0 : number(dist);
                if (!Double.isFinite(km) || km < 0 || km > 5000) throw new NumberFormatException();
            } catch (NumberFormatException ex) { dist.setError("Проверьте дистанцию"); return; }
            ContentValues v = new ContentValues();
            v.put("owner",p.user);
            v.put("name",type.getSelectedItem().toString());
            v.put("minutes",minutes);
            v.put("km",km);
            v.put("note",value(note));
            if (plan) v.put("routine",routine);
            else {
                v.put("date",date.toString());
                if (!edit) {
                    v.put("started",date.equals(LocalDate.now()) ? p.start() : 0);
                    if (old != null) v.put("source",old.id);
                }
            }
            if (edit) p.sql.update("cardio",v,"owner=? AND id=?",new String[]{p.user,""+old.id});
            else p.sql.insertOrThrow("cardio",null,v);
            a.close();
            reload.run();
        });
        if (edit) a.button(plan ? "Убрать из плана" : "Удалить запись", () ->
                Ui.confirm(ctx, "Удалить «" + old.label() + "»?", () -> {
                    p.sql.delete("cardio","owner=? AND id=?",new String[]{p.user,""+old.id});
                    a.close();
                    reload.run();
                }));
        a.show(plan ? "Кардио в программе" : "Кардио · " + Coach.day(date.toString()));
    }

    boolean bind(LinearLayout box,LocalDate day,Plans.Day selected) {
        box.removeAllViews();
        List<Item> logged = load(p,day,0);
        if (selected != null) for (Item item : load(p,null,selected.id)) {
            boolean done = false;
            for (Item actual : logged) if (actual.source == item.id) done = true;
            if (!done) action(box,"План · " + item.label(),() -> form(day,0,item));
        }
        for (Item item : logged) {
            action(box,"✓  " + item.label() + (item.note.isEmpty() ? "" : "\n" + item.note), () -> form(day,0,item));
        }
        return box.getChildCount() != 0;
    }

    void stats(LinearLayout box, LocalDate from) {
        String[] args = {p.user,from.toString()};
        try (Cursor c = p.sql.rawQuery("SELECT COUNT(*),SUM(minutes),SUM(km) FROM cardio WHERE owner=? AND date>=?",args)) {
            c.moveToFirst();
            if (c.getInt(0) == 0) return;
            String summary = c.getInt(1) + " мин  ·  " + Coach.kg(c.getDouble(2)) + " км";
            action(box,"Кардио  ·  " + summary, () -> {
                Panel a = new Panel(ctx);
                label(a.box,summary);
                try (Cursor rows = p.sql.rawQuery("SELECT date,name,minutes,km,note FROM cardio WHERE owner=? AND date>=? ORDER BY date DESC,id DESC",args)) {
                    while (rows.moveToNext()) {
                        double km = rows.getDouble(3);
                        label(a.box,Coach.day(rows.getString(0)) + " · " + rows.getString(1) + "\n" + rows.getInt(2) + " мин"
                                + (km > 0 ? " · " + Coach.kg(km) + " км · " + Coach.kg(km*60/rows.getInt(2)) + " км/ч" : "")
                                + (rows.getString(4).isEmpty() ? "" : "\n" + rows.getString(4)));
                    }
                }
                a.show("Кардио за период");
            });
        }
    }
}
