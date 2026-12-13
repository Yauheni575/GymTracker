package com.gym.tracker;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import java.time.LocalDate;
import java.util.*;
import static com.gym.tracker.Panel.*;

final class LibraryUi {
    final Context ctx;
    final ProgramUi editor;
    final Plans p;
    final Runnable reload;

    LibraryUi(ProgramUi ui) {
        ctx = ui.ctx;
        editor = ui;
        p = ui.p;
        reload = ui.reload;
    }

    private TextView heading(LinearLayout box,String title) {
        TextView t = label(box,title);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(17);
        return t;
    }

    private void sheet(Panel a,String title) {
        BottomSheetDialog d = new BottomSheetDialog(ctx);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(a.box);
        d.setContentView(scroll);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);
        TextView h = new TextView(ctx);
        h.setText(title);
        h.setTextColor(Palette.color(ctx, Palette.ON_SURFACE));
        h.setTextSize(22);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0,a.dp(10),0,a.dp(12));
        a.box.addView(h,0);
        a.dialog = d;
        d.show();
    }

    private LinearLayout group(Panel a) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_panel);
        card.setPadding(a.dp(14),a.dp(8),a.dp(14),a.dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin = a.dp(10);
        a.box.addView(card,lp);
        return card;
    }

    void menu() {
        Panel a = new Panel(ctx);
        Plans.Day active = p.current();
        boolean busy = p.start() != 0;
        if (busy) label(a.box,"Идёт тренировка. Сменить программу можно после завершения.");
        List<String> programs = p.programs();
        if (programs.remove(p.group())) programs.add(0,p.group());
        if (!busy) for (String program : programs) {
            LinearLayout card = group(a);
            boolean on = p.mode() > 0 && program.equals(p.group());
            List<Plans.Day> days = p.days(program);
            TextView title = heading(card,program + (on ? "  ✓" : "   ›"));
            if (on) title.setTextColor(Palette.color(ctx, Palette.PRIMARY));
            if (!on) {
                List<String> names = new ArrayList<>();
                for (Plans.Day day : days) names.add(day.weekday == 0 ? day.title : Plans.DAYS[day.weekday]);
                label(card,String.join("  ·  ",names)).setTextSize(14);
                card.setOnClickListener(v -> {
                    p.activate(program);
                    a.close();
                    reload.run();
                    menu();
                });
                continue;
            }
            label(card,"Нажмите на день, чтобы выбрать его на сегодня").setTextSize(13);
            for (Plans.Day day : days) {
                LinearLayout row = new LinearLayout(ctx);
                row.setGravity(Gravity.CENTER_VERTICAL);
                card.addView(row);
                List<String> preview = new ArrayList<>();
                for (Plans.Goal g : p.goals(day)) preview.add(g.name);
                for (Cardio.Item item : Cardio.load(p,null,day.id)) preview.add(item.name);
                String heading = (day.weekday == 0 ? "" : Plans.DAYS[day.weekday] + "   ") + day.title;
                if (active != null && day.id == active.id) heading += "  ✓";
                TextView text = label(row,heading);
                if (!preview.isEmpty()) {
                    String detail = String.join(" · ",preview.subList(0,Math.min(2,preview.size())));
                    if (preview.size() > 2) detail += "  +" + (preview.size()-2);
                    android.text.SpannableString caption = new android.text.SpannableString(heading + "\n" + detail);
                    caption.setSpan(new android.text.style.RelativeSizeSpan(0.82f),heading.length()+1,caption.length(),0);
                    caption.setSpan(new android.text.style.ForegroundColorSpan(Palette.color(ctx, Palette.ON_SURFACE_VARIANT)),heading.length()+1,caption.length(),0);
                    text.setText(caption);
                }
                text.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
                text.setMinHeight(a.dp(54));
                text.setGravity(Gravity.CENTER_VERTICAL);
                if (active != null && day.id == active.id) {
                    text.setTextColor(Palette.color(ctx, Palette.PRIMARY));
                    text.setTypeface(Typeface.DEFAULT_BOLD);
                }
                text.setOnClickListener(v -> {
                    p.select(day.id);
                    a.close();
                    reload.run();
                    if (ctx instanceof MainActivity main) main.gym();
                });
                TextView change = label(row,"Изменить");
                change.setTextSize(14);
                change.setMinHeight(a.dp(48));
                change.setGravity(Gravity.CENTER);
                change.setTextColor(Palette.color(ctx, Palette.PRIMARY));
                change.setOnClickListener(v -> { a.close(); editor.edit(day); });
            }
            action(card,"+ День",() -> { a.close(); editor.create(); });
        }
        if (!busy) {
            if (p.mode() == 0 || !programs.contains(p.group()))
                a.button("+ Создать свой день",() -> { a.close(); editor.create(); });
            a.button("Готовые программы",() -> { a.close(); editor.presets(); });
            if (p.mode() != 0) a.button("Без программы",() -> {
                p.prefs.edit().putInt("mode",0).apply();
                a.close();
                reload.run();
            });
        }
        a.button("Сохранить неделю как программу",() -> { a.close(); week(LocalDate.now()); });
        a.button("Настройки тренера и отдыха",() -> { a.close(); editor.settings(); });
        a.button("Архив",() -> { a.close(); editor.archive(); });
        if (p.prefs.contains("report")) label(a.box,"Последняя тренировка\n" + p.prefs.getString("report",""));
        label(a.box,"Программы, кардио и заметки хранятся на устройстве.").setTextSize(13);
        sheet(a,"Мои программы");
    }

    void week(LocalDate selected) {
        TrainingWeek week = new TrainingWeek(p,selected);
        Panel a = new Panel(ctx);
        LinearLayout controls = new LinearLayout(ctx);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        a.box.addView(controls);
        Button prev = action(controls,"‹",() -> { a.close(); week(week.monday.minusWeeks(1)); });
        prev.setContentDescription("Предыдущая неделя");
        TextView title = label(controls,week.range());
        title.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        title.setGravity(Gravity.CENTER);
        Button next = action(controls,"›",() -> { a.close(); week(week.monday.plusWeeks(1)); });
        next.setContentDescription("Следующая неделя");
        next.setEnabled(!week.monday.plusWeeks(1).isAfter(LocalDate.now()));
        for (Button b : new Button[]{prev,next}) {
            b.setLayoutParams(new LinearLayout.LayoutParams(a.dp(48),a.dp(52)));
            b.setPadding(0,0,0,0);
            b.setTextSize(23);
        }
        if (week.sessions.isEmpty()) {
            label(a.box,"За эту неделю пока нет рабочих подходов и кардио. Выберите другую неделю или запишите тренировку.");
            sheet(a,"Сохранить неделю");
            return;
        }
        EditText name = a.field("Название программы",p.available("Неделя " + week.range()),false);
        name.setSelectAllOnFocus(true);
        label(a.box,"План будет повторяться по дням недели. Разминка и личные заметки не переносятся.").setTextSize(13);
        Map<LocalDate,CheckBox> chosen = new LinkedHashMap<>();
        for (LocalDate day : week.sessions.keySet()) {
            LinearLayout card = group(a);
            CheckBox check = new CheckBox(ctx);
            check.setText(Plans.DAYS[day.getDayOfWeek().getValue()] + "  ·  " + week.caption(day));
            check.setChecked(true);
            check.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(check);
            chosen.put(day,check);
            for (Plans.Goal g : week.sessions.get(day).values()) {
                label(card,g.name + "\n" + g.sequence()).setTextSize(14);
            }
            for (Cardio.Item item : week.cardio.get(day)) label(card,item.label()).setTextSize(14);
        }
        CheckBox use = new CheckBox(ctx);
        use.setChecked(p.start() == 0);
        use.setEnabled(p.start() == 0);
        use.setText(p.start() == 0 ? "Сделать активной" : "Выбрать можно после тренировки");
        a.box.addView(use);
        Button save = new com.google.android.material.button.MaterialButton(ctx);
        save.setText("Сохранить программу");
        a.box.addView(save);
        save.setOnClickListener(v -> {
            String titleText = value(name);
            if (titleText.isEmpty() || !p.available(titleText).equals(titleText)) {
                name.setError("Укажите новое название");
                name.requestFocus();
                return;
            }
            List<LocalDate> dates = new ArrayList<>();
            for (LocalDate day : chosen.keySet()) if (chosen.get(day).isChecked()) dates.add(day);
            if (dates.isEmpty()) { a.error("Выберите хотя бы один день"); return; }
            week.save(titleText,dates);
            if (use.isChecked()) p.activate(titleText);
            a.close();
            reload.run();
            Toast.makeText(ctx,"Сохранено · " + titleText,Toast.LENGTH_SHORT).show();
            if (use.isChecked()) menu();
        });
        sheet(a,"Сохранить неделю");
    }
}
