package com.careloop.patient.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.core.content.res.ResourcesCompat;

import com.careloop.patient.R;

/** A daily line over the patient's own baseline band. NaN values are gaps. */
public class BandLineChartView extends View {

    public static final class Data {
        public float[] values = new float[0];
        public String[] labels = new String[0];
        public float base;
        public float band;
        public float minY;
        public float maxY = 1f;
        public float[] yTicks = new float[0];
    }

    private final Paint bandFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baseLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint yText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint xText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint point = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Data data;

    public BandLineChartView(Context c) { super(c); init(); }
    public BandLineChartView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        Typeface tf = isInEditMode() ? null : ResourcesCompat.getFont(getContext(), R.font.atkinson);
        if (tf == null) tf = Typeface.DEFAULT;
        bandFill.setStyle(Paint.Style.FILL);
        baseLine.setStyle(Paint.Style.STROKE);
        baseLine.setStrokeWidth(dp(1.2f));
        baseLine.setPathEffect(new DashPathEffect(new float[] {dp(4), dp(4)}, 0));
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(dp(1));
        yText.setTextSize(sp(11));
        yText.setTextAlign(Paint.Align.RIGHT);
        yText.setTypeface(tf);
        xText.setTextSize(sp(11));
        xText.setTextAlign(Paint.Align.CENTER);
        xText.setTypeface(tf);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(2.2f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        point.setStyle(Paint.Style.FILL);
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
        int primaryContainer = ChartColors.resolve(this, com.google.android.material.R.attr.colorPrimaryContainer);
        int tertiary = ChartColors.resolve(this, com.google.android.material.R.attr.colorTertiary);
        int onSurface = ChartColors.resolve(this, com.google.android.material.R.attr.colorOnSurface);
        int outlineVariant = ChartColors.resolve(this, com.google.android.material.R.attr.colorOutlineVariant);
        int onSurfaceVariant = ChartColors.resolve(this, com.google.android.material.R.attr.colorOnSurfaceVariant);
        bandFill.setColor(primaryContainer);
        baseLine.setColor(primary);
        grid.setColor(outlineVariant);
        yText.setColor(onSurfaceVariant);
        xText.setColor(onSurfaceVariant);
        line.setColor(onSurface);

        float left = getPaddingLeft() + dp(34);
        float right = getWidth() - getPaddingRight() - dp(8);
        float top = getPaddingTop() + dp(16);
        float bottom = getHeight() - getPaddingBottom() - dp(22);

        // 1. Band
        canvas.drawRect(left, y(data.base + data.band, top, bottom), right,
                y(data.base - data.band, top, bottom), bandFill);
        // 2. Baseline
        float by = y(data.base, top, bottom);
        canvas.drawLine(left, by, right, by, baseLine);
        // 3. Grid
        for (float t : data.yTicks) {
            float gy = y(t, top, bottom);
            canvas.drawLine(left, gy, right, gy, grid);
            canvas.drawText(String.valueOf(Math.round(t)), left - dp(6),
                    gy - (yText.descent() + yText.ascent()) / 2f, yText);
        }

        int n = data.values.length;
        float inset = dp(10);
        float px0 = left + inset;
        float px1 = right - inset;
        float stepX = n > 1 ? (px1 - px0) / (n - 1) : 0f;
        int last = -1;
        for (int i = 0; i < n; i++) if (!Float.isNaN(data.values[i])) last = i;

        // 4. Line
        path.reset();
        boolean penDown = false;
        for (int i = 0; i < n; i++) {
            float v = data.values[i];
            if (Float.isNaN(v)) {
                penDown = false;
                continue;
            }
            float x = n > 1 ? px0 + stepX * i : (px0 + px1) / 2f;
            float yy = y(v, top, bottom);
            if (penDown) path.lineTo(x, yy); else path.moveTo(x, yy);
            penDown = true;
        }
        canvas.drawPath(path, line);

        // 5. Points
        for (int i = 0; i < n; i++) {
            float v = data.values[i];
            if (Float.isNaN(v)) continue;
            boolean outside = v > data.base + data.band || v < data.base - data.band;
            point.setColor(outside ? tertiary : onSurface);
            float x = n > 1 ? px0 + stepX * i : (px0 + px1) / 2f;
            canvas.drawCircle(x, y(v, top, bottom), i == last ? dp(4.5f) : dp(3), point);
        }

        // 6. X labels
        for (int i = 0; i < n && i < data.labels.length; i++) {
            String l = data.labels[i];
            if (l == null || l.isEmpty()) continue;
            float x = n > 1 ? px0 + stepX * i : (px0 + px1) / 2f;
            canvas.drawText(l, x, bottom + dp(16), xText);
        }
    }

    private float y(float v, float top, float bottom) {
        float range = data.maxY - data.minY;
        if (range <= 0f) return (top + bottom) / 2f;
        float c = Math.max(data.minY, Math.min(v, data.maxY));
        return bottom - (c - data.minY) / range * (bottom - top);
    }
}
