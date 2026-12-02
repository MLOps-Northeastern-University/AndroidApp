package com.careloop.patient.debugtools;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.careloop.patient.CareLoopApp;

/**
 * Debug and staging builds only: two ways to send wrist movement without a watch. The phone's own accelerometer
 * (live), or two recorded hours from the COPS dataset (at once). Test patient only: the server scores both as the
 * patient's wrist movement, so on a real patient they would spoil the baseline.
 */
public final class PhoneToolsActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Phone movement tools");
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = Ui.column(this, scroll);
        setContentView(scroll);
        Ui.fitSystemBars(scroll);
        col.addView(Ui.text(this, "For a test patient only. What you send here is scored as this patient's wrist "
                + "movement and shows on the care team's portal.", false));

        Switch on = new Switch(this);
        on.setText("Use this phone as the watch");
        on.setEnabled(PhoneWatch.isAvailable(this));
        on.setChecked(PhoneWatch.isOn(this));
        on.setOnCheckedChangeListener((v, checked) -> run(() -> PhoneWatch.set(getApplicationContext(), checked)));
        col.addView(on, Ui.row(this, 12));
        col.addView(Ui.text(this, "Records this phone's movement and sends it like a watch, every 10 minutes. Strap the "
                + "phone to the back of the hand, screen out, top edge toward the fingers.", false));

        Switch now = new Switch(this);
        now.setText("Record now (ignore the plan's hours)");
        now.setChecked(PhoneWatch.isRecordNow(this));
        now.setOnCheckedChangeListener((v, checked) -> run(() -> PhoneWatch.setRecordNow(getApplicationContext(), checked)));
        col.addView(now, Ui.row(this, 12));
        col.addView(Ui.text(this, "The plan records from 6:00 AM to 11:00 PM. Turn this on to record at any hour.", false));

        TextView copsStatus = Ui.text(this, "Sends two recorded hours from a real Parkinson's patient (the COPS "
                + "dataset) right away, as if the watch had just recorded them.", false);
        Button cops = Ui.button(this, "Stream 2 hours of COPS data to the server", v -> {
            v.setEnabled(false);
            copsStatus.setText("Reading the COPS data...");
            CareLoopApp.io(() -> {
                String done = CopsStream.run(getApplicationContext(), line -> runOnUiThread(() -> copsStatus.setText(line)));
                runOnUiThread(() -> {
                    copsStatus.setText(done);
                    v.setEnabled(true);
                });
            });
        });
        col.addView(cops);
        col.addView(copsStatus);
    }

    /** Off the main thread: the switch, then a toast if the recorder could not start. */
    private void run(java.util.function.Supplier<String> change) {
        CareLoopApp.io(() -> {
            String problem = change.get();
            if (problem != null) runOnUiThread(() -> Toast.makeText(this, problem, Toast.LENGTH_LONG).show());
        });
    }
}
