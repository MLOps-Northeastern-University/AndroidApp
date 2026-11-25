package com.careloop.patient.debugtools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** The demo screen's big, simple pictures, drawn on a Canvas: a meter, a two-part bar, and the session's timeline. */
final class DemoViews {
    private DemoViews() {}

    static final int TRACK = 0x33808080;

    /** A horizontal meter, 0 to 1, from calm teal to strong orange. */
    static final class Meter extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float value;

        Meter(Context c) { super(c); }

        void set(float v) {
            value = Math.max(0, Math.min(1, v));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            paint.setShader(null);
            paint.setColor(TRACK);
            box.set(0, 0, w, h);
            c.drawRoundRect(box, r, r, paint);
            if (value <= 0) return;
            paint.setShader(new LinearGradient(0, 0, w, 0, 0xFF26A69A, 0xFFFF7043, Shader.TileMode.CLAMP));
            box.set(0, 0, Math.max(h, w * value), h);
            c.drawRoundRect(box, r, r, paint);
        }
    }

    /** Two parts of one bar: how much of the movement is slower (1 to 4 Hz) and how much faster (4 to 8 Hz). */
    static final class Split extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float slow = Float.NaN;

        Split(Context c) { super(c); }

        /** @param share the slower part's share, 0 to 1, or NaN when there is no movement to split */
        void set(float share) {
            slow = share;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            paint.setColor(TRACK);
            box.set(0, 0, w, h);
            c.drawRoundRect(box, r, r, paint);
            if (Float.isNaN(slow)) return;
            float cut = w * slow;
            c.save();
            c.clipRect(0, 0, cut, h);
            paint.setColor(0xFF42A5F5);
            c.drawRoundRect(box, r, r, paint);
            c.restore();
            c.save();
            c.clipRect(cut, 0, w, h);
            paint.setColor(0xFFFFA726);
            c.drawRoundRect(box, r, r, paint);
            c.restore();
        }
    }

    /** The session as four coloured parts in time, filled up to where the session is now. */
    static final class Timeline extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] ends, colors;
        private float seconds = -1;

        Timeline(Context c, int[] phaseEndSeconds, int[] colors) {
            super(c);
            this.ends = phaseEndSeconds;
            this.colors = colors;
        }

        /** Seconds into the protocol, or a negative number for none (the bar is empty). */
        void set(float s) {
            seconds = s;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), total = ends[ends.length - 1], gap = 3 * getResources().getDisplayMetrics().density;
            int from = 0;
            for (int i = 0; i < ends.length; i++) {
                float x0 = w * from / total, x1 = w * ends[i] / total;
                paint.setColor(colors[i]);
                paint.setAlpha(seconds >= ends[i] ? 255 : 70);
                c.drawRect(x0, 0, Math.max(x0, x1 - gap), h, paint);
                if (seconds > from && seconds < ends[i]) {
                    paint.setAlpha(255);
                    c.drawRect(x0, 0, w * seconds / total, h, paint);
                }
                from = ends[i];
            }
        }
    }
}
