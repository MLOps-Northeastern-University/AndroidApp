package com.careloop.patient.wear;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart, the recorder comes back on if the phone and the patient still want it. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) RecorderService.poke(ctx);
    }
}
