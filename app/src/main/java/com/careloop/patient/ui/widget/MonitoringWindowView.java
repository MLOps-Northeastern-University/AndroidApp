package com.careloop.patient.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

public class MonitoringWindowView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int totalDays = 45;
    private int currentDay = 1;
    private Integer tickColor;   // null = ?attr/colorOnPrimary

    public MonitoringWindowView(Context c) { super(c); }
    public MonitoringWindowView(Context c, AttributeSet a) { super(c, a); }

    public void setWindow(int totalDays, int currentDay) {
        this.totalDays = Math.max(1, totalDays);
        this.currentDay = Math.max(0, Math.min(currentDay, this.totalDays));
        invalidate();
    }

    public void setTickColor(int color) { tickColor = color; invalidate(); }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = resolveSize((int) dp(42), hSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int base = tickColor != null ? tickColor
                : ChartColors.resolve(this, com.google.android.material.R.attr.colorOnPrimary);
        float gap = dp(3);
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        boolean hasToday = currentDay >= 1 && currentDay <= totalDays;
        float units = totalDays + (hasToday ? 0.6f : 0f);
        float unit = (width - gap * (totalDays - 1)) / units;
        float x = getPaddingLeft();
        float bottom = getHeight() - getPaddingBottom();
        float radius = dp(2);
        for (int d = 1; d <= totalDays; d++) {
            boolean today = d == currentDay;
            float w = today ? unit * 1.6f : unit;
            float h = today ? dp(42) : (d % 7 == 0 ? dp(28) : dp(20));
            int alpha = d <= currentDay ? 255 : 72;
            paint.setColor(base);
            paint.setAlpha(alpha);
            rect.set(x, bottom - h, x + w, bottom);
            canvas.drawRoundRect(rect, radius, radius, paint);
            x += w + gap;
        }
    }
}
