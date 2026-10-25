package com.careloop.patient.wear;

import com.careloop.patient.core.watch.DataLayer;
import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.WearableListenerService;

/**
 * What the phone says, over the Data Layer: the config item (record or not, how, or wipe everything at the end),
 * and the deletion of chunk items, which is its receipt for each chunk. Google Play services starts this only for
 * the phone's CareLoop, which has the same package and signature. Runs on a background thread.
 */
public final class PhoneListenerService extends WearableListenerService {
    @Override
    public void onDataChanged(DataEventBuffer events) {
        boolean receipts = false;
        for (DataEvent e : events) {
            String path = e.getDataItem().getUri().getPath();
            if (path == null) continue;
            if (path.equals(DataLayer.CONFIG_PATH) && e.getType() == DataEvent.TYPE_CHANGED) {
                DataMap m = DataMapItem.fromDataItem(e.getDataItem()).getDataMap();
                if (m.getBoolean(DataLayer.KEY_WIPE, false)) {
                    Wipe.run(this);
                } else {
                    WatchPrefs.get(this).setFromPhone(m.getBoolean(DataLayer.KEY_ENABLED, false), m.getString(DataLayer.KEY_CONFIG));
                    RecorderService.poke(this);
                }
            } else if (path.startsWith(DataLayer.CHUNK_PREFIX) && e.getType() == DataEvent.TYPE_DELETED) {
                receipts = true;
            }
        }
        if (receipts) Sender.pump(this);
    }
}
