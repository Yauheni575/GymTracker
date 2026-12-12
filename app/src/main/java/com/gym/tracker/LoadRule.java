package com.gym.tracker;

import java.util.List;

final class LoadRule {
    static final String[] TYPES = {"Двойная прогрессия", "Линейная", "Фиксированный вес", "Вручную"};

    static String advice(List<double[]> work, int count, int low, int high, double step,
                         int type, boolean weights, boolean reps) {
        if (type == 3 || (!weights && !reps)) return "";
        if (work.isEmpty()) return "Пока нет рабочих подходов в этом плане";
        if (work.size() != count) return "Записано " + work.size() + " из " + count + " рабочих подходов. Сверьте с планом";
        double w = work.get(0)[0];
        int min = Integer.MAX_VALUE;
        boolean limit = false;
        for (double[] s : work) {
            if (Math.abs(s[0] - w) > 0.001) return "Разные веса в подходах. Выберите нагрузку вручную";
            min = Math.min(min, (int) s[1]);
            if (s[2] == 0) limit = true;
        }
        if (min < low) return "Не все подходы в диапазоне. Проверьте нагрузку и отдых";
        if (limit) return "Был подход без запаса. Повторите без прибавки";
        if (type == 2) return "Сохраните заданный вес";
        if (min < (type == 1 ? low : high)) return reps ? "Попробуйте добавить повтор в самом коротком подходе" : "";
        if (!weights || w == 0 || w + step >= 1000) return "План выполнен";
        return "План выполнен. При уверенной технике можно попробовать " +
                java.math.BigDecimal.valueOf(w).add(java.math.BigDecimal.valueOf(step)).stripTrailingZeros().toPlainString().replace('.', ',') + " кг";
    }
}
