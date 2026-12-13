package com.gym.tracker;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

public final class ExercisePhotoFrame extends FrameLayout {
    public ExercisePhotoFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY) {
            int height = resolveSize(Math.round(MeasureSpec.getSize(widthSpec) * 2f / 3f), heightSpec);
            heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
