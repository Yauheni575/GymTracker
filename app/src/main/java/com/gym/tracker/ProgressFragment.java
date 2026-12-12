package com.gym.tracker;

import android.database.Cursor;
import android.view.View;

import androidx.fragment.app.Fragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.List;

public class ProgressFragment extends Fragment {

    private Db db;
    private long selected = -1;
    private int period;
    private static final String[] PERIODS = {"Всё время","7 дней","Месяц","3 месяца","Год"};

    public ProgressFragment() {
        super(R.layout.fragment_progress);
    }

    @Override
    public void onResume() {
        super.onResume();
        db = Db.get(requireContext());
        View strip = (View) requireView().findViewById(R.id.exercises).getParent();
        strip.setOnTouchListener((v, e) -> {
            if (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1))
                v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        load();
    }

    private void load() {
        View root = requireView();
        android.widget.LinearLayout controls = root.findViewById(R.id.analysis);
        controls.removeAllViews();
        Panel.action(controls, "Период · " + PERIODS[period], () -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setItems(PERIODS, (d,i) -> { period = i; load(); }).show());
        new Cardio(requireContext(),this::load).stats(controls,periodStart());
        Panel.action(controls,"Нагрузка, рекорды и активность", () -> new Analytics(requireContext()).show());
        Panel.action(controls,"Замеры и фото", () -> measurements());
        ChipGroup chips = root.findViewById(R.id.exercises);
        chips.removeAllViews();
        Chip toSelect = null;

        try (Cursor c = db.progressExercises()) {
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String name = c.getString(1);
                int sessions = c.getInt(3);
                boolean usesWeight = c.getInt(4) == 1;
                Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_group_chip, chips, false);
                chip.setText(c.getInt(2) == 1 ? "★ " + name : name);
                Runnable select = () -> {
                    selected = id;
                    show(id, name, sessions, usesWeight);
                };
                chip.setTag(select);
                chip.setOnClickListener(v -> select.run());
                chips.addView(chip);
                if (toSelect == null || id == selected) toSelect = chip;
            }
        }

        boolean empty = toSelect == null;
        root.findViewById(R.id.content).setVisibility(empty ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.empty).setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) return;

        toSelect.setChecked(true);
        ((Runnable) toSelect.getTag()).run();
        ((ChartView) root.findViewById(R.id.volume))
                .setPoints(db.weeklyVolume(), "График появится после 2 недель тренировок");
    }

    private final androidx.activity.result.ActivityResultLauncher<String[]> photo =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                try {
                    requireContext().getContentResolver().takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    new Plans(requireContext()).prefs.edit().putString("photo:" + java.time.LocalDate.now(),uri.toString()).apply();
                    measurements();
                } catch (SecurityException ex) {
                    android.widget.Toast.makeText(requireContext(),"Нет доступа к фото",android.widget.Toast.LENGTH_SHORT).show();
                }
            });

    private void measurements() {
        new Analytics(requireContext()).body(() -> photo.launch(new String[]{"image/*"}));
    }

    private java.time.LocalDate periodStart() {
        java.time.LocalDate now = java.time.LocalDate.now();
        return switch (period) {
            case 1 -> now.minusDays(6);
            case 2 -> now.minusMonths(1);
            case 3 -> now.minusMonths(3);
            case 4 -> now.minusYears(1);
            default -> java.time.LocalDate.of(1970,1,1);
        };
    }

    private void show(long id, String name, int sessions, boolean usesWeight) {
        View root = requireView();
        java.time.LocalDate from = periodStart();
        List<Double> points = new java.util.ArrayList<>();
        List<String> dates = new java.util.ArrayList<>();
        try (Cursor c = db.getReadableDatabase().rawQuery("SELECT date,MAX(weight),MAX(reps) FROM entry WHERE exercise_id=? AND warm=0 AND date>=? GROUP BY date ORDER BY date", new String[]{""+id,from.toString()})) {
            while (c.moveToNext()) {
                points.add(c.getDouble(usesWeight ? 1 : 2));
                dates.add(Coach.day(c.getString(0)));
            }
        }
        sessions = points.size();
        ((ChartView)root.findViewById(R.id.chart)).captions(dates);
        if (sessions == 0) {
            Ui.text(root,R.id.chart_title,name);
            Ui.text(root,R.id.chart_subtitle,"Нет данных за период");
            ((ChartView)root.findViewById(R.id.chart)).setPoints(points,"Выберите другой период");
            for (int stat : new int[]{R.id.stat_first,R.id.stat_last,R.id.stat_delta}) Ui.stat(root,stat,"—","");
            return;
        }
        String unit = usesWeight ? " кг" : " повт.";
        double first = points.get(0);
        double last = points.get(points.size() - 1);

        Ui.text(root, R.id.chart_title, name);
        Ui.text(root, R.id.chart_subtitle, (usesWeight ? "Лучший вес" : "Лучшее число повторений")
                + " за тренировку · " + sessions + " " + Coach.plural(sessions, "тренировка", "тренировки", "тренировок"));
        ((ChartView) root.findViewById(R.id.chart)).setPoints(points, "Нужно минимум 2 тренировки");
        Ui.stat(root, R.id.stat_first, Coach.kg(first) + unit, "было");
        Ui.stat(root, R.id.stat_last, Coach.kg(last) + unit, "сейчас");
        String percent = Coach.percent(first, last);
        Ui.stat(root, R.id.stat_delta, Coach.delta(first, last, ""),
                "рост," + unit + (percent.isEmpty() ? "" : " " + percent));
    }
}
