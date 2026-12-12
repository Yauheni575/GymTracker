package com.gym.tracker;

import java.util.ArrayList;
import java.util.List;

public final class LoadRuleTest {
    static void test(int type, String expect, int... reps) {
        List<double[]> sets = new ArrayList<>();
        for (int r : reps) sets.add(new double[]{80,Math.abs(r),r < 0 ? 0 : -1});
        String result = LoadRule.advice(sets,4,6,8,2.5,type,true,true);
        if (!result.contains(expect) || type == 3 && !result.isEmpty()) throw new AssertionError(result);
    }

    public static void main(String[] args) {
        test(0,"82,5",8,8,8,8);
        test(0,"добавить повтор",8,8,7,6);
        test(0,"диапазоне",8,6,4,3);
        test(0,"без прибавки",8,8,8,-8);
        test(0,"Записано",12);
        test(0,"Пока нет");
        test(1,"82,5",6,6,6,6);
        test(2,"Сохраните",8,8,8,8);
        test(3,"",8,8,8,8);
        System.out.println("9 checks passed");
    }
}
