package com.careloop.patient.ui.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.google.android.material.color.MaterialColors;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The CareLoop mark, live: the patient's day as the dose ring. A 24-hour dial with midnight at the top, going
 * clockwise, broken at each of today's dose times, with a mark in each break (filled when taken, half filled when
 * some of the doses there are, hollow when still to come, amber when missed, grey when skipped). Doses at the same
 * time, or within MERGE of each other, share one break, as they are taken together. The ring fills green as doses
 * are taken: the stretch leading up to a break turns bold when everything in it is taken, and the last stretch
 * closes the circle once every dose is, so a day with every dose taken is the whole mark. A dot at now breathes
 * slowly, and the mark's symptom line sits inside, faint. The artwork is Careportal's BrandMark (64 x 64, ring
 * radius 22). A newly taken break sweeps its stretch in calmly; nothing moves when the phone's animations are off.
 */
public class DoseRingView extends View {
    public static final int LATER = 0, DUE = 1, TAKEN = 2, SKIPPED = 3, MISSED = 4;
    static final int SOME_TAKEN = 5;   // a break with more than one dose, some of them taken

    /** One dose time today and what happened to it. */
    public static final class Mark {
        public final LocalTime time;
        public final int state;
        public Mark(LocalTime time, int state) {
            this.time = time;
            this.state = state;
        }
    }

    /** One break in the ring: the doses at one time, or close together. */
    static final class Break {
        final LocalTime first, last, at;   // at: where its mark sits, midway
        final int state;
        Break(LocalTime first, LocalTime last, int state) {
            this.first = first;
            this.last = last;
            this.at = first.plusSeconds(Duration.between(first, last).getSeconds() / 2);
            this.state = state;
        }
    }

    /** Doses closer than this share a break: a break is about 45 minutes of the ring. */
    static final Duration MERGE = Duration.ofMinutes(45);
    private static final float R = 22f, STROKE = 4.8f, MARK_R = 3.9f, NOW_R = 4.2f, GAP_DEG = 11f;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF(32 - R, 32 - R, 32 + R, 32 + R);
    private final RectF markOval = new RectF();
    private final Path wavePath = new Path();
    private final int primary, amber, grey, surface;

    private List<Break> breaks = Collections.emptyList();
    private LocalTime now = LocalTime.NOON;
    private final Map<LocalTime, Float> filling = new HashMap<>();   // a break filling in, by its first time: 0 to 1
    private float breath = 1f;
    private ValueAnimator breathing;

    public DoseRingView(Context ctx) { this(ctx, null); }

    public DoseRingView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary);
        amber = MaterialColors.getColor(this, com.google.android.material.R.attr.colorTertiary);
        grey = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline);
        surface = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerLowest);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setStrokeWidth(STROKE);
        wave.setStyle(Paint.Style.STROKE);
        wave.setStrokeCap(Paint.Cap.ROUND);
        wave.setStrokeJoin(Paint.Join.ROUND);
        wave.setStrokeWidth(3.2f);
        // The mark's symptom line, as in the artwork.
        wavePath.moveTo(18, 36.5f);
        wavePath.cubicTo(22, 36.5f, 22.5f, 25.5f, 27, 25.5f);
        wavePath.cubicTo(31.5f, 25.5f, 31.5f, 35, 35, 35);
        wavePath.cubicTo(38.5f, 35, 39, 29.5f, 42, 29.5f);
        wavePath.cubicTo(44.2f, 29.5f, 45, 31, 46.5f, 31);
    }

    /** Today's doses and the time now. A break whose doses have just all been taken fills in. */
    public void setDay(List<Mark> marks, LocalTime at) {
        Map<LocalTime, Integer> before = new HashMap<>();
        for (Break b : breaks) before.put(b.first, b.state);
        breaks = group(marks);
        now = at;
        for (Break b : breaks) {
            Integer was = before.get(b.first);
            if (b.state == TAKEN && was != null && was != TAKEN) fillIn(b.first);
        }
        invalidate();
    }

    /** Doses at one time, or each within MERGE of the one before, become one break. */
    static List<Break> group(List<Mark> marks) {
        List<Mark> sorted = new ArrayList<>(marks);
        Collections.sort(sorted, (a, b) -> a.time.compareTo(b.time));
        List<Break> out = new ArrayList<>();
        List<Mark> group = new ArrayList<>();
        for (Mark m : sorted) {
            if (!group.isEmpty() && Duration.between(group.get(group.size() - 1).time, m.time).compareTo(MERGE) >= 0) {
                out.add(close(group));
                group.clear();
            }
            group.add(m);
        }
        if (!group.isEmpty()) out.add(close(group));
        return out;
    }

    private static Break close(List<Mark> group) {
        int taken = 0, due = 0, missed = 0, skipped = 0;
        for (Mark m : group) {
            if (m.state == TAKEN) taken++;
            else if (m.state == DUE) due++;
            else if (m.state == MISSED) missed++;
            else if (m.state == SKIPPED) skipped++;
        }
        int n = group.size(), state;
        if (taken == n) state = TAKEN;
        else if (taken > 0) state = SOME_TAKEN;
        else if (due > 0) state = DUE;
        else if (missed > 0) state = MISSED;
        else if (skipped == n) state = SKIPPED;
        else state = LATER;
        return new Break(group.get(0).time, group.get(n - 1).time, state);
    }

    private void fillIn(LocalTime key) {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(700);
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(v -> {
            filling.put(key, (float) v.getAnimatedValue());
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                filling.remove(key);
                invalidate();
            }
        });
        a.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        // The now dot breathes: slow, about one breath every four seconds.
        breathing = ValueAnimator.ofFloat(1f, 0.55f);
        breathing.setDuration(2000);
        breathing.setRepeatMode(ValueAnimator.REVERSE);
        breathing.setRepeatCount(ValueAnimator.INFINITE);
        breathing.addUpdateListener(v -> {
            breath = (float) v.getAnimatedValue();
            invalidate();
        });
        breathing.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (breathing != null) breathing.cancel();
        breathing = null;
        super.onDetachedFromWindow();
    }

    /** Midnight at the top, clockwise; degrees as Canvas counts them (0 at 3 o'clock). */
    private static float angle(LocalTime t) {
        return -90f + t.toSecondOfDay() / 86400f * 360f;
    }

    @Override
    protected void onDraw(Canvas c) {
        float size = Math.min(getWidth(), getHeight());
        c.save();
        c.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        c.scale(size / 64f, size / 64f);

        // The ring, broken at each break. Each stretch belongs to the break at its end and fills when all of that
        // break's doses are taken; the last one (after the last break, to midnight) fills once all are taken.
        float from = -90f;
        boolean allTaken = !breaks.isEmpty();
        for (Break b : breaks) {
            stretch(c, from, angle(b.first) - GAP_DEG / 2, b.state == TAKEN, filling.get(b.first));
            from = angle(b.last) + GAP_DEG / 2;
            if (b.state != TAKEN) allTaken = false;
        }
        Float closing = null;
        if (allTaken) {
            for (Break b : breaks) if (filling.containsKey(b.first)) closing = filling.get(b.first);
        }
        stretch(c, from, 270f, allTaken, closing);

        // The symptom line, faint: the brand, not data.
        wave.setColor(primary);
        wave.setAlpha(70);
        c.drawPath(wavePath, wave);

        // A mark in each break.
        for (Break b : breaks) {
            float d = (float) Math.toRadians(angle(b.at));
            drawMark(c, 32 + R * (float) Math.cos(d), 32 + R * (float) Math.sin(d), b);
        }

        // Now.
        float n = (float) Math.toRadians(angle(now));
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(primary);
        fill.setAlpha(Math.round(255 * breath));
        c.drawCircle(32 + R * (float) Math.cos(n), 32 + R * (float) Math.sin(n), NOW_R, fill);
        fill.setAlpha(255);
        c.restore();
    }

    /** One stretch of the ring: faint, then bold when filled; while filling, bold sweeps in from its start. */
    private void stretch(Canvas c, float a, float b, boolean filled, Float progress) {
        if (b - a < 0.5f) return;
        stroke(c, a, b, false);
        if (!filled) return;
        float f = progress == null ? 1f : progress;
        stroke(c, a, a + (b - a) * f, true);
    }

    private void stroke(Canvas c, float a, float b, boolean bold) {
        if (b - a < 0.5f) return;
        ring.setColor(primary);
        ring.setAlpha(bold ? 255 : 66);
        c.drawArc(oval, a, b - a, false, ring);
    }

    private void drawMark(Canvas c, float x, float y, Break b) {
        // A small clearing in the page colour, so each mark sits in its break.
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(surface);
        c.drawCircle(x, y, MARK_R + 1.2f, fill);
        switch (b.state) {
            case TAKEN: {
                Float f = filling.get(b.first);
                float grow = f == null ? 1f : Math.max(0f, (f - 0.6f) / 0.4f);   // after the stretch has swept in
                fill.setColor(primary);
                c.drawCircle(x, y, MARK_R * (0.35f + 0.65f * grow), fill);
                break;
            }
            case SOME_TAKEN:
                // Half filled: some of the doses here are taken.
                outline(c, x, y, 255, 2.2f);
                markOval.set(x - MARK_R + 0.8f, y - MARK_R + 0.8f, x + MARK_R - 0.8f, y + MARK_R - 0.8f);
                fill.setStyle(Paint.Style.FILL);
                fill.setColor(primary);
                c.drawArc(markOval, 90f, 180f, true, fill);
                break;
            case MISSED:
                fill.setColor(amber);
                c.drawCircle(x, y, MARK_R, fill);
                break;
            case SKIPPED:
                fill.setColor(grey);
                c.drawCircle(x, y, MARK_R * 0.8f, fill);
                break;
            default:
                outline(c, x, y, b.state == DUE ? 255 : 120, b.state == DUE ? 2.2f : 1.6f);
        }
    }

    private void outline(Canvas c, float x, float y, int alpha, float width) {
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(width);
        fill.setColor(primary);
        fill.setAlpha(alpha);
        c.drawCircle(x, y, MARK_R - 0.8f, fill);
        fill.setAlpha(255);
        fill.setStyle(Paint.Style.FILL);
    }
}
