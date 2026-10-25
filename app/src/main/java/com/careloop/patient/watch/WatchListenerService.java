package com.careloop.patient.watch;

import android.net.Uri;
import android.util.Log;

import com.careloop.patient.Config;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.Asset;
import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.Wearable;
import com.google.android.gms.wearable.WearableListenerService;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Chunks from the watch. Google Play services starts this service when a chunk data item arrives (only from the
 * paired watch's CareLoop, which has the same package and signature). Each chunk is saved, then its data item is
 * deleted: that tells the watch the phone has it, so the watch deletes its own copy. A chunk that cannot be saved
 * keeps its data item, and the watch sends it again.
 */
public final class WatchListenerService extends WearableListenerService {
    private static final long WAIT_SECONDS = 30;
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    @Override
    public void onDataChanged(DataEventBuffer events) {
        DataClient client = Wearable.getDataClient(this);
        for (DataEvent e : events) {
            if (e.getType() != DataEvent.TYPE_CHANGED) continue;
            Uri uri = e.getDataItem().getUri();
            String path = uri.getPath();
            if (path == null || !path.startsWith(WatchLink.CHUNK_PREFIX)) continue;
            Asset asset = DataMapItem.fromDataItem(e.getDataItem()).getDataMap().getAsset(WatchLink.KEY_CHUNK);
            if (asset == null) continue;
            try {
                WatchChunks.save(this, read(client, asset));
                Tasks.await(client.deleteDataItems(uri), WAIT_SECONDS, TimeUnit.SECONDS);
            } catch (IOException | ExecutionException | TimeoutException | InterruptedException | RuntimeException x) {
                Log.w(Config.TAG, "watch chunk not saved: " + x.getClass().getSimpleName());
            }
        }
    }

    private static byte[] read(DataClient client, Asset asset)
            throws IOException, ExecutionException, TimeoutException, InterruptedException {
        try (InputStream in = Tasks.await(client.getFdForAsset(asset), WAIT_SECONDS, TimeUnit.SECONDS).getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("chunk too large");
            }
            return out.toByteArray();
        }
    }
}
