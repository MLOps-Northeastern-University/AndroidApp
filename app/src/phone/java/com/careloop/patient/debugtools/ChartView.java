package com.careloop.patient.debugtools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.careloop.patient.ui.widget.ChartColors;

/** A plain line chart of the newest values, drawn on a Canvas (the app has no chart library). Thread-safe to feed. */
final class ChartView extends View {
    private final float[] values;
    private int count, next;
    private float max;
    private float[] markers;   // vertical lines at these fractions of the width, or null
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    /** @param points how many of the newest values are shown; @param max the top of the scale (values clip there) */
    ChartView(Context ctx, int points, float max) {
        super(ctx);
        values = new float[points];
        this.max = max;
        float d = ctx.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * d);
        axis.setStrokeWidth(1 * d);
    }

    synchronized void push(float v) {
        values[next] = v;
        next = (next + 1) % values.length;
        if (count < values.length) count++;
    }

    /** Faint vertical lines, for example where the session's parts change. */
    synchronized void setMarkers(float[] fractions) {
        markers = fractions;
        postInvalidate();
    }

    synchronized void clear() {
        count = 0;
        next = 0;
    }

    @Override
    protected synchronized void onDraw(Canvas c) {
        line.setColor(ChartColors.resolve(this, androidx.appcompat.R.attr.colorPrimary));
        axis.setColor(ChartColors.resolve(this, com.google.android.material.R.attr.colorOutlineVariant));
        float w = getWidth(), h = getHeight();
        c.drawLine(0, h - 1, w, h - 1, axis);
        if (markers != null) for (float f : markers) c.drawLine(w * f, 0, w * f, h, axis);
        if (count < 2) return;
        path.rewind();
        int start = count < values.length ? 0 : next;
        for (int i = 0; i < count; i++) {
            float v = Math.min(max, Math.max(0, values[(start + i) % values.length]));
            float x = w * i / (values.length - 1), y = h - 2 - (h - 4) * v / max;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        c.drawPath(path, line);
    }
}
