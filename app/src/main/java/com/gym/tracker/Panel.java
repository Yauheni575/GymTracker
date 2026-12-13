package com.gym.tracker;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

final class Panel {
    final Context ctx;
    final LinearLayout box;
    android.app.Dialog dialog;

    Panel(Context c) {
        ctx = c;
        box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        box.setPadding(p, p / 2, p, p / 2);
    }

    int dp(int n) { return Math.round(n * ctx.getResources().getDisplayMetrics().density); }

    void show(String title) {
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(box);
        dialog = new MaterialAlertDialogBuilder(ctx).setTitle(title).setView(scroll)
                .setNegativeButton("Закрыть", null).show();
    }

    void close() { dialog.dismiss(); }

    static TextView label(LinearLayout parent, String text) {
        TextView t = new TextView(parent.getContext());
        t.setText(text);
        t.setTextSize(15);
        t.setPadding(0, 14, 0, 14);
        t.setTextColor(Palette.color(t.getContext(), Palette.ON_SURFACE));
        parent.addView(t);
        return t;
    }

    static MaterialButton action(LinearLayout parent, String text, Runnable click) {
        MaterialButton b = new MaterialButton(parent.getContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(text);
        android.util.TypedValue radius = new android.util.TypedValue();
        if (b.getContext().getTheme().resolveAttribute(R.attr.gymButtonRadius, radius, true)) {
            b.setCornerRadius(Math.round(radius.getDimension(b.getResources().getDisplayMetrics())));
        }
        b.setStrokeColor(android.content.res.ColorStateList.valueOf(Palette.color(b.getContext(), Palette.OUTLINE_VARIANT)));
        b.setAllCaps(false);
        b.setOnClickListener(v -> click.run());
        parent.addView(b);
        return b;
    }

    void button(String text, Runnable click) { action(box, text, click); }

    EditText field(String title, String value, boolean number) {
        label(box, title);
        EditText e = new EditText(ctx);
        e.setSingleLine();
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(value);
        box.addView(e);
        return e;
    }

    Spinner choice(String title, String[] items, int selected) {
        label(box, title);
        Spinner s = new Spinner(ctx);
        s.setAdapter(new ArrayAdapter<>(ctx, android.R.layout.simple_spinner_dropdown_item, items));
        s.setSelection(selected);
        s.setMinimumHeight(dp(48));
        box.addView(s);
        return s;
    }

    void error(String msg) { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show(); }
    static String value(EditText e) { return e.getText().toString().trim(); }
    static double number(EditText e) { return Double.parseDouble(value(e).replace(',', '.')); }
}
