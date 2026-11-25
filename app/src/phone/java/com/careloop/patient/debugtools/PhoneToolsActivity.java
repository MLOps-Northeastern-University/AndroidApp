package com.careloop.patient.debugtools;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.watch.AxisRemap;

/**
 * Debug and staging builds only: the phone-as-a-sensor switches and its two checks. Test patient only: the server
 * scores the phone's movement as wrist movement, so on a real patient it would spoil the baseline.
 */
public final class PhoneToolsActivity extends Activity {
    private TextView stopgapWarning;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Phone movement tools");
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = Ui.column(this, scroll);
        setContentView(scroll);
        Ui.fitSystemBars(scroll);
        col.addView(Ui.text(this, "For a test patient only. The server scores this as wrist movement. Strap the phone to the back of the "
                + "hand that the condition affects more, screen out, top edge toward the fingers.", false));
        col.addView(Ui.text(this, "Axes: " + AxisRemap.PHONE.describe() + "  (determinant " + (int) AxisRemap.PHONE.determinant()
                + ", no mirroring)", true));

        Switch on = new Switch(this);
        on.setText("Use this phone as the watch");
        on.setEnabled(PhoneWatch.isAvailable(this));
        on.setChecked(PhoneWatch.isOn(this));
        on.setOnCheckedChangeListener((v, checked) -> run(() -> PhoneWatch.set(getApplicationContext(), checked)));
        col.addView(on, Ui.row(this, 12));

        Switch now = new Switch(this);
        now.setText("Record now (ignore the plan's hours)");
        now.setChecked(PhoneWatch.isRecordNow(this));
        now.setOnCheckedChangeListener((v, checked) -> run(() -> PhoneWatch.setRecordNow(getApplicationContext(), checked)));
        col.addView(now, Ui.row(this, 12));

        Switch stopgap = new Switch(this);
        stopgap.setText("Orientation stopgap: add " + AxisRemap.STOPGAP_BIAS_X_G + " g to X");
        stopgap.setChecked(PhoneWatch.isStopgapOn(this));
        stopgapWarning = Ui.text(this, "Raw gravity altered, test patient only.", false);
        stopgapWarning.setVisibility(PhoneWatch.isStopgapOn(this) ? android.view.View.VISIBLE : android.view.View.GONE);
        stopgap.setOnCheckedChangeListener((v, checked) -> {
            stopgapWarning.setVisibility(checked ? android.view.View.VISIBLE : android.view.View.GONE);
            run(() -> PhoneWatch.setStopgap(getApplicationContext(), checked));
        });
        col.addView(stopgap, Ui.row(this, 12));
        col.addView(stopgapWarning);

        col.addView(Ui.button(this, "Orientation check (4 poses)", v ->
                startActivity(new android.content.Intent(this, OrientationCheckActivity.class))));
        col.addView(Ui.button(this, "Movement demo (2 minutes)", v ->
                startActivity(new android.content.Intent(this, MovementDemoActivity.class))));
    }

    /** Off the main thread: the switch, then a toast if the recorder could not start. */
    private void run(java.util.function.Supplier<String> change) {
        CareLoopApp.io(() -> {
            String problem = change.get();
            if (problem != null) runOnUiThread(() -> Toast.makeText(this, problem, Toast.LENGTH_LONG).show());
        });
    }
}
