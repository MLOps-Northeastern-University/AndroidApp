package com.careloop.patient.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import com.careloop.patient.R;

/** A small 7-day trend line. NaN values are gaps. */
public class SparklineView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float[] values = new float[0];
    private boolean warn;

    public SparklineView(Context c) { super(c); init(); }
    public SparklineView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(2.2f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        dot.setStyle(Paint.Style.FILL);
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    public void setData(float[] values, boolean warn) {
        this.values = values == null ? new float[0] : values.clone();
        this.warn = warn;
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = resolveSize(getResources().getDimensionPixelSize(R.dimen.spark_width), wSpec);
        int h = resolveSize(getResources().getDimensionPixelSize(R.dimen.spark_height), hSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int color = ChartColors.resolve(this, warn
                ? com.google.android.material.R.attr.colorTertiary
                : com.google.android.material.R.attr.colorPrimary);
        line.setColor(color);
        dot.setColor(color);

        int n = values.length;
        float lo = Float.POSITIVE_INFINITY;
        float hi = Float.NEGATIVE_INFINITY;
        int count = 0;
        int last = -1;
        for (int i = 0; i < n; i++) {
            float v = values[i];
            if (Float.isNaN(v)) continue;
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
            count++;
            last = i;
        }
        if (count == 0) return;

        float pad = dp(4);
        float left = getPaddingLeft() + pad;
        float right = getWidth() - getPaddingRight() - pad;
        float top = getPaddingTop() + pad;
        float bottom = getHeight() - getPaddingBottom() - pad;
        float stepX = n > 1 ? (right - left) / (n - 1) : 0f;

        if (count >= 2) {
            path.reset();
            boolean penDown = false;
            for (int i = 0; i < n; i++) {
                float v = values[i];
                if (Float.isNaN(v)) {
                    penDown = false;
                    continue;
                }
                float x = left + stepX * i;
                float y = yFor(v, lo, hi, top, bottom);
                if (penDown) path.lineTo(x, y); else path.moveTo(x, y);
                penDown = true;
            }
            canvas.drawPath(path, line);
        }
        float lx = n > 1 ? left + stepX * last : (left + right) / 2f;
        canvas.drawCircle(lx, yFor(values[last], lo, hi, top, bottom), dp(3.5f), dot);
    }

    private static float yFor(float v, float lo, float hi, float top, float bottom) {
        if (hi - lo < 1e-6f) return (top + bottom) / 2f;
        return bottom - (v - lo) / (hi - lo) * (bottom - top);
    }
}
