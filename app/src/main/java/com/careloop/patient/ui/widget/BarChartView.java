package com.careloop.patient.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.core.content.res.ResourcesCompat;

import com.careloop.patient.R;

/** Daily bars with an optional goal line. NaN values are skipped. */
public class BarChartView extends View {

    public interface YFormatter { String format(float v); }

    public static final class Data {
        public float[] values = new float[0];
        public String[] labels = new String[0];
        public float goal = Float.NaN;
        public String goalLabel;
        public int todayIndex = -1;
        public float maxY = 1f;
        public float[] yTicks = new float[0];
        public YFormatter fmt;
    }

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint yText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint xText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayBar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private Data data;

    public BarChartView(Context c) { super(c); init(); }
    public BarChartView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        Typeface regular = typeface(Typeface.NORMAL);
        Typeface bold = typeface(Typeface.BOLD);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(dp(1));
        yText.setTextSize(sp(11));
        yText.setTextAlign(Paint.Align.RIGHT);
        yText.setTypeface(regular);
        xText.setTextSize(sp(11));
        xText.setTextAlign(Paint.Align.CENTER);
        xText.setTypeface(regular);
        bar.setStyle(Paint.Style.FILL);
        todayBar.setStyle(Paint.Style.STROKE);
        todayBar.setStrokeWidth(dp(2));
        todayBar.setPathEffect(new DashPathEffect(new float[] {dp(4), dp(3)}, 0));
        goalLine.setStyle(Paint.Style.STROKE);
        goalLine.setStrokeWidth(dp(1.5f));
        goalLine.setPathEffect(new DashPathEffect(new float[] {dp(5), dp(4)}, 0));
        goalText.setTextSize(sp(12));
        goalText.setTextAlign(Paint.Align.RIGHT);
        goalText.setTypeface(bold);
    }

    private Typeface typeface(int style) {
        Typeface base = isInEditMode() ? null : ResourcesCompat.getFont(getContext(), R.font.atkinson);
        if (base == null) base = Typeface.DEFAULT;
        return Typeface.create(base, style);
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    public void setData(Data d) {
        this.data = d;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (data == null || data.values.length == 0) return;
        int primary = ChartColors.resolve(this, com.google.android.material.R.attr.colorPrimary);
        int tertiary = ChartColors.resolve(this, com.google.android.material.R.attr.colorTertiary);
        int outlineVariant = ChartColors.resolve(this, com.google.android.material.R.attr.colorOutlineVariant);
        int onSurfaceVariant = ChartColors.resolve(this, com.google.android.material.R.attr.colorOnSurfaceVariant);
        grid.setColor(outlineVariant);
        yText.setColor(onSurfaceVariant);
        xText.setColor(onSurfaceVariant);
        todayBar.setColor(primary);
        goalLine.setColor(tertiary);
        goalText.setColor(tertiary);

        float left = getPaddingLeft() + dp(34);
        float right = getWidth() - getPaddingRight() - dp(8);
        float top = getPaddingTop() + dp(16);
        float bottom = getHeight() - getPaddingBottom() - dp(22);
        float plotW = right - left;
        float maxY = data.maxY <= 0f ? 1f : data.maxY;

        for (float t : data.yTicks) {
            float y = y(t, maxY, top, bottom);
            canvas.drawLine(left, y, right, y, grid);
            String label = data.fmt != null ? data.fmt.format(t) : String.valueOf((int) t);
            canvas.drawText(label, left - dp(6), y - (yText.descent() + yText.ascent()) / 2f, yText);
        }

        int n = data.values.length;
        float slot = plotW / n;
        float barW = Math.max(dp(2), slot * 0.56f);
        float radius = dp(3);
        boolean hasGoal = !Float.isNaN(data.goal);
        for (int i = 0; i < n; i++) {
            float cx = left + slot * i + slot / 2f;
            float v = data.values[i];
            if (!Float.isNaN(v)) {
                rect.set(cx - barW / 2f, y(v, maxY, top, bottom), cx + barW / 2f, bottom);
                if (i == data.todayIndex) {
                    canvas.drawRoundRect(rect, radius, radius, todayBar);
                } else {
                    boolean strong = hasGoal ? v >= data.goal : i == n - 1;
                    bar.setColor(primary);
                    bar.setAlpha(strong ? 255 : 128);
                    canvas.drawRoundRect(rect, radius, radius, bar);
                }
            }
            if (i < data.labels.length && data.labels[i] != null && !data.labels[i].isEmpty()) {
                canvas.drawText(data.labels[i], cx, bottom + dp(16), xText);
            }
        }

        if (hasGoal) {
            float gy = y(data.goal, maxY, top, bottom);
            canvas.drawLine(left, gy, right, gy, goalLine);
            if (data.goalLabel != null) canvas.drawText(data.goalLabel, right, gy - dp(5), goalText);
        }
    }

    private static float y(float v, float maxY, float top, float bottom) {
        float c = Math.max(0f, Math.min(v, maxY));
        return bottom - c / maxY * (bottom - top);
    }
}
