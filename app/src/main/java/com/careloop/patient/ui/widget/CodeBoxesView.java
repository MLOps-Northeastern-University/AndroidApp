package com.careloop.patient.ui.widget;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.careloop.patient.R;
import com.google.android.material.color.MaterialColors;

import java.util.Locale;

/**
 * The enrollment code as eight boxes in two groups of four, like a one-time password. One hidden field takes the
 * typing, so pasting a whole code, the keyboard's delete key, and TalkBack all work as in a normal text field;
 * the boxes only show it. Letters are made capitals and anything that is not a letter or digit is dropped.
 */
public class CodeBoxesView extends FrameLayout {
    public static final int LENGTH = 8;
    private static final int GROUP = 4;

    public interface OnComplete { void complete(String code); }

    private final EditText input;
    private final TextView[] boxes = new TextView[LENGTH];
    private OnComplete onComplete;
    private boolean error;
    private boolean enabled = true;
    private String last = "";

    public CodeBoxesView(@NonNull Context ctx) { this(ctx, null); }

    public CodeBoxesView(@NonNull Context ctx, @Nullable AttributeSet attrs) {
        super(ctx, attrs);
        float dp = getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for (int i = 0; i < LENGTH; i++) {
            if (i == GROUP) {
                TextView dash = new TextView(ctx);
                dash.setText("–");
                dash.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
                dash.setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant));
                dash.setPadding((int) (4 * dp), 0, (int) (4 * dp), 0);
                row.addView(dash);
            }
            TextView b = new TextView(ctx);
            b.setGravity(Gravity.CENTER);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            b.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            b.setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (56 * dp), 1f);
            lp.setMarginStart((int) (3 * dp));
            lp.setMarginEnd((int) (3 * dp));
            row.addView(b, lp);
            boxes[i] = b;
        }
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Over the boxes and see-through: taps reach it, and TalkBack reads it as the one code field.
        input = new EditText(ctx);
        input.setId(R.id.code_boxes_input);
        input.setAlpha(0f);
        input.setCursorVisible(false);
        input.setBackground(null);
        input.setTextColor(0);
        input.setLongClickable(true);   // long press for Paste
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);   // no suggestions, letters and digits
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        input.setContentDescription(ctx.getString(R.string.enroll_hint));
        input.setFilters(new InputFilter[] {(src, start, end, dst, ds, de) -> {
            StringBuilder ok = new StringBuilder();
            for (int i = start; i < end; i++) {
                char c = Character.toUpperCase(src.charAt(i));
                if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) ok.append(c);
            }
            int room = LENGTH - (dst.length() - (de - ds));
            return ok.length() > room ? ok.substring(0, Math.max(0, room)) : ok.toString();
        }});
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                String now = s.toString();
                if (!now.equals(last)) setError(false);
                boolean justFull = now.length() == LENGTH && last.length() < LENGTH;
                last = now;
                draw();
                if (justFull && onComplete != null) onComplete.complete(code());
            }
        });
        input.setOnFocusChangeListener((v, has) -> draw());
        // Always typing at the end: a tap on the hidden text must not put the caret in the middle.
        input.setOnClickListener(v -> input.setSelection(input.length()));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (input.getSelectionEnd() != s.length()) input.setSelection(s.length());
            }
        });
        addView(input, new LayoutParams(LayoutParams.MATCH_PARENT, (int) (56 * dp)));
        draw();
    }

    public void setOnComplete(OnComplete f) { onComplete = f; }

    public EditText input() { return input; }

    /** The code as the sheet prints it, "K7QM-3XPA". Shorter while it is being typed. */
    public String code() {
        String raw = input.getText().toString().toUpperCase(Locale.ROOT);
        return raw.length() > GROUP ? raw.substring(0, GROUP) + "-" + raw.substring(GROUP) : raw;
    }

    public boolean isComplete() { return input.length() == LENGTH; }

    /** Red boxes for a code that was refused. Typing again clears it. */
    public void setError(boolean on) {
        if (error == on) return;
        error = on;
        draw();
    }

    @Override
    public void setEnabled(boolean on) {
        super.setEnabled(on);
        enabled = on;
        input.setEnabled(on);
        draw();
    }

    /** Puts the caret in and opens the keyboard. */
    public void focus() {
        input.requestFocus();
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
    }

    private void draw() {
        float dp = getResources().getDisplayMetrics().density;
        String s = input.getText().toString();
        int primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary);
        int outline = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline);
        int err = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError);
        int fill = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceContainerHigh);
        boolean focused = input.hasFocus();
        for (int i = 0; i < LENGTH; i++) {
            boolean here = focused && enabled && i == Math.min(s.length(), LENGTH - 1) && !error;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(12 * dp);
            g.setColor(i < s.length() ? fill : 0);
            g.setStroke((int) ((here || error ? 2 : 1) * dp), error ? err : here ? primary : outline);
            boxes[i].setBackground(g);
            boxes[i].setText(i < s.length() ? String.valueOf(s.charAt(i)) : "");
            boxes[i].setAlpha(enabled ? 1f : 0.5f);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        focus();
        return true;
    }
}
