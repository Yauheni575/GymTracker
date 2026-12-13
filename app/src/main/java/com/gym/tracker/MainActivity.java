package com.gym.tracker;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

public class MainActivity extends AppCompatActivity {

    private static final String[] LABELS = {"Главная", "Зал", "Питание", "Прогресс", "Профиль"};
    private static final int[] ICONS = {R.drawable.ic_home, R.drawable.ic_workouts, R.drawable.ic_restaurant,
            R.drawable.ic_progress, R.drawable.ic_profile};
    private static final List<Supplier<Fragment>> PAGES = Arrays.asList(
            TipsFragment::new, WorkoutsFragment::new, FoodFragment::new, ProgressFragment::new, ProfileFragment::new);

    private LinearLayout nav;
    private android.view.View indicator;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Palette.apply(this);
        super.onCreate(savedInstanceState);
        if (Auth.user(this) == null) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        if (!Db.get(this).hasProfile()) {
            startActivity(new Intent(this, OnboardingActivity.class)
                    .putExtra(OnboardingActivity.MODE, OnboardingActivity.COMPLETE));
            finish();
            return;
        }
        setContentView(R.layout.activity_main);

        ViewPager2 pager = findViewById(R.id.pager);
        pager.setOffscreenPageLimit(PAGES.size() - 1);
        pager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                return PAGES.get(position).get();
            }

            @Override
            public int getItemCount() {
                return PAGES.size();
            }
        });

        nav = findViewById(R.id.nav);
        indicator = findViewById(R.id.active_tab);
        nav.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r != or || l != ol) moveTab(pager.getCurrentItem(),false);
        });
        for (int i = 0; i < LABELS.length; i++) {
            int index = i;
            LinearLayout item = (LinearLayout) getLayoutInflater().inflate(R.layout.item_nav, nav, false);
            ((ImageView) item.findViewById(R.id.bubble)).setImageResource(ICONS[i]);
            ((TextView) item.findViewById(R.id.label)).setText(LABELS[i]);
            item.setContentDescription(LABELS[i]);
            item.setOnClickListener(v -> pager.setCurrentItem(index, false));
            nav.addView(item);
        }

        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                highlight(position);
            }
        });
        highlight(pager.getCurrentItem());
        Rest.bind(findViewById(R.id.rest));
    }

    void gym() {
        if (((ViewPager2) findViewById(R.id.pager)).getCurrentItem() == 1) return;
        getIntent().putExtra("todayGym",true);
        ((ViewPager2) findViewById(R.id.pager)).setCurrentItem(1, false);
    }

    @Override protected void onStop() {
        super.onStop();
        GymWidget.refresh(this);
    }

    private void moveTab(int index, boolean animate) {
        android.view.View target = nav.getChildAt(index);
        if (target == null || target.getWidth() == 0) return;
        android.view.ViewGroup.LayoutParams lp = indicator.getLayoutParams();
        if (lp.width != target.getWidth()) {
            lp.width = target.getWidth();
            indicator.setLayoutParams(lp);
        }
        indicator.animate().cancel();
        if (animate) {
            indicator.animate().translationX(target.getLeft()).setDuration(235)
                    .setInterpolator(new android.view.animation.PathInterpolator(0.2f,0.8f,0.2f,1f)).start();
        } else indicator.setTranslationX(target.getLeft());
    }

    private void highlight(int index) {
        moveTab(index,true);
        for (int i = 0; i < nav.getChildCount(); i++) {
            boolean on = i == index;
            LinearLayout item = (LinearLayout) nav.getChildAt(i);
            ImageView bubble = item.findViewById(R.id.bubble);
            TextView label = item.findViewById(R.id.label);
            bubble.setImageTintList(ColorStateList.valueOf(Palette.color(this, on ? R.attr.gymTabText : Palette.ON_SURFACE_VARIANT)));
            item.setSelected(on);
            label.setTextColor(Palette.color(this, on ? R.attr.gymTabText : Palette.ON_SURFACE_VARIANT));
            label.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }
}
