package com.careloop.patient.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import com.google.android.material.color.MaterialColors;

/** One night's sleep stages as a single bar: deep, light, REM, and awake, in proportion. */
public class StageBarView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clip = new Path();
    private int[] minutes = new int[4];

    public StageBarView(Context c) { super(c); }
    public StageBarView(Context c, AttributeSet a) { super(c, a); }

    /** Deep, light, REM, awake. */
    public void setStages(int deep, int light, int rem, int awake) {
        minutes = new int[] {deep, light, rem, awake};
        setContentDescription(null);
        invalidate();
    }

    /** The colours, in the same order, for the legend under the bar. */
    public static int[] colors(View v) {
        return new int[] {
                MaterialColors.getColor(v, com.google.android.material.R.attr.colorPrimary),
                MaterialColors.getColor(v, com.google.android.material.R.attr.colorPrimaryContainer),
                MaterialColors.getColor(v, com.google.android.material.R.attr.colorTertiary),
                MaterialColors.getColor(v, com.google.android.material.R.attr.colorOutlineVariant)};
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int total = 0;
        for (int m : minutes) total += m;
        if (total <= 0) return;
        float r = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6, getResources().getDisplayMetrics());
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float top = getPaddingTop(), bottom = getHeight() - getPaddingBottom();
        clip.reset();
        rect.set(getPaddingLeft(), top, getPaddingLeft() + w, bottom);
        clip.addRoundRect(rect, r, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        int[] colors = colors(this);
        float x = getPaddingLeft();
        for (int i = 0; i < minutes.length; i++) {
            float seg = w * minutes[i] / total;
            paint.setColor(colors[i]);
            canvas.drawRect(x, top, x + seg, bottom, paint);
            x += seg;
        }
        canvas.restore();
    }
}
