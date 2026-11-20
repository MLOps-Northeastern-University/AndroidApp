package com.careloop.patient.core.api;

import com.careloop.patient.core.dose.Dose;
import com.careloop.patient.core.json.Js;
import com.careloop.patient.core.sync.Outbox;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The body of one upload call (endpoints 5, 6, 7, and 17) from the outbox items, in the shape the Backend takes.
 * The items are stored in that shape already; only the wrapping and what is left out differ by type.
 */
public final class Uploads {
    private Uploads() {}

    /**
     * Null when none of these items goes to the server. Taken, skipped and undone doses are sent (the Backend keeps
     * one per client_id, the latest); a missed dose is only the absence of one, so it stays on the phone's history.
     */
    public static JSONObject body(String type, JSONArray items) throws JSONException {
        switch (type) {
            case Outbox.RESPONSE:
                if (items.length() != 1) throw new IllegalArgumentException("one response per call");
                return items.getJSONObject(0);
            case Outbox.DOSE: {
                JSONArray sent = new JSONArray();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject it = items.getJSONObject(i);
                    if (!Dose.MISSED.equals(Js.str(it, "status"))) sent.put(it);
                }
                return sent.length() == 0 ? null : new JSONObject().put(Outbox.bodyKey(type), sent);
            }
            default:
                return new JSONObject().put(Outbox.bodyKey(type), items);
        }
    }
}
