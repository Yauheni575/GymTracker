package com.gym.tracker;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Coach {

    private static final Locale RU = Locale.forLanguageTag("ru");
    private static final DecimalFormatSymbols SYMBOLS = DecimalFormatSymbols.getInstance(RU);

    public static final int STATUS = 0;
    public static final int WEEK = 1;
    public static final int EXERCISE = 2;
    public static final int OTHER = 3;
    public static final int FOOD = 4;
    public static final int NONE = 0;
    public static final int UP = 1;
    public static final int FLAT = 2;
    public static final int DOWN = 3;

    public static final class Tip {
        public final String icon;
        public final String title;
        public final String text;
        public final int section;
        public final String exercise;
        public final String next;
        public final int trend;
        public final String status;

        Tip(String icon, String title, String text) {
            this(icon, title, text, sectionOf(icon), null, null, NONE, null);
        }

        Tip(String icon, String title, String text, int section, String exercise, String next, int trend, String status) {
            this.icon = icon;
            this.title = title;
            this.text = text;
            this.section = section;
            this.exercise = exercise;
            this.next = next;
            this.trend = trend;
            this.status = status;
        }

        private static int sectionOf(String icon) {
            switch (icon) {
                case "flag":
                case "alarm":
                case "sleep":
                    return STATUS;
                case "fire":
                case "calendar":
                    return WEEK;
                default:
                    return OTHER;
            }
        }
    }

    private Coach() {
    }

    public static final class Person implements java.io.Serializable {
        public String name = "";
        public String sex = "Мужской";
        public int age;
        public int height;
        public double weight;
        public double target;
        public String goal = "Масса";
        public String experience = "Новичок";
        public int perWeek = 3;
        public Set<String> priorities = new LinkedHashSet<>();
    }

    public static String protein(Person p) {
        return p.weight <= 0 ? "—" : Math.round(p.weight * 1.6) + "–" + Math.round(p.weight * 2) + " г";
    }

    public static String water(Person p) {
        return p.weight <= 0 ? "—" : new DecimalFormat("0.0", SYMBOLS).format(p.weight * 0.033) + " л";
    }

    public static long[] macros(Person p) {
        long kcal = calories(p);
        if (kcal == 0) return new long[]{0, 0, 0};
        long protein = Math.round(p.weight * 1.8);
        long fat = Math.round(p.weight * 0.9);
        long carbs = Math.max(0, Math.round((kcal - protein * 4 - fat * 9) / 4.0));
        return new long[]{protein, fat, carbs};
    }

    public static long calories(Person p) {
        if (p.weight <= 0 || p.height <= 0 || p.age <= 0) return 0;
        double bmr = 10 * p.weight + 6.25 * p.height - 5 * p.age + ("Женский".equals(p.sex) ? -161 : 5);
        double total = bmr * (1.2 + 0.05 * p.perWeek);
        if ("Масса".equals(p.goal)) total *= 1.1;
        else if ("Похудение".equals(p.goal)) total *= 0.85;
        return Math.round(total / 50) * 50;
    }

    static String nutrition(List<Tip> tips, Person p, double[] food) {
        long norm = calories(p);
        if (norm == 0) return null;
        if (food[0] < 3) {
            tips.add(meal("restaurant", "Записывайте питание",
                    "Отмечайте еду хотя бы 3 дня в неделю на вкладке «Питание» — тогда советы будут учитывать калории и белок."));
            return null;
        }
        long kcal = Math.round(food[1]);
        long protein = Math.round(food[2]);
        long target = macros(p)[0];
        boolean mass = "Масса".equals(p.goal);
        boolean cut = "Похудение".equals(p.goal);
        double ratio = kcal / (double) norm;
        double high = cut ? 1.05 : mass ? 1.15 : 1.1;
        long gap = Math.max(50, Math.round(Math.abs(norm - kcal) / 50.0) * 50);
        String average = "В среднем за неделю вы едите " + kcal + " ккал при норме " + norm + ". ";
        String fuel = null;

        if (ratio < (cut ? 0.8 : mass ? 0.95 : 0.9)) {
            tips.add(meal("restaurant", "Мало калорий", average + (cut
                    ? "Дефицит слишком большой: вместе с жиром уходят мышцы и падает сила. Добавьте около " + gap + " ккал в день."
                    : mass ? "Для набора массы этого не хватает — мышцам не из чего расти. Добавьте около " + gap
                    + " ккал в день: например, порцию каши с мясом или творог с бананом."
                    : "На таком питании сила не растёт. Добавьте около " + gap + " ккал в день.")));
            fuel = "Вы едите около " + kcal + " ккал при норме " + norm + " — начните с питания, без него результат не вырастет. ";
        } else if (ratio > high) {
            tips.add(meal("restaurant", "Калорий больше нормы", average + (cut
                    ? "Так вес уходить не будет. Уберите около " + gap + " ккал в день — проще всего за счёт сладкого и напитков."
                    : "Лишнее откладывается в жир, а не в мышцы. Уберите около " + gap + " ккал в день.")));
        }
        if (protein < target * 0.8) {
            tips.add(meal("protein", "Мало белка", "В среднем " + protein + " г белка в день при норме " + target
                    + " г. Добавьте около " + (target - protein) + " г: 200 г творога дают примерно 34 г, 150 г куриной грудки — 45 г."));
            if (fuel == null) {
                fuel = "Белка в среднем " + protein + " г при норме " + target + " г — мышцам не хватает материала для восстановления. ";
            }
        }
        if (fuel == null && ratio <= high) {
            tips.add(meal("check", "Питание в норме", average + "Белка " + protein + " г в день — достаточно. Продолжайте так же."));
        }
        return fuel;
    }

    private static Tip meal(String icon, String title, String text) {
        return new Tip(icon, title, text, FOOD, null, null, NONE, null);
    }

    static List<Tip> meals(Person p, double[] food) {
        List<Tip> meals = new ArrayList<>();
        nutrition(meals, p, food);
        return meals;
    }

    public static double oneRepMax(double weight, int reps) {
        return reps <= 1 ? weight : weight * (1 + reps / 30.0);
    }

    public static String set(double weight, int reps) {
        return weight > 0
                ? kg(weight) + " кг × " + reps
                : reps + " " + plural(reps, "повторение", "повторения", "повторений");
    }

    public static String shortSet(double weight, int reps) {
        return weight > 0 ? kg(weight) + " × " + reps : reps + " повт.";
    }

    public static String delta(double first, double last, String unit) {
        double d = last - first;
        return (d > 0 ? "+" : "") + kg(d) + unit;
    }

    public static String percent(double first, double last) {
        if (first <= 0) return "";
        long p = Math.round((last - first) / first * 100);
        return (p > 0 ? "+" : "") + p + "%";
    }

    public static String kg(double w) {
        return new DecimalFormat("0.##", SYMBOLS).format(w);
    }

    public static String bmi(double weight, int heightCm) {
        double h = heightCm / 100.0;
        double v = weight / (h * h);
        String kind = v < 18.5 ? "недостаток" : v < 25 ? "норма" : v < 30 ? "избыток" : "ожирение";
        return new DecimalFormat("0.0", SYMBOLS).format(v) + " (" + kind + ")";
    }

    public static String day(String iso) {
        LocalDate date = LocalDate.parse(iso);
        LocalDate today = LocalDate.now();
        if (date.equals(today)) return "Сегодня";
        if (date.equals(today.minusDays(1))) return "Вчера";
        String pattern = date.getYear() == today.getYear() ? "d MMMM" : "d MMMM yyyy";
        return date.format(DateTimeFormatter.ofPattern(pattern, RU));
    }

    public static String monthTitle(LocalDate date) {
        return capitalize(date.format(DateTimeFormatter.ofPattern("LLLL yyyy", RU)));
    }

    public static String dayTitle(LocalDate date) {
        String day = date.format(DateTimeFormatter.ofPattern("d MMMM", RU));
        if (date.equals(LocalDate.now())) return "Сегодня, " + day;
        return capitalize(date.format(DateTimeFormatter.ofPattern("EEEE", RU))) + ", " + day;
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(RU) + s.substring(1);
    }

    public static String plural(long n, String one, String few, String many) {
        long m = Math.abs(n) % 100;
        if (m >= 11 && m <= 14) return many;
        if (m % 10 == 1) return one;
        if (m % 10 >= 2 && m % 10 <= 4) return few;
        return many;
    }
}
