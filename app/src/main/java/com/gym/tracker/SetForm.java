package com.gym.tracker;

import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

final class SetForm {

    private final EditText weight;
    private final EditText reps;
    private final android.widget.CheckBox warm;
    private final android.widget.Spinner rir;
    private final EditText note;

    String note() { return note.getText().toString().trim(); }
    void metadata(int w, int r, String text) {
        warm.setChecked(w == 1);
        rir.setSelection(r + 1);
        note.setText(text);
    }

    SetForm(View root, double[] last) {
        this(root,last,null);
    }

    SetForm(View root, double[] last, Plans.Goal goal) {
        warm = root.findViewById(R.id.warm);
        rir = root.findViewById(R.id.rir);
        note = root.findViewById(R.id.set_note);
        rir.setAdapter(new android.widget.ArrayAdapter<>(root.getContext(), android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Запас повторов · не указан", "0 · до отказа", "1 в запасе", "2 в запасе", "3 в запасе", "4+ в запасе"}));
        weight = bind(root.findViewById(R.id.weight_stepper), "Вес, кг", last == null ? (goal == null ? 20 : 0) : last[0], goal == null ? 2.5 : goal.step, true);
        reps = bind(root.findViewById(R.id.reps_stepper), "Повторения", last == null ? (goal == null ? 10 : goal.lo) : last[1], 1, false);
    }

    void fill(double[] set) {
        if (set == null) return;
        weight.setText(plain(set[0]));
        reps.setText(plain(set[1]));
    }

    double[] read() {
        try {
            double w = parse(weight);
            int r = (int) parse(reps);
            if (r > 0 && w >= 0 && w < 1000) return new double[]{w, r, warm.isChecked() ? 1 : 0, rir.getSelectedItemPosition() - 1};
        } catch (NumberFormatException ignored) {
        }
        Toast.makeText(weight.getContext(), "Проверьте вес и количество повторений", Toast.LENGTH_SHORT).show();
        return null;
    }

    private static EditText bind(View stepper, String label, double value, double step, boolean decimal) {
        Ui.text(stepper, R.id.label, label);
        EditText input = stepper.findViewById(R.id.value);
        input.setInputType(decimal
                ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                : InputType.TYPE_CLASS_NUMBER);
        input.setText(plain(value));
        stepper.findViewById(R.id.minus).setOnClickListener(v -> shift(input, -step));
        stepper.findViewById(R.id.plus).setOnClickListener(v -> shift(input, step));
        return input;
    }

    private static void shift(EditText input, double delta) {
        double v;
        try {
            v = parse(input);
        } catch (NumberFormatException e) {
            v = 0;
        }
        input.setText(plain(Math.max(0, v + delta)));
    }

    private static double parse(EditText input) {
        return Double.parseDouble(input.getText().toString().replace(',', '.'));
    }

    private static String plain(double v) {
        return Coach.kg(v).replace(',', '.');
    }
}
