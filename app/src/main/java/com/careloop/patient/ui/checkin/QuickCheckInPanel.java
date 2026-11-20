package com.careloop.patient.ui.checkin;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.StringRes;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.checkin.QuickCheckIns;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.pack.QuickCheckIn;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.databinding.ViewQuickCheckinBinding;
import com.careloop.patient.ui.Format;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * The movement check-in, one question at a time: how was your movement (stiff or slow, good, extra), how much,
 * any shaking, and did you freeze or fall. Plain words on big buttons; the answers are the pack's options.
 */
public final class QuickCheckInPanel {
    public interface Listener {
        /** The answers were saved. {@code hits} are the safety rules they matched (a fall). */
        void sent(List<SafetyRule> hits);
    }

    public static final int STEP_MOVE = 0, STEP_HOW_MUCH = 1, STEP_TREMOR = 2, STEP_MORE = 3, STEP_DONE = 4;

    private final ViewQuickCheckinBinding b;
    private final QuickCheckIn quick;
    public final Instant hour;
    private final String trigger;
    private final Listener listener;
    private final Deque<Integer> back = new ArrayDeque<>();
    private QuickCheckIn.Reply reply = new QuickCheckIn.Reply();
    private int sign;   // -1 stiff or slow, 1 extra movement
    private int step = -1;
    private boolean sending;

    public QuickCheckInPanel(ViewQuickCheckinBinding b, QuickCheckIn quick, Instant hour, String trigger, Listener listener) {
        this.b = b;
        this.quick = quick;
        this.hour = hour;
        this.trigger = trigger == null ? CheckInResponse.TRIGGER_PATIENT : trigger;
        this.listener = listener;
        b.quickBack.setOnClickListener(v -> {
            if (!back.isEmpty()) show(back.pop(), false);
        });
    }

    public int step() { return step; }

    /** True once the patient has tapped something, so a refresh of the screen leaves the panel alone. */
    public boolean started() { return step > STEP_MOVE || sending; }

    /** From the first question, or with its answer given already (from a notification: -1, 0, or 1). */
    public void start(Integer move) {
        back.clear();
        reply = new QuickCheckIn.Reply();
        sending = false;
        if (move == null) show(STEP_MOVE, false);
        else moved(move);
    }

    private void moved(int move) {
        back.push(step >= 0 ? step : STEP_MOVE);   // from a notification, Back still reaches the first question
        if (move == 0) {
            reply.movement = 0;
            afterMovement();
        } else {
            sign = move < 0 ? -1 : 1;
            show(STEP_HOW_MUCH, true);
        }
    }

    private void afterMovement() {
        if (quick.tremor != null) show(STEP_TREMOR, true);
        else afterTremor();
    }

    private void afterTremor() {
        if (quick.freezing != null || quick.fall != null) show(STEP_MORE, true);
        else send();
    }

    private void go(int from, Runnable next) {
        back.push(from);
        next.run();
    }

    private void show(int next, boolean forward) {
        int was = step;
        step = next;
        if (was < 0 || !animatorsOn()) {
            build();
            return;
        }
        float dy = (forward ? 1 : -1) * 12 * b.getRoot().getResources().getDisplayMetrics().density;
        b.quickBody.animate().cancel();
        b.quickBody.animate().alpha(0f).translationY(-dy / 2).setDuration(110).withEndAction(() -> {
            build();
            b.quickBody.setTranslationY(dy);
            b.quickBody.animate().alpha(1f).translationY(0f).setDuration(240)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }).start();
    }

    private void build() {
        Context ctx = b.getRoot().getContext();
        b.quickDone.setVisibility(View.GONE);
        b.quickBody.setVisibility(View.VISIBLE);
        b.quickOptions.removeAllViews();
        b.quickBack.setVisibility(back.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        b.quickSide.setVisibility(View.GONE);
        String span = Format.hourSpan(ctx, hour);
        switch (step) {
            case STEP_MOVE:
                b.quickTitle.setText(CheckInResponse.TRIGGER_AFTER_DOSE.equals(trigger)
                        ? R.string.quick_title_after_dose : R.string.quick_title);
                b.quickHint.setText(ctx.getString(R.string.quick_hint_hour, span));
                option(R.string.quick_stiff, () -> moved(-1));
                option(R.string.quick_good, () -> moved(0));
                option(R.string.quick_extra, () -> moved(1));
                if (quick.asksAsleep()) {
                    b.quickSide.setVisibility(View.VISIBLE);
                    b.quickSide.setText(R.string.quick_asleep);
                    b.quickSide.setOnClickListener(v -> {
                        back.push(step);
                        reply.asleep = true;
                        reply.movement = null;
                        send();
                    });
                }
                break;
            case STEP_HOW_MUCH:
                b.quickTitle.setText(sign < 0 ? R.string.quick_how_stiff : R.string.quick_how_extra);
                b.quickHint.setText(ctx.getString(R.string.quick_hint_same_hour, span));
                amount(R.string.quick_a_little, QuickCheckIn.A_LITTLE);
                amount(R.string.quick_bothered, QuickCheckIn.BOTHERED);
                amount(sign < 0 ? R.string.quick_severe_stiff : R.string.quick_severe_extra, QuickCheckIn.SEVERE);
                break;
            case STEP_TREMOR:
                b.quickTitle.setText(R.string.quick_tremor);
                b.quickHint.setText(ctx.getString(R.string.quick_hint_same_hour, span));
                tremor(R.string.quick_tremor_none, QuickCheckIn.TREMOR_NONE);
                tremor(R.string.quick_tremor_slight, QuickCheckIn.TREMOR_SLIGHT);
                tremor(R.string.quick_tremor_severe, QuickCheckIn.TREMOR_SEVERE);
                break;
            case STEP_MORE:
                b.quickTitle.setText(R.string.quick_more);
                b.quickHint.setText(R.string.quick_more_hint);
                reply.froze = quick.freezing == null ? null : Boolean.FALSE;
                reply.fell = quick.fall == null ? null : Boolean.FALSE;
                if (quick.freezing != null) toggle(R.string.quick_froze, on -> reply.froze = on);
                if (quick.fall != null) toggle(R.string.quick_fell, on -> reply.fell = on);
                MaterialButton send = (MaterialButton) LayoutInflater.from(ctx)
                        .inflate(R.layout.item_quick_option, b.quickOptions, false);
                send.setText(R.string.quick_send);
                send.setGravity(android.view.Gravity.CENTER);
                send.setBackgroundTintList(ColorStateList.valueOf(
                        MaterialColors.getColor(send, androidx.appcompat.R.attr.colorPrimary)));
                send.setTextColor(MaterialColors.getColor(send, com.google.android.material.R.attr.colorOnPrimary));
                send.setOnClickListener(v -> send());
                b.quickOptions.addView(send);
                break;
            default:
                break;
        }
    }

    private void option(@StringRes int text, Runnable then) {
        MaterialButton o = (MaterialButton) LayoutInflater.from(b.getRoot().getContext())
                .inflate(R.layout.item_quick_option, b.quickOptions, false);
        o.setText(text);
        o.setOnClickListener(v -> {
            if (!sending) then.run();
        });
        b.quickOptions.addView(o);
    }

    private void amount(@StringRes int text, int size) {
        option(text, () -> go(STEP_HOW_MUCH, () -> {
            reply.movement = sign * size;
            afterMovement();
        }));
    }

    private void tremor(@StringRes int text, int score) {
        option(text, () -> go(STEP_TREMOR, () -> {
            reply.tremor = score;
            afterTremor();
        }));
    }

    private interface OnToggle { void set(boolean on); }

    private void toggle(@StringRes int text, OnToggle onToggle) {
        MaterialButton t = (MaterialButton) LayoutInflater.from(b.getRoot().getContext())
                .inflate(R.layout.item_quick_toggle, b.quickOptions, false);
        t.setText(text);
        int on = MaterialColors.getColor(t, androidx.appcompat.R.attr.colorPrimary);
        t.addOnCheckedChangeListener((btn, checked) -> {
            btn.setIconTint(ColorStateList.valueOf(checked ? on : android.graphics.Color.TRANSPARENT));
            onToggle.set(checked);
        });
        b.quickOptions.addView(t);
    }

    private void send() {
        if (sending) return;
        sending = true;
        Context app = b.getRoot().getContext().getApplicationContext();
        QuickCheckIn.Reply r = reply;
        CareLoopApp.io(() -> {
            List<SafetyRule> hits = QuickCheckIns.submit(app, quick, quick.answers(r), hour, trigger);
            CareLoopApp.notifyChanged();
            CareLoopApp.main(() -> {
                showDone(true);
                listener.sent(hits);
            });
        });
    }

    /** The thank-you, with when the next hour can be told. {@code fresh}: just sent, so the tick eases in. */
    public void showDone(boolean fresh) {
        step = STEP_DONE;
        Context ctx = b.getRoot().getContext();
        b.quickBody.animate().cancel();
        b.quickBody.setVisibility(View.GONE);
        b.quickBody.setAlpha(1f);
        b.quickBody.setTranslationY(0f);
        b.quickDone.setVisibility(View.VISIBLE);
        java.time.LocalTime next = hour.plusSeconds(2 * 3600).atZone(ZoneId.systemDefault()).toLocalTime();
        b.quickDoneText.setText(ctx.getString(R.string.quick_done_text, Format.time(next)));
        if (fresh && animatorsOn()) {
            View mark = b.quickDoneMark;
            mark.setScaleX(0.6f);
            mark.setScaleY(0.6f);
            mark.setAlpha(0f);
            mark.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
    }

    static boolean animatorsOn() { return ValueAnimator.areAnimatorsEnabled(); }
}
