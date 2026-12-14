package com.gym.tracker;

import android.content.Context;
import android.app.Activity;
import android.view.LayoutInflater;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import android.database.Cursor;
import android.widget.*;
import java.util.*;
import static com.gym.tracker.Panel.*;

final class ProgramUi {
    final Context ctx;
    final Plans p;
    final Runnable reload;

    ProgramUi(Context ctx, Runnable reload) {
        this.ctx = ctx;
        p = new Plans(ctx);
        this.reload = reload;
    }

    void welcome() {
        Panel a = new Panel(ctx);
        a.button("У меня своя программа", () -> { a.close(); create(); });
        a.button("Выбрать готовую", () -> { a.close(); presets(); });
        a.button("Свободные тренировки", a::close);
        a.button("С тренером · только статистика", () -> {
            p.prefs.edit().putInt("mode",2).apply();
            a.close();
            reload.run();
        });
        a.show("Как вы тренируетесь?");
    }

    private void suggest(LinearLayout box) {
        Map<String,Map<String,Plans.Goal>> history = new LinkedHashMap<>();
        try (Cursor c = p.sql.rawQuery("SELECT en.date,e.name,COUNT(*),MIN(en.reps),MAX(en.reps),MAX(en.weight) FROM entry en JOIN exercise e ON e.id=en.exercise_id WHERE e.user_id=? AND en.warm=0 AND e.archived=0 AND en.date>=? GROUP BY en.date,e.name ORDER BY en.date DESC,MIN(en.id)",
                new String[]{p.user,java.time.LocalDate.now().minusMonths(2).toString()})) {
            while (c.moveToNext()) {
                Plans.Goal g = new Plans.Goal();
                g.name = c.getString(1);
                g.sets = c.getInt(2);
                g.lo = c.getInt(3);
                g.hi = c.getInt(4);
                g.weight = c.getDouble(5);
                g.kind = 3;
                g.rest = p.prefs.getInt("rest",90);
                g.step = 2.5;
                history.computeIfAbsent(c.getString(0), k -> new LinkedHashMap<>()).put(g.name,g);
            }
        }
        Set<Set<String>> seen = new HashSet<>();
        for (Map<String,Plans.Goal> items : history.values()) {
            if (items.size() < 2 || seen.add(items.keySet())) continue;
            action(box,"Повторяющиеся тренировки · создать шаблон", () -> {
                Panel a = new Panel(ctx);
                EditText title = a.field("Название","Мой план",false);
                for (Plans.Goal g : items.values()) label(a.box,g.name + " · " + g.label());
                a.button("Создать и выбрать", () -> {
                    if (value(title).isEmpty()) return;
                    long id = p.create(value(title),0);
                    for (Plans.Goal g : items.values()) p.save(id,g);
                    p.select(id);
                    a.close();
                    reload.run();
                });
                a.show("Шаблон из истории");
            });
            break;
        }
    }

    void header(LinearLayout box, boolean home) {
        box.removeAllViews();
        Plans.Day d = p.current();
        String title = d == null ? p.mode() == 0 ? "Свободная тренировка" : "Нет плана на сегодня" : d.title;
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        box.addView(row);
        TextView name = label(row,title);
        if (p.mode() != 0 && !p.group().equals(Plans.DEFAULT)) {
            android.text.SpannableString caption = new android.text.SpannableString(title + "\n" + p.group());
            caption.setSpan(new android.text.style.RelativeSizeSpan(0.75f),title.length()+1,caption.length(),0);
            caption.setSpan(new android.text.style.ForegroundColorSpan(Palette.color(ctx, Palette.ON_SURFACE_VARIANT)),title.length()+1,caption.length(),0);
            name.setText(caption);
        }
        name.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setTextSize(17);
        TextView change = label(row,"Программа  ›");
        change.setTextColor(Palette.color(ctx, R.attr.gymProgramText));
        change.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        change.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        change.setMinHeight(Math.round(48 * ctx.getResources().getDisplayMetrics().density));
        change.setPadding(Math.round(10 * ctx.getResources().getDisplayMetrics().density),0,0,0);
        row.setOnClickListener(v -> menu());
        row.setBackgroundResource(R.drawable.bg_program_press);
        if (p.start() == 0) {
            primary(box, "Начать тренировку", () -> {
                p.begin();
                reload.run();
                if (home) ((MainActivity) ctx).gym();
            });
        } else {
            Button end = primary(box, "Завершить", () -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                    .setTitle("Завершить тренировку?").setNegativeButton("Продолжить", null)
                    .setPositiveButton("Завершить", (dialog, i) -> {
                        Rest.cancel(ctx);
                        String report = p.finish();
                        reload.run();
                        new com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx).setTitle("Итоги тренировки")
                                .setMessage(report).setPositiveButton("Готово", null).show();
                    }).show());
            end.post(new Runnable() {
                @Override public void run() {
                    if (!end.isAttachedToWindow() || p.start() == 0) return;
                    end.setText("Завершить  ·  " + Plans.elapsed(System.currentTimeMillis() - p.start()));
                    end.postDelayed(this, 1000);
                }
            });
        }
        if (home) {
            if (p.mode() == 0 && p.start() == 0 && p.enabled("suggest")) suggest(box);
        }
    }

    private Button primary(LinearLayout box, String text, Runnable click) {
        com.google.android.material.button.MaterialButton b = new com.google.android.material.button.MaterialButton(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> click.run());
        box.addView(b,new LinearLayout.LayoutParams(-1,-2));
        return b;
    }

    void menu() {
        new LibraryUi(this).menu();
    }

    void settings() {
        Panel a = new Panel(ctx);
        label(a.box, "Тема оформления").setTypeface(null, android.graphics.Typeface.BOLD);
        MaterialButtonToggleGroup themes = (MaterialButtonToggleGroup) LayoutInflater.from(ctx)
                .inflate(R.layout.settings_theme, a.box, false);
        themes.check(Palette.isBeige(ctx) ? R.id.beige_theme : R.id.blue_theme);
        a.box.addView(themes);
        MaterialSwitch motion = option(a, "Анимация упражнений", Palette.animateExercises(ctx));
        label(a.box, "Тренировки и подсказки").setTypeface(null, android.graphics.Typeface.BOLD);
        Spinner mode = a.choice("Режим", Plans.MODES, p.mode());
        mode.setEnabled(p.start() == 0);
        if (!mode.isEnabled()) label(a.box, "Режим можно изменить после завершения тренировки.");
        String[] keys = {"weights","reps","volume","nutrition","recovery","timer","suggest"};
        String[] titles = {"Советы по весу", "Советы по повторениям", "Объём тренировки", "Подсказки по питанию", "Учёт запаса повторов", "Автотаймер отдыха", "Предлагать шаблоны из истории"};
        List<MaterialSwitch> boxes = new ArrayList<>();
        for (int i = 0; i < keys.length; i++) {
            boxes.add(option(a, titles[i], p.enabled(keys[i])));
        }
        EditText rest = a.field("Отдых по умолчанию, сек", "" + p.prefs.getInt("rest", 90), true);
        rest.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(a.box);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(ctx)
                .setTitle("Настройки").setView(scroll).setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", null).show();
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                int s = Integer.parseInt(value(rest));
                if (s < 0 || s > 3600) throw new NumberFormatException();
                android.content.SharedPreferences.Editor e = p.prefs.edit().putInt("mode", mode.getSelectedItemPosition()).putInt("rest", s);
                for (int i = 0; i < keys.length; i++) e.putBoolean(keys[i], boxes.get(i).isChecked());
                e.apply();
                if (!p.enabled("timer")) Rest.cancel(ctx);
                Palette.setAnimateExercises(ctx, motion.isChecked());
                boolean beige = themes.getCheckedButtonId() == R.id.beige_theme;
                dialog.dismiss();
                if (beige != Palette.isBeige(ctx)) Palette.select((Activity) ctx, beige);
                else reload.run();
            } catch (NumberFormatException ex) {
                rest.requestFocus();
                rest.setError("Укажите 0–3600 секунд");
            }
        });
    }

    private MaterialSwitch option(Panel panel, String title, boolean checked) {
        MaterialSwitch toggle = new MaterialSwitch(ctx);
        toggle.setText(title);
        toggle.setChecked(checked);
        toggle.setMinHeight(panel.dp(48));
        toggle.setSwitchPadding(panel.dp(10));
        panel.box.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        return toggle;
    }

    void create() {
        Panel a = new Panel(ctx);
        EditText title = a.field("Название", "", false);
        Spinner day = a.choice("Расписание", Plans.DAYS, 0);
        a.button("Создать", () -> {
            if (value(title).isEmpty()) { title.setError("Введите название"); return; }
            long id = p.create(value(title), day.getSelectedItemPosition());
            p.select(id);
            a.close();
            reload.run();
            edit(p.current());
        });
        a.show("Новая тренировка");
    }

    void edit(Plans.Day d) {
        Panel a = new Panel(ctx);
        a.button("Изменить название и расписание", () -> {
            a.close();
            Panel b = new Panel(ctx);
            EditText name = b.field("Название",d.title,false);
            Spinner schedule = b.choice("Расписание",Plans.DAYS,d.weekday);
            b.button("Сохранить", () -> {
                if (value(name).isEmpty()) return;
                d.title = value(name);
                d.weekday = schedule.getSelectedItemPosition();
                p.sql.execSQL("UPDATE routine SET title=?,weekday=? WHERE id=? AND owner=?",new Object[]{d.title,d.weekday,d.id,p.user});
                b.close();
                reload.run();
                edit(d);
            });
            b.show("Расписание");
        });
        a.button("Выбрать на сегодня", () -> { p.select(d.id); a.close(); reload.run(); });
        for (Plans.Goal g : p.goals(d)) {
            a.button(g.name + "\n" + g.label(), () -> { a.close(); goal(d, g); });
        }
        Cardio cardio = new Cardio(ctx,() -> { reload.run(); edit(d); });
        for (Cardio.Item item : Cardio.load(p,null,d.id)) {
            a.button(item.label(),() -> { a.close(); cardio.form(null,d.id,item); });
        }
        a.button("+ Кардио",() -> { a.close(); cardio.form(null,d.id,null); });
        a.button("+ Упражнение", () -> { a.close(); goal(d, new Plans.Goal()); });
        a.button("Скрыть день из расписания", () -> {
            p.sql.execSQL("UPDATE routine SET hidden=1 WHERE id=?", new Object[]{d.id});
            a.close();
            reload.run();
        });
        a.show(d.label());
    }

    void goal(Plans.Day d, Plans.Goal g) {
        Panel a = new Panel(ctx);
        boolean fresh = g.id == 0;
        AutoCompleteTextView name = new AutoCompleteTextView(ctx);
        Set<String> all = new TreeSet<>(p.db.exerciseNames());
        for (String[] ex : Catalog.find(Catalog.ALL, "")) all.add(ex[0]);
        name.setAdapter(new ArrayAdapter<>(ctx, android.R.layout.simple_dropdown_item_1line, new ArrayList<>(all)));
        name.setHint("Название упражнения");
        name.setThreshold(1);
        name.setText(g.name, false);
        name.setEnabled(fresh);
        name.setOnClickListener(v -> name.showDropDown());
        a.box.addView(name);
        Spinner kind = a.choice("Прогрессия", LoadRule.TYPES, g.kind);
        if (!g.series.isEmpty()) {
            List<EditText[]> rows = new ArrayList<>();
            for (double[] s : g.series) {
                label(a.box,"Подход " + (rows.size()+1));
                LinearLayout line = new LinearLayout(ctx);
                a.box.addView(line);
                EditText w = new EditText(ctx);
                EditText r = new EditText(ctx);
                w.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
                r.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                w.setText(Coach.kg(s[0]).replace(',','.'));
                r.setText(""+(int)s[1]);
                line.addView(w,new LinearLayout.LayoutParams(0,-2,1));
                label(line,"кг  ×  ");
                line.addView(r,new LinearLayout.LayoutParams(0,-2,1));
                label(line,"повт.");
                rows.add(new EditText[]{w,r});
            }
            EditText step = a.field("Шаг, кг",""+g.step,true);
            EditText rest = a.field("Отдых, сек",""+g.rest,true);
            a.button("Сохранить", () -> {
                List<double[]> values = new ArrayList<>();
                try {
                    g.lo = Integer.MAX_VALUE;
                    g.hi = 0;
                    for (EditText[] row : rows) {
                        double w = number(row[0]);
                        int reps = Integer.parseInt(value(row[1]));
                        if (w < 0 || w >= 1000 || reps < 1 || reps > 999) throw new NumberFormatException();
                        values.add(new double[]{w,reps});
                        g.lo = Math.min(g.lo,reps);
                        g.hi = Math.max(g.hi,reps);
                    }
                    g.kind = kind.getSelectedItemPosition();
                    g.step = number(step);
                    g.rest = Integer.parseInt(value(rest));
                    if (g.step <= 0 || g.step > 100 || g.rest < 0 || g.rest > 3600) throw new NumberFormatException();
                    g.weight = values.get(0)[0];
                } catch (NumberFormatException ex) { a.error("Проверьте значения подходов, шаг и отдых"); return; }
                p.sql.beginTransaction();
                try {
                    p.save(d.id,g);
                    for (int i=0;i<values.size();i++) {
                        double[] pair = values.get(i);
                        p.sql.execSQL("UPDATE planned_set SET weight=?,reps=? WHERE target_id=? AND position=?",new Object[]{pair[0],(int)pair[1],g.id,i});
                    }
                    p.sql.setTransactionSuccessful();
                } finally { p.sql.endTransaction(); }
                a.close();
                reload.run();
                edit(d);
            });
            a.button("Убрать из плана",() -> Ui.confirm(ctx,"Убрать «" + g.name + "» из плана?", () -> {
                p.sql.delete("target","id=?",new String[]{""+g.id});
                a.close();
                reload.run();
                edit(d);
            }));
            a.show(d.title);
            return;
        }
        EditText sets = a.field("Рабочие подходы", fresh ? "3" : "" + g.sets, true);
        EditText lo = a.field("Минимум повторений", fresh ? "8" : "" + g.lo, true);
        EditText hi = a.field("Максимум повторений", fresh ? "12" : "" + g.hi, true);
        EditText weight = a.field("Стартовый вес, кг · необязательно", fresh || g.weight < 0 ? "" : "" + g.weight, true);
        EditText step = a.field("Шаг, кг", fresh ? "2.5" : "" + g.step, true);
        EditText rest = a.field("Отдых, сек", "" + (fresh ? p.prefs.getInt("rest",90) : g.rest), true);
        a.button("Сохранить", () -> {
            if (value(name).isEmpty()) { name.setError("Введите название"); return; }
            for (Plans.Goal item : p.goals(d)) if (item.name.equalsIgnoreCase(value(name)) && item.id != g.id) {
                a.error("Уже есть в этом дне"); return;
            }
            try {
                g.name = value(name);
                g.sets = Integer.parseInt(value(sets));
                g.lo = Integer.parseInt(value(lo));
                g.hi = Integer.parseInt(value(hi));
                g.weight = value(weight).isEmpty() ? -1 : number(weight);
                g.step = number(step);
                g.rest = Integer.parseInt(value(rest));
                g.kind = kind.getSelectedItemPosition();
                if (g.sets < 1 || g.sets > 99 || g.lo < 1 || g.hi < g.lo || g.hi > 999 ||
                        g.weight >= 1000 || g.weight < -1 || g.step <= 0 || g.step > 100 || g.rest < 0 || g.rest > 3600)
                    throw new NumberFormatException();
                p.save(d.id, g);
                a.close();
                reload.run();
                edit(d);
            } catch (NumberFormatException ex) { a.error("Проверьте диапазон, шаг и время отдыха"); }
        });
        if (!fresh) a.button("Убрать из плана", () -> {
            p.sql.delete("target", "id=?", new String[]{"" + g.id});
            a.close();
            reload.run();
            edit(d);
        });
        a.show(d.title);
    }

    void archive() {
        Panel a = new Panel(ctx);
        for (String table : new String[]{"routine","exercise"}) {
            boolean day = table.equals("routine");
            String field = day ? "hidden" : "archived";
            String query = day ? "SELECT id,title FROM routine WHERE hidden=1 AND owner=?" : "SELECT id,name FROM exercise WHERE archived=1 AND user_id=?";
            try (Cursor c = p.sql.rawQuery(query, new String[]{p.user})) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    a.button("Вернуть · " + c.getString(1), () -> {
                        p.sql.execSQL("UPDATE " + table + " SET " + field + "=0 WHERE id=?", new Object[]{id});
                        a.close();
                        reload.run();
                    });
                }
            }
        }
        if (a.box.getChildCount() == 0) label(a.box, "Архив пуст");
        a.show("Архив");
    }

    void presets() {
        Panel a = new Panel(ctx);
        String[] types = {"Full Body","Верх / Низ","Push / Pull / Legs","Классический сплит","5×5"};
        String chest = "Жим лёжа", pull = "Тяга верхнего блока", squat = "Приседания", row = "Тяга штанги в наклоне";
        String[][][] templates = {
            {{"Всё тело",squat,chest,pull}},
            {{"Верх",chest,row,"Жим в тренажёре на плечи"},{"Низ",squat,"Жим ногами"}},
            {{"Жим",chest,"Жим в тренажёре на плечи"},{"Тяга",pull,row,"Подъём штанги на бицепс"},{"Ноги",squat,"Жим ногами"}},
            {{"Грудь",chest,"Жим гантелей лёжа"},{"Спина",pull,row},{"Ноги",squat,"Жим ногами"},{"Руки и плечи","Подъём штанги на бицепс","Жим в тренажёре на плечи","Отжимания на брусьях"}},
            {{"Сила A",squat,chest,row},{"Сила B",squat,"Жим в тренажёре на плечи","Становая тяга"}}
        };
        label(a.box, "Шаблон сохранится отдельной программой. Переключаться можно в «Моих программах».");
        for (int i = 0; i < types.length; i++) {
            int k = i;
            a.button(types[i], () -> {
                String program = p.available(types[k]);
                p.sql.beginTransaction();
                long first = -1;
                try {
                    for (String[] day : templates[k]) {
                        long id = p.create(day[0],0,program);
                        if (first < 0) first = id;
                        for (int j = 1; j < day.length; j++) {
                            Plans.Goal g = new Plans.Goal();
                            g.name = day[j];
                            g.weight = -1;
                            g.step = 2.5;
                            g.rest = k == 4 ? 180 : 90;
                            g.sets = k == 4 ? 5 : 3;
                            g.lo = k == 4 ? 5 : 8;
                            g.hi = k == 4 ? 5 : 12;
                            g.kind = k == 4 ? 1 : 0;
                            p.save(id,g);
                        }
                    }
                    p.sql.setTransactionSuccessful();
                } finally { p.sql.endTransaction(); }
                p.activate(program);
                p.select(first);
                a.close();
                reload.run();
                menu();
            });
        }
        a.show("Готовые программы");
    }
}
