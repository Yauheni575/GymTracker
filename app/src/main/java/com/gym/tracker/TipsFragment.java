package com.gym.tracker;

import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.imageview.ShapeableImageView;

public class TipsFragment extends Fragment {

    public TipsFragment() {
        super(R.layout.fragment_tips);
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
        android.content.Intent intent = requireActivity().getIntent();
        if (intent.getBooleanExtra("chooseProgram",false)) {
            intent.removeExtra("chooseProgram");
            new ProgramUi(requireActivity(),this::load).welcome();
        }
    }

    private void load() {
        View root = requireView();
        Plans plans = new Plans(requireContext());
        new ProgramUi(requireActivity(), this::load).header(root.findViewById(R.id.home), true);
        Db db = Db.get(requireContext());
        Coach.Person person = db.person();
        int thisWeek = db.workoutsThisWeek();

        Ui.text(root, R.id.greeting, "Привет, " + (person.name.isEmpty() ? db.login() : person.name) + "!");
        java.time.LocalDate now = java.time.LocalDate.now();
        Ui.text(root, R.id.today_date, now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM",java.util.Locale.forLanguageTag("ru"))));
        android.widget.ProgressBar bar = root.findViewById(R.id.week_bar);
        bar.setMax(Math.max(1,person.perWeek));
        bar.setProgress(thisWeek);
        week(root.findViewById(R.id.week_days),now,db.workoutDates());
        long kcal = Coach.calories(person);
        try (android.database.Cursor c = plans.sql.rawQuery("SELECT SUM(kcal*grams/100),SUM(protein*grams/100) FROM food WHERE user_id=? AND date=?",new String[]{plans.user,now.toString()})) {
            c.moveToFirst();
            metric(root,R.id.metric_kcal,"Калории", Math.round(c.getDouble(0)) + " ккал", kcal > 0 ? "" + kcal : "—");
            metric(root,R.id.metric_protein,"Белок", Math.round(c.getDouble(1)) + " г",Coach.protein(person));
            metric(root,R.id.metric_water,"Вода", plans.prefs.getInt("water" + now,0) + " мл",Coach.water(person));
        }

        LinearLayout status = root.findViewById(R.id.status);
        LinearLayout exercises = root.findViewById(R.id.exercises);
        LinearLayout other = root.findViewById(R.id.other);
        LinearLayout food = root.findViewById(R.id.food);
        food.removeAllViews();
        status.removeAllViews();
        exercises.removeAllViews();
        other.removeAllViews();

        Ui.text(root, R.id.week_title, "Тренировки за неделю");
        int mins = 0;
        double distance = 0;
        for (Cardio.Item item : Cardio.load(plans,now,0)) {
            mins += item.minutes;
            distance += item.km;
        }
        if (mins > 0) {
            TextView actual = Panel.label(status,"Кардио сегодня · " + mins + " мин" + (distance > 0 ? " · " + Coach.kg(distance) + " км" : ""));
            actual.setTextSize(14);
            actual.setTextColor(Palette.color(requireContext(), Palette.PRIMARY));
        }
        Ui.text(root, R.id.week_text, thisWeek + " из " + person.perWeek);
        if (plans.mode() != 2 && plans.enabled("nutrition")) {
            for (Coach.Tip tip : Coach.meals(person, db.foodWeek())) food.addView(card(food, tip));
        }
        food.setVisibility(food.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        Plans.Day selected = plans.current();
        if (selected == null) {
            TextView hint = Panel.label(status, plans.mode() == 0 ? "Выберите программу для персональных подсказок."
                    : "Сегодня можно выбрать день программы вручную.");
            hint.setTextSize(13);
            hint.setTextColor(Palette.color(requireContext(), Palette.ON_SURFACE_VARIANT));
        } else {
            for (Cardio.Item item : Cardio.load(plans,null,selected.id)) {
                exercises.addView(card(exercises,new Coach.Tip("fire","Кардио",item.label(),Coach.EXERCISE,null,null,Coach.NONE,null)));
            }
            for (Plans.Goal g : plans.goals(selected)) {
                java.util.List<double[]> work = plans.latest(g);
                String summary = g.label();
                if (!work.isEmpty()) {
                    java.util.List<String> values = new java.util.ArrayList<>();
                    for (double[] s : work) values.add(Coach.shortSet(s[0], (int) s[1]));
                    summary += "\nПоследние: " + String.join(" · ",values);
                }
                if (!plans.enabled("recovery")) for (double[] s : work) s[2] = -1;
                String advice = plans.mode() == 2 ? "" : LoadRule.advice(work, g.sets, g.lo, g.hi, g.step, g.kind,
                        plans.enabled("weights"), plans.enabled("reps"));
                Coach.Tip tip = new Coach.Tip("workouts",g.name,summary,Coach.EXERCISE,g.name,
                        advice.isEmpty() ? null : advice,Coach.NONE,null);
                exercises.addView(card(exercises, tip));
            }
        }
        int shown = exercises.getChildCount() == 0 ? View.GONE : View.VISIBLE;
        root.findViewById(R.id.plan_section).setVisibility(shown);
        root.findViewById(R.id.exercises_rule).setVisibility(shown);
        Ui.text(root, R.id.exercises_title, selected == null ? "" : selected.title);
        Ui.text(root, R.id.exercises_rule, plans.mode() == 2 ? "Только статистика" : "План на выбранный день");
        root.findViewById(R.id.other_title).setVisibility(other.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private View card(LinearLayout list, Coach.Tip tip) {
        MaterialCardView card = (MaterialCardView) getLayoutInflater().inflate(R.layout.item_tip, list, false);
        int icon = getResources().getIdentifier("ic_" + tip.icon, "drawable", requireContext().getPackageName());
        if (icon == 0) icon = R.drawable.ic_tips;

        ShapeableImageView drawing = card.findViewById(R.id.drawing);
        boolean photo = tip.exercise != null && Ui.drawing(drawing, tip.exercise, false);
        ImageView iconView = card.findViewById(R.id.icon);
        ImageView badge = card.findViewById(R.id.badge);
        iconView.setImageResource(icon);
        iconView.setVisibility(photo ? View.GONE : View.VISIBLE);
        badge.setImageResource(icon);
        badge.setVisibility(View.GONE);

        Ui.text(card, R.id.title, tip.title);
        Ui.text(card, R.id.text, tip.text);
        TextView trend = card.findViewById(R.id.trend);
        trend.setVisibility(tip.status == null ? View.GONE : View.VISIBLE);
        trend.setText(tip.status);
        trend.setTextColor(Palette.color(requireContext(), tip.trend == Coach.DOWN ? Palette.PRIMARY
                : tip.trend == Coach.FLAT ? Palette.TREND_FLAT : Palette.TREND_UP));
        TextView next = card.findViewById(R.id.next);
        next.setVisibility(tip.next == null ? View.GONE : View.VISIBLE);
        next.setText(tip.next);
        if (tip.section == Coach.STATUS) {
            card.setStrokeColor(Palette.color(requireContext(), Palette.PRIMARY));
            card.setStrokeWidth(Math.round(2 * getResources().getDisplayMetrics().density));
        }
        return card;
    }

    private void week(LinearLayout row, java.time.LocalDate now, java.util.Set<String> workouts) {
        row.removeAllViews();
        java.time.LocalDate monday = now.with(java.time.DayOfWeek.MONDAY);
        String[] days = {"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};
        int size = Math.round(30 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < days.length; i++) {
            java.time.LocalDate date = monday.plusDays(i);
            boolean done = workouts.contains(date.toString());
            boolean today = date.equals(now);
            LinearLayout col = new LinearLayout(requireContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            row.addView(col,new LinearLayout.LayoutParams(0,-2,1));
            TextView label = new TextView(requireContext());
            label.setText(days[i]);
            label.setGravity(android.view.Gravity.CENTER);
            label.setTextSize(12);
            label.setTextColor(Palette.color(requireContext(), today ? Palette.PRIMARY : Palette.ON_SURFACE_VARIANT));
            col.addView(label);
            TextView number = new TextView(requireContext());
            number.setText(String.valueOf(date.getDayOfMonth()));
            number.setGravity(android.view.Gravity.CENTER);
            number.setTextSize(14);
            number.setContentDescription(Coach.day(date.toString()) + (done ? ", тренировка выполнена" : ""));
            number.setTextColor(Palette.color(requireContext(), done ? Palette.ON_PRIMARY : today ? Palette.PRIMARY : Palette.ON_SURFACE));
            if (today || done) {
                android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
                pill.setCornerRadius(size / 3f);
                pill.setColor(Palette.color(requireContext(), done ? Palette.PRIMARY : Palette.PRIMARY_CONTAINER));
                number.setBackground(pill);
                number.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size,Math.max(size, number.getLineHeight()));
            params.topMargin = size / 6;
            col.addView(number,params);
        }
    }

    private void metric(View root, int id, String label, String value, String goal) {
        View card = root.findViewById(id);
        ImageView icon = card.findViewById(R.id.metric_icon);
        icon.setImageResource(id == R.id.metric_kcal ? R.drawable.ic_fire : id == R.id.metric_protein ? R.drawable.ic_protein : R.drawable.ic_water);
        Ui.text(card,R.id.label,label);
        Ui.text(card,R.id.value,value);
        Ui.text(card,R.id.goal_label,"из " + goal);
    }
}
