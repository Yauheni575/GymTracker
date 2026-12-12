package com.gym.tracker;

import android.content.Context;
import android.database.Cursor;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
import static com.gym.tracker.Panel.*;

final class Meals {
    static final String[] NAMES = {"Еда","Завтрак","Обед","Ужин","Перекус"};
    final Context ctx;
    final Plans p;
    final LocalDate day;
    final Runnable reload;

    Meals(Context ctx, LocalDate day, Runnable reload) {
        this.ctx = ctx;
        p = new Plans(ctx);
        this.day = day;
        this.reload = reload;
    }

    void assign(long id, int meal) {
        p.sql.execSQL("UPDATE food SET meal=? WHERE id=? AND user_id=?", new Object[]{meal,id,p.user});
    }

    void bind(LinearLayout box) {
        box.removeAllViews();
        if (day.isAfter(LocalDate.now())) return;
        String key = "water" + day;
        int water = p.prefs.getInt(key,0);
        action(box, "Вода  " + water + " мл   ·   Рацион и блюда", () -> {
            Panel a = new Panel(ctx);
            label(a.box, "Выпито за день · " + water + " мл");
            LinearLayout row = new LinearLayout(ctx);
            a.box.addView(row);
            for (int n : new int[]{-250,250,500}) {
                Button b = action(row, n > 0 ? "+" + n : "" + n, () -> {
                    p.prefs.edit().putInt(key,Math.max(0,water+n)).apply();
                    a.close();
                    reload.run();
                });
                b.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
                b.setPadding(0,0,0,0);
            }
            a.button("Скопировать вчерашний рацион", () -> {
                a.close();
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                        .setMessage("Добавить продукты за " + Coach.day(day.minusDays(1).toString()) + " к выбранному дню?")
                        .setNegativeButton("Отмена",null).setPositiveButton("Добавить",(dialog,i) -> {
                            p.sql.execSQL("INSERT INTO food(user_id,date,name,grams,kcal,protein,fat,carbs,code,meal) SELECT user_id,?,name,grams,kcal,protein,fat,carbs,code,meal FROM food WHERE user_id=? AND date=?",
                                    new Object[]{day.toString(),p.user,day.minusDays(1).toString()});
                            reload.run();
                        }).show();
            });
            a.button("Создать блюдо из продуктов дня", () -> { a.close(); recipe(); });
            label(a.box, "Удерживайте продукт в поиске, чтобы добавить в избранное или убрать из него.");
            long goal = Coach.calories(p.db.person());
            label(a.box, "Калории за 7 дней");
            for (int i = 6; i >= 0; i--) {
                LocalDate date = day.minusDays(i);
                try (Cursor c = p.sql.rawQuery("SELECT SUM(kcal*grams/100) FROM food WHERE user_id=? AND date=?",new String[]{p.user,date.toString()})) {
                    c.moveToFirst();
                    long v = Math.round(c.getDouble(0));
                    label(a.box, Coach.day(date.toString()) + "  ·  " + (c.isNull(0) ? "—" : v + " ккал"));
                    ProgressBar bar = new ProgressBar(ctx,null,android.R.attr.progressBarStyleHorizontal);
                    bar.setProgress(goal > 0 ? (int)Math.min(100,v*100/goal) : 0);
                    a.box.addView(bar);
                }
            }
            a.show("Питание");
        });
    }

    void favorite(Food.Product product) {
        String key = "fav:" + product.title();
        boolean was = p.prefs.contains(key);
        if (was) p.prefs.edit().remove(key).apply();
        else p.prefs.edit().putString(key,product.kcal + ";" + product.protein + ";" + product.fat + ";" + product.carbs).apply();
        Toast.makeText(ctx,was ? "Убрано из избранного" : "Добавлено в начало списка продуктов",Toast.LENGTH_SHORT).show();
    }

    List<Food.Product> recent() {
        Map<String, Food.Product> products = new LinkedHashMap<>();
        for (String key : p.prefs.getAll().keySet()) if (key.startsWith("fav:")) {
            String[] v = p.prefs.getString(key,"").split(";");
            String name = key.substring(4);
            products.put(name, new Food.Product(name,"",Double.parseDouble(v[0]),Double.parseDouble(v[1]),Double.parseDouble(v[2]),Double.parseDouble(v[3]),false));
        }
        for (Food.Product product : p.db.eatenFoods(20)) products.putIfAbsent(product.title(),product);
        return new ArrayList<>(products.values());
    }

    void recipe() {
        Panel a = new Panel(ctx);
        EditText name = a.field("Название блюда","",false);
        Map<CheckBox,double[]> inputs = new LinkedHashMap<>();
        try (Cursor c = p.db.foods(day.toString())) {
            while (c.moveToNext()) {
                CheckBox b = new CheckBox(ctx);
                b.setText(c.getString(1) + " · " + Coach.kg(c.getDouble(2)) + " г");
                a.box.addView(b);
                inputs.put(b,new double[]{c.getDouble(2),c.getDouble(3),c.getDouble(4),c.getDouble(5),c.getDouble(6)});
            }
        }
        label(a.box, "Выберите ингредиенты из дневника. При сохранении порции повторно не учитываются.");
        a.button("В избранное", () -> {
            double[] sum = new double[5];
            for (CheckBox b : inputs.keySet()) if (b.isChecked()) for (int i=0;i<5;i++) sum[i]+=inputs.get(b)[i];
            String title = value(name);
            if (title.isEmpty() || sum[0]<=0 || p.prefs.contains("fav:" + title)) { a.error("Выберите продукты и новое название"); return; }
            double factor = 100/sum[0];
            favorite(new Food.Product(title,"",sum[1]*factor,sum[2]*factor,sum[3]*factor,sum[4]*factor,false));
            a.close();
        });
        a.show("Новое блюдо");
    }
}
