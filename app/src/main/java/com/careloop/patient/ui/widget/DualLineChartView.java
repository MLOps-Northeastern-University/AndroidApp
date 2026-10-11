package com.careloop.patient.ui.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.core.content.res.ResourcesCompat;

import com.careloop.patient.R;

/** Two daily lines (e.g. blood pressure top and bottom numbers) with a small legend. NaN values are gaps. */
public class DualLineChartView extends View {
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint yText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint xText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint point = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private float[] top = new float[0];
    private float[] bottom = new float[0];
    private String[] labels = new String[0];
    private float minY;
    private float maxY = 1f;
    private float[] yTicks = new float[0];
    private String topLabel = "";
    private String bottomLabel = "";

    public DualLineChartView(Context c) { super(c); init(); }
    public DualLineChartView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        Typeface tf = isInEditMode() ? null : ResourcesCompat.getFont(getContext(), R.font.atkinson);
        if (tf == null) tf = Typeface.DEFAULT;
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(dp(1));
        yText.setTextSize(sp(11));
        yText.setTextAlign(Paint.Align.RIGHT);
        yText.setTypeface(tf);
        xText.setTextSize(sp(11));
        xText.setTextAlign(Paint.Align.CENTER);
        xText.setTypeface(tf);
        legendText.setTextSize(sp(11));
        legendText.setTypeface(tf);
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

    public void setData(float[] top, float[] bottom, String[] labels, float minY, float maxY, float[] yTicks,
                        String topLabel, String bottomLabel) {
        this.top = top == null ? new float[0] : top.clone();
        this.bottom = bottom == null ? new float[0] : bottom.clone();
        this.labels = labels == null ? new String[0] : labels.clone();
        this.minY = minY;
        this.maxY = maxY;
        this.yTicks = yTicks == null ? new float[0] : yTicks.clone();
        this.topLabel = topLabel == null ? "" : topLabel;
        this.bottomLabel = bottomLabel == null ? "" : bottomLabel;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int n = Math.max(top.length, bottom.length);
        if (n == 0) return;
        int primary = ChartColors.resolve(this, com.google.android.material.R.attr.colorPrimary);
        int tertiary = ChartColors.resolve(this, com.google.android.material.R.attr.colorTertiary);
        int outlineVariant = ChartColors.resolve(this, com.google.android.material.R.attr.colorOutlineVariant);
        int onSurfaceVariant = ChartColors.resolve(this, com.google.android.material.R.attr.colorOnSurfaceVariant);
        grid.setColor(outlineVariant);
        yText.setColor(onSurfaceVariant);
        xText.setColor(onSurfaceVariant);
        legendText.setColor(onSurfaceVariant);

        float left = getPaddingLeft() + dp(34);
        float right = getWidth() - getPaddingRight() - dp(8);
        float topY = getPaddingTop() + dp(16);
        float bottomY = getHeight() - getPaddingBottom() - dp(22);

        for (float t : yTicks) {
            float gy = y(t, topY, bottomY);
            canvas.drawLine(left, gy, right, gy, grid);
            canvas.drawText(String.valueOf(Math.round(t)), left - dp(6), gy - (yText.descent() + yText.ascent()) / 2f, yText);
        }

        float inset = dp(10);
        float px0 = left + inset;
        float px1 = right - inset;
        float stepX = n > 1 ? (px1 - px0) / (n - 1) : 0f;
        series(canvas, top, n, px0, px1, stepX, topY, bottomY, primary);
        series(canvas, bottom, n, px0, px1, stepX, topY, bottomY, tertiary);

        for (int i = 0; i < n && i < labels.length; i++) {
            String l = labels[i];
            if (l == null || l.isEmpty()) continue;
            float x = n > 1 ? px0 + stepX * i : (px0 + px1) / 2f;
            canvas.drawText(l, x, bottomY + dp(16), xText);
        }

        // Legend: two 10dp dots with labels, top-left above the plot.
        float lx = left;
        float ly = getPaddingTop() + dp(6);
        float r = dp(5);
        float textY = ly - (legendText.descent() + legendText.ascent()) / 2f;
        point.setColor(primary);
        canvas.drawCircle(lx + r, ly, r, point);
        canvas.drawText(topLabel, lx + 2 * r + dp(4), textY, legendText);
        lx += 2 * r + dp(4) + legendText.measureText(topLabel) + dp(12);
        point.setColor(tertiary);
        canvas.drawCircle(lx + r, ly, r, point);
        canvas.drawText(bottomLabel, lx + 2 * r + dp(4), textY, legendText);
    }

    private void series(Canvas canvas, float[] values, int n, float px0, float px1, float stepX,
                        float topY, float bottomY, int color) {
        line.setColor(color);
        point.setColor(color);
        path.reset();
        boolean penDown = false;
        for (int i = 0; i < values.length; i++) {
            float v = values[i];
            if (Float.isNaN(v)) {
                penDown = false;
                continue;
            }
            float x = n > 1 ? px0 + stepX * i : (px0 + px1) / 2f;
            float yy = y(v, topY, bottomY);
            if (penDown) path.lineTo(x, yy); else path.moveTo(x, yy);
            penDown = true;
        }
        canvas.drawPath(path, line);
        for (int i = 0; i < values.length; i++) {
            if (Float.isNaN(values[i])) continue;
            float x = n > 1 ? px0 + stepX * i : (px0 + px1) / 2f;
            canvas.drawCircle(x, y(values[i], topY, bottomY), dp(3), point);
        }
    }

    private float y(float v, float topY, float bottomY) {
        float range = maxY - minY;
        if (range <= 0f) return (topY + bottomY) / 2f;
        float c = Math.max(minY, Math.min(v, maxY));
        return bottomY - (c - minY) / range * (bottomY - topY);
    }
}
