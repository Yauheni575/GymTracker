package com.gym.tracker;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class WorkoutsFragment extends Fragment {

    private static final String FAVORITES = "Избранные";

    private Db db;
    private Plans plans;
    private java.util.Map<String, Plans.Goal> targets = new java.util.LinkedHashMap<>();
    private boolean favoritesOnly;
    private boolean showAll;
    private WeekCalendar calendar;

    public WorkoutsFragment() {
        super(R.layout.fragment_workouts);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        db = Db.get(requireContext());
        plans = new Plans(requireContext());
        calendar = view.findViewById(R.id.calendar);
        calendar.setListener(day -> load());
        calendar.attach(view, getChildFragmentManager());

        view.findViewById(R.id.add).setOnClickListener(v -> catalog());
        view.findViewById(R.id.add_cardio).setOnClickListener(v ->
                new Cardio(requireContext(),this::load).form(calendar.selected(),0,null));
        view.findViewById(R.id.save_week).setOnClickListener(v ->
                new LibraryUi(new ProgramUi(requireActivity(),this::programChanged)).week(calendar.selected()));

        ChipGroup filter = view.findViewById(R.id.filter);
        filter.setOnCheckedStateChangeListener((group, ids) -> {
            favoritesOnly = ids.contains(R.id.filter_favorites);
            showAll = ids.contains(R.id.filter_all);
            load();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void programChanged() {
        showAll = false;
        favoritesOnly = false;
        calendar.select(LocalDate.now());
    }

    private void load() {
        View root = requireView();
        if (getActivity().getIntent().getBooleanExtra("todayGym",false)) {
            getActivity().getIntent().removeExtra("todayGym");
            showAll = false;
            favoritesOnly = false;
            calendar.select(LocalDate.now());
            return;
        }
        LocalDate day = calendar.selected();
        String date = day.toString();
        LinearLayout program = root.findViewById(R.id.program);
        program.removeAllViews();
        targets.clear();
        if (day.equals(LocalDate.now())) {
            new ProgramUi(requireActivity(), this::programChanged).header(program,false);
            for (Plans.Goal g : plans.goals(plans.current())) targets.put(g.name,g);
        }
        boolean today = day.equals(LocalDate.now());
        root.findViewById(R.id.add_cardio).setEnabled(!day.isAfter(LocalDate.now()));
        root.findViewById(R.id.add).setEnabled(!day.isAfter(LocalDate.now()));
        Plans.Day active = today ? plans.current() : null;
        boolean hasCardio = new Cardio(requireContext(),this::load).bind(root.findViewById(R.id.cardio_list),day,active);
        boolean planned = !targets.isEmpty();
        root.findViewById(R.id.filter_plan).setVisibility(planned ? View.VISIBLE : View.GONE);
        ChipGroup filters = root.findViewById(R.id.filter);
        if (!favoritesOnly && !showAll && filters.getCheckedChipId() != (planned ? R.id.filter_plan : R.id.filter_all)) {
            filters.check(planned ? R.id.filter_plan : R.id.filter_all);
            if (!planned) showAll = false;
            return;
        }
        calendar.setMarked(db.workoutDates());
        Ui.text(root, R.id.day_title, Coach.dayTitle(day));
        Ui.text(root, R.id.filter_favorites, "★ Избранные · " + weekday(day.getDayOfWeek()));

        Map<Long, List<double[]>> daySets = db.daySets(date);
        LinearLayout list = root.findViewById(R.id.list);
        list.removeAllViews();
        try (Cursor c = db.exerciseRows(favoritesOnly, date)) {
            java.util.Map<String,View> rows = new java.util.LinkedHashMap<>();
            while (c.moveToNext()) rows.put(c.getString(1), row(list,c,daySets.get(c.getLong(0))));
            for (String name : targets.keySet()) {
                View item = rows.remove(name);
                if (item != null) list.addView(item);
            }
            if (!planned || favoritesOnly || showAll) for (View item : rows.values()) list.addView(item);
        }

        boolean noExercises = db.exerciseNames().isEmpty();
        boolean empty = list.getChildCount() == 0;
        root.findViewById(R.id.filter).setVisibility(noExercises ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.table).setVisibility(empty ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.hint).setVisibility(empty || plans.prefs.getBoolean("hintSeen",false) ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.empty).setVisibility(noExercises && !hasCardio ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.no_favorites).setVisibility(empty && !noExercises && !hasCardio ? View.VISIBLE : View.GONE);
        Ui.text(root, R.id.no_favorites, favoritesOnly
                ? "На " + weekdayAcc(day.getDayOfWeek()) + " избранного пока нет.\nНажмите «Упражнение» и отметьте ☆ то, что делаете в этот день."
                : day.isAfter(LocalDate.now()) ? "Этот день ещё не наступил."
                : day.equals(LocalDate.now()) ? "Сегодня подходов ещё нет.\nВыберите упражнение во вкладке «★ Избранные» или нажмите «Упражнение»."
                : "В этот день тренировки не было.\nЧтобы записать подход задним числом, нажмите «Упражнение».");

        int perWeek = db.person().perWeek;
        Ui.text(root, R.id.week, "Тренировок на этой неделе: " + db.workoutsThisWeek() + " из " + perWeek);
        try (Cursor c = db.dayTotals(date)) {
            c.moveToFirst();
            long sets = c.getLong(0);
            Ui.stat(root, R.id.stat_today_sets, String.valueOf(sets),
                    Coach.plural(sets, "подход", "подхода", "подходов") + " за день");
            Ui.stat(root, R.id.stat_today_volume, Coach.kg(c.getDouble(1)), "кг поднято за день");
        }
    }

    private View row(LinearLayout list, Cursor c, List<double[]> daySets) {
        long id = c.getLong(0);
        String name = c.getString(1);
        Plans.Goal goal = targets.get(name);
        double[] last = plans.previous(goal, c.isNull(4) ? null : new double[]{c.getDouble(4),c.getDouble(5)});
        boolean hasSets = last != null;
        double lastWeight = hasSets ? last[0] : 0;
        int lastReps = hasSets ? (int)last[1] : 0;
        boolean favorite = c.getInt(8) == 1;

        View row = getLayoutInflater().inflate(R.layout.item_exercise_row, list, false);
        Ui.text(row, R.id.name, name);
        Ui.drawing(row.findViewById(R.id.drawing),name,false);
        ImageView star = row.findViewById(R.id.star);
        star.setImageResource(favorite ? R.drawable.ic_star : R.drawable.ic_star_outline);
        star.setImageTintList(ColorStateList.valueOf(Palette.color(requireContext(),
                favorite ? Palette.PRIMARY : Palette.ON_SURFACE_VARIANT)));
        star.setContentDescription(favorite ? "Убрать из избранного" : "Добавить в избранное");
        star.setOnClickListener(v -> {
            db.setFavorite(id, calendar.selected().getDayOfWeek(), !favorite);
            load();
        });

        TextView info = row.findViewById(R.id.info);
        if (daySets != null) {
            List<String> sets = new ArrayList<>();
            for (double[] s : daySets) {
                if (goal != null && s[3] != goal.id) continue;
                sets.add((s[2] == 1 ? "Разм. " : "") + Coach.shortSet(s[0], (int)s[1]));
            }
            info.setText(sets.isEmpty() ? "Пока без подходов в плане" : String.join("  ·  ",sets));
            info.setTextColor(Palette.color(requireContext(), Palette.PRIMARY));
        } else {
            info.setText("Пока без подходов");
        }
        if (goal != null) info.setText("План  " + goal.label() + "\n" + info.getText());
        Ui.text(row, R.id.last, hasSets ? (goal != null && !goal.series.isEmpty() ? "Далее  " : "Повторить  ") + Coach.shortSet(lastWeight, lastReps) : "Новый подход");
        Ui.text(row, R.id.record, c.isNull(2) ? "" : "Рекорд  " + (c.getDouble(2) > 0 ? Coach.kg(c.getDouble(2)) + " кг" : c.getInt(3) + " повт."));
        row.setOnClickListener(v -> sheet(id, name, last));
        if (goal != null && !goal.series.isEmpty()) row.findViewById(R.id.repeat).setContentDescription("Записать следующий подход");
        row.findViewById(R.id.repeat).setOnClickListener(v -> {
            if (hasSets) log(id, name, last, "");
            else sheet(id, name, null);
        });
        row.setOnLongClickListener(v -> {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setMessage("Скрыть «" + name + "»? История сохранится. Вернуть можно через архив.")
                    .setPositiveButton("В архив", (dialog, which) -> {
                        plans.sql.execSQL("UPDATE exercise SET archived=1 WHERE id=?", new Object[]{id});
                        load();
                    }).setNegativeButton("Отмена",null).show();
            return true;
        });
        return row;
    }

    private static String weekday(DayOfWeek day) {
        return day.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.forLanguageTag("ru"));
    }

    private static String weekdayAcc(DayOfWeek day) {
        return new String[]{"понедельник", "вторник", "среду", "четверг", "пятницу", "субботу", "воскресенье"}[day.getValue() - 1];
    }

    private void sheet(long id, String name, double[] last) {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.sheet_set, null);
        sheet.setContentView(view);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);

        Ui.picture(view, name, true);
        view.findViewById(R.id.picture).setVisibility(Catalog.contains(name) ? View.VISIBLE : View.GONE);
        Ui.text(view, R.id.title, name);
        Ui.text(view, R.id.subtitle, (last == null
                ? (targets.containsKey(name) ? "План  " + targets.get(name).label() : "Первый подход в этом упражнении")
                : "Вес и повторы: " + Coach.set(last[0], (int) last[1]))
                + (calendar.selected().equals(LocalDate.now()) ? "" : "\nЗапись на " + Coach.day(calendar.selected().toString()).toLowerCase()));
        SetForm form = new SetForm(view, last, targets.get(name));
        view.findViewById(R.id.save).setOnClickListener(v -> {
            double[] set = form.read();
            if (set == null) return;
            sheet.dismiss();
            log(id,name,set,form.note());
        });
        view.findViewById(R.id.details).setOnClickListener(v -> {
            sheet.dismiss();
            startActivity(new Intent(requireContext(), ExerciseActivity.class)
                    .putExtra("date", calendar.selected().toString())
                    .putExtra("id", id)
                    .putExtra("name", name));
        });
        sheet.show();
    }

    private void log(long exerciseId, String name, double[] set, String note) {
        double weight = set[0];
        int reps = (int)set[1];
        LocalDate day = calendar.selected();
        if (day.isAfter(LocalDate.now())) {
            Toast.makeText(requireContext(), "Нельзя записать подход на будущую дату", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean record = false;
        if (set.length < 3 || set[2] == 0) {
            try (Cursor c = plans.sql.rawQuery("SELECT MAX(weight),MAX(reps) FROM entry WHERE exercise_id=? AND warm=0",new String[]{""+exerciseId})) {
                if (c.moveToFirst() && !c.isNull(0)) record = weight > c.getDouble(0) ||
                        (weight == 0 && c.getDouble(0) == 0 && reps > c.getInt(1));
            }
        }
        long entry = plans.record(exerciseId,name,day.toString(),set,note);
        if (entry < 0) return;
        plans.prefs.edit().putBoolean("hintSeen",true).apply();
        Rest.after(requireActivity(),day.toString(),name);
        load();
        View list = requireView().findViewById(R.id.list);
        list.setAlpha(0.75f);
        list.animate().alpha(1f).setDuration(180).start();
        Snackbar.make(requireView(), (record ? "🏆 Рекорд  " : "Записано  ") + Coach.set(weight, reps), Snackbar.LENGTH_LONG)
                .setAnchorView((View)requireActivity().findViewById(R.id.dock))
                .setAction("Отменить", v -> {
                    Rest.cancel(requireContext());
                    db.deleteEntry(entry);
                    load();
                })
                .show();
    }

    private void catalog() {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.sheet_catalog, null);
        sheet.setContentView(view);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);

        EditText search = view.findViewById(R.id.search);
        LinearLayout groups = view.findViewById(R.id.groups);
        LinearLayout list = view.findViewById(R.id.list);
        MaterialButton custom = view.findViewById(R.id.custom);
        Set<String> added = db.exerciseNames();
        DayOfWeek weekday = calendar.selected().getDayOfWeek();
        Set<String> favorites = db.favoriteNames(weekday);
        String[] group = {Catalog.ALL};
        Runnable[] self = new Runnable[1];

        Runnable refresh = () -> {
            added.clear();
            added.addAll(db.exerciseNames());
            favorites.clear();
            favorites.addAll(db.favoriteNames(weekday));
            for (int i = 0; i < groups.getChildCount(); i++) {
                MaterialCardView card = (MaterialCardView) groups.getChildAt(i);
                boolean on = card.getTag().equals(group[0]);
                card.setCardBackgroundColor(Palette.color(requireContext(), on ? Palette.PRIMARY_CONTAINER : Palette.SURFACE_HIGHEST));
            }

            String query = search.getText().toString().trim();
            list.removeAllViews();
            List<String[]> found = new ArrayList<>();
            List<String[]> rest = new ArrayList<>();
            for (String[] exercise : Catalog.find(FAVORITES.equals(group[0]) ? Catalog.ALL : group[0], query)) {
                if (favorites.contains(exercise[0])) found.add(exercise);
                else if (!FAVORITES.equals(group[0])) rest.add(exercise);
            }
            if (Catalog.ALL.equals(group[0]) || FAVORITES.equals(group[0])) {
                for (String name : favorites) {
                    if (!Catalog.contains(name) && name.toLowerCase().contains(query.toLowerCase())) {
                        found.add(0, new String[]{name, "Своё упражнение"});
                    }
                }
            }
            found.addAll(rest);
            Ui.text(view, R.id.favorites_empty, query.isEmpty()
                    ? "На " + weekdayAcc(weekday) + " избранного пока нет. Нажмите ☆ на карточке упражнения, чтобы добавить его."
                    : "Среди избранных ничего не найдено.");
            view.findViewById(R.id.favorites_empty).setVisibility(FAVORITES.equals(group[0]) && found.isEmpty() ? View.VISIBLE : View.GONE);
            LinearLayout pair = null;
            for (String[] exercise : found) {
                if (pair == null || pair.getChildCount() == 2) {
                    pair = new LinearLayout(requireContext());
                    list.addView(pair);
                }
                String name = exercise[0];
                boolean exists = added.contains(name);
                View item = getLayoutInflater().inflate(R.layout.item_catalog, pair, false);
                Ui.picture(item, name, false);
                Ui.text(item, R.id.name, name);
                Ui.text(item, R.id.group, exists ? "уже добавлено" : exercise[1]);
                boolean favorite = favorites.contains(name);
                ImageView star = item.findViewById(R.id.star);
                star.setImageResource(favorite ? R.drawable.ic_star : R.drawable.ic_star_outline);
                star.setImageTintList(ColorStateList.valueOf(Palette.color(requireContext(),
                        favorite ? Palette.PRIMARY : Palette.ON_SURFACE_VARIANT)));
                star.setContentDescription(favorite ? "Убрать из избранного" : "Добавить в избранное");
                star.setOnClickListener(v -> {
                    db.toggleFavorite(name, weekday);
                    self[0].run();
                    load();
                });
                item.setOnClickListener(v -> preview(name, exists, sheet, self[0]));
                pair.addView(item);
            }
            if (pair != null && pair.getChildCount() == 1) {
                View spacer = new View(requireContext());
                pair.addView(spacer, new LinearLayout.LayoutParams(0, 0, 1));
            }

            boolean showCustom = !query.isEmpty() && !Catalog.contains(query);
            custom.setVisibility(showCustom ? View.VISIBLE : View.GONE);
            custom.setText("Добавить своё: «" + query + "»");
        };

        self[0] = refresh;
        List<String> groupNames = new ArrayList<>(Catalog.groups());
        groupNames.add(1, FAVORITES);
        String favoritesLabel = FAVORITES + " · " + weekday(weekday);
        for (String name : groupNames) {
            View card = getLayoutInflater().inflate(R.layout.item_group_icon, groups, false);
            card.setTag(name);
            boolean star = FAVORITES.equals(name);
            card.findViewById(R.id.map).setVisibility(star ? View.GONE : View.VISIBLE);
            card.findViewById(R.id.icon).setVisibility(star ? View.VISIBLE : View.GONE);
            if (!star) ((MuscleMapView) card.findViewById(R.id.map)).setMuscles(Catalog.groupMuscles(name), Collections.emptyList());
            Ui.text(card, R.id.label, star ? favoritesLabel : name);
            card.setOnClickListener(v -> {
                group[0] = name;
                refresh.run();
            });
            groups.addView(card);
        }

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refresh.run();
            }
        });
        custom.setOnClickListener(v -> {
            sheet.dismiss();
            add(search.getText().toString().trim());
        });

        refresh.run();
        sheet.show();
    }

    private void preview(String name, boolean exists, BottomSheetDialog catalog, Runnable changed) {
        BottomSheetDialog sheet = new BottomSheetDialog(requireContext());
        View view = getLayoutInflater().inflate(R.layout.sheet_preview, null);
        sheet.setContentView(view);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.getBehavior().setSkipCollapsed(true);

        Ui.text(view, R.id.title, name);
        Ui.text(view, R.id.subtitle, Catalog.contains(name) ? Catalog.group(name) : "Своё упражнение");
        MaterialButton star = view.findViewById(R.id.favorite);
        DayOfWeek weekday = calendar.selected().getDayOfWeek();
        Runnable paint = () -> {
            boolean on = db.favoriteNames(weekday).contains(name);
            star.setIconResource(on ? R.drawable.ic_star : R.drawable.ic_star_outline);
            star.setText((on ? "В избранном на " : "В избранное на ") + weekdayAcc(weekday));
        };
        paint.run();
        star.setOnClickListener(v -> {
            db.toggleFavorite(name, weekday);
            paint.run();
            changed.run();
            load();
        });
        ImageView drawing = view.findViewById(R.id.drawing);
        if (!Ui.drawing(drawing, name, true)) ((View) drawing.getParent()).setVisibility(View.GONE);
        ((MuscleMapView) view.findViewById(R.id.muscles)).setExercise(name);

        MaterialButton add = view.findViewById(R.id.add);
        add.setText(exists ? "Записать подход" : "Добавить упражнение");
        add.setOnClickListener(v -> {
            sheet.dismiss();
            catalog.dismiss();
            if (db.exerciseId(name) != -1) {
                long id = db.exerciseId(name);
                plans.sql.execSQL("UPDATE exercise SET archived=0 WHERE id=?", new Object[]{id});
                sheet(id, name, plans.previous(targets.get(name),db.lastSet(id,calendar.selected().toString())));
                return;
            }
            add(name);
        });
        sheet.show();
    }

    private void add(String name) {
        long id = db.addExercise(name);
        if (id == -1) {
            Toast.makeText(requireContext(), "Такое упражнение уже есть", Toast.LENGTH_SHORT).show();
            return;
        }
        load();
        sheet(id, name, null);
    }
}
