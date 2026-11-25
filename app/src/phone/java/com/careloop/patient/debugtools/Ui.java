package com.careloop.patient.debugtools;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Just enough view building for the phone tools' plain screens (debug and staging only, so no layout files). */
final class Ui {
    private Ui() {}

    static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    /** A scrolling column with a 16 dp margin. */
    static LinearLayout column(Context c, ScrollView holder) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 16);
        col.setPadding(p, p, p, p);
        holder.addView(col);
        return col;
    }

    /** The screens draw edge to edge: keep the content out from under the status bar, cutout and navigation bar. */
    static void fitSystemBars(View root) {
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets b = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsets.CONSUMED;
        });
        root.requestApplyInsets();
    }

    /** A full-width view with a vertical gap above it. */
    static LinearLayout.LayoutParams row(Context c, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topDp);
        return lp;
    }

    static TextView text(Context c, String s, boolean mono) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(mono ? 12 : 15);
        if (mono) t.setTypeface(Typeface.MONOSPACE);
        t.setPadding(0, dp(c, 6), 0, dp(c, 6));
        return t;
    }

    static Button button(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        b.setMinHeight(dp(c, 52));
        b.setLayoutParams(row(c, 12));
        return b;
    }
}
