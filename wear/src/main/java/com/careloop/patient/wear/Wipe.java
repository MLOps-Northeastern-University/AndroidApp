package com.careloop.patient.wear;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.Wearable;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** The end of monitoring, from the phone: stop, forget the settings, and delete every chunk with its key. Blocking. */
final class Wipe {
    private Wipe() {}

    static void run(Context ctx) {
        Context app = ctx.getApplicationContext();
        WatchPrefs.get(app).clear();   // first, so a chunk the recorder is about to store is dropped
        app.stopService(new Intent(app, RecorderService.class));
        ChunkQueue.clear(app);
        try {
            Tasks.await(Wearable.getDataClient(app).deleteDataItems(Sender.chunks(), DataClient.FILTER_PREFIX), 30, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            Log.w(MainActivity.TAG, "chunk items not deleted: " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Notes.cancelAll(app);
        Log.i(MainActivity.TAG, "wiped");
    }
}
