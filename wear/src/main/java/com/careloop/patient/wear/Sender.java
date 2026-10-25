package com.careloop.patient.wear;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import com.careloop.patient.core.watch.DataLayer;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.Asset;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataItemBuffer;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Moves queued chunks to the phone as Data Layer items, at most {@link #MAX_IN_FLIGHT} at a time, so the rest stay
 * sealed on the watch rather than in Play services' store. The Data Layer holds an item until the phone is in reach.
 * When the phone has saved a chunk it deletes the item: that is the receipt, and the chunk's file goes. Blocking:
 * call it off the main thread.
 */
final class Sender {
    static final int MAX_IN_FLIGHT = 6;
    private static final long WAIT_SECONDS = 30;

    private Sender() {}

    static synchronized void pump(Context ctx) {
        Context app = ctx.getApplicationContext();
        DataClient dc = Wearable.getDataClient(app);
        WatchPrefs prefs = WatchPrefs.get(app);
        Set<String> inFlight = prefs.inFlight();
        int sent = 0, taken = 0;
        try {
            Set<String> present = new HashSet<>();
            DataItemBuffer items = Tasks.await(dc.getDataItems(chunks(), DataClient.FILTER_PREFIX), WAIT_SECONDS, TimeUnit.SECONDS);
            try {
                for (DataItem it : items) present.add(it.getUri().getLastPathSegment());
            } finally {
                items.release();
            }
            for (Iterator<String> it = inFlight.iterator(); it.hasNext(); ) {
                String n = it.next();
                if (present.contains(n)) continue;
                ChunkQueue.delete(app, n);   // the phone has it
                it.remove();
                taken++;
            }
            long oldest = System.currentTimeMillis() - ChunkQueue.KEEP.toMillis();
            for (String n : ChunkQueue.names(app)) {
                if (DataLayer.startOf(n) < oldest) {
                    if (inFlight.remove(n)) Tasks.await(dc.deleteDataItems(chunk(n)), WAIT_SECONDS, TimeUnit.SECONDS);
                    ChunkQueue.delete(app, n);
                    continue;
                }
                if (inFlight.contains(n) || inFlight.size() >= MAX_IN_FLIGHT) continue;
                byte[] b = ChunkQueue.read(app, n);
                if (b == null) {
                    ChunkQueue.delete(app, n);
                    continue;
                }
                PutDataMapRequest r = PutDataMapRequest.create(DataLayer.CHUNK_PREFIX + n);
                r.getDataMap().putAsset(DataLayer.KEY_CHUNK, Asset.createFromBytes(b));
                Tasks.await(dc.putDataItem(r.asPutDataRequest().setUrgent()), WAIT_SECONDS, TimeUnit.SECONDS);
                inFlight.add(n);
                sent++;
            }
        } catch (ExecutionException | TimeoutException e) {
            Log.w(MainActivity.TAG, "send paused: " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            prefs.setInFlight(inFlight);
        }
        if (sent + taken > 0) Log.i(MainActivity.TAG, "chunks sent " + sent + ", taken by the phone " + taken);
    }

    /** Every chunk item, from any node. */
    static Uri chunks() {
        return new Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(DataLayer.CHUNK_PREFIX).build();
    }

    private static Uri chunk(String name) {
        return new Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(DataLayer.CHUNK_PREFIX + name).build();
    }
}
