package com.gym.tracker;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;

import com.google.android.material.color.MaterialColors;

final class Palette {
    static final int MACRO_CARBS = R.attr.gymCarbs;
    static final int MACRO_FAT = R.attr.gymFat;
    static final int MACRO_PROTEIN = R.attr.gymProtein;
    static final int MUSCLE_BASE = R.attr.gymMuscleBase;
    static final int MUSCLE_HOT = R.attr.gymMuscleHot;
    static final int MUSCLE_WARM = R.attr.gymMuscleWarm;
    static final int ON_PRIMARY = com.google.android.material.R.attr.colorOnPrimary;
    static final int ON_SURFACE = com.google.android.material.R.attr.colorOnSurface;
    static final int ON_SURFACE_VARIANT = com.google.android.material.R.attr.colorOnSurfaceVariant;
    static final int OUTLINE_VARIANT = com.google.android.material.R.attr.colorOutlineVariant;
    static final int PRIMARY = androidx.appcompat.R.attr.colorPrimary;
    static final int PRIMARY_CONTAINER = com.google.android.material.R.attr.colorPrimaryContainer;
    static final int SURFACE_HIGHEST = com.google.android.material.R.attr.colorSurfaceContainerHighest;
    static final int TREND_FLAT = R.attr.gymFlat;
    static final int TREND_UP = R.attr.gymUp;

    private Palette() {}

    static boolean isBeige(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getBoolean("beige", false);
    }

    static boolean animateExercises(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getBoolean("exercise_motion", true);
    }

    static void setAnimateExercises(Context context, boolean enabled) {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putBoolean("exercise_motion", enabled).apply();
    }

    static void apply(Activity activity) {
        if (isBeige(activity)) activity.setTheme(R.style.Theme_Gym_Linen);
    }

    static void select(Activity activity, boolean beige) {
        if (beige == isBeige(activity)) return;
        activity.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putBoolean("beige", beige).apply();
        activity.recreate();
    }

    @ColorInt
    static int color(Context context, @AttrRes int attr) {
        return MaterialColors.getColor(context, attr, "GymTracker");
    }
}
