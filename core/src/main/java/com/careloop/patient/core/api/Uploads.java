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
     * Null when none of these items goes to the server. The Backend stores a dose only as taken, so a skipped or
     * missed dose stays on the phone (its history) and is not sent: sending it would record it as taken.
     */
    public static JSONObject body(String type, JSONArray items) throws JSONException {
        switch (type) {
            case Outbox.RESPONSE:
                if (items.length() != 1) throw new IllegalArgumentException("one response per call");
                return items.getJSONObject(0);
            case Outbox.DOSE: {
                JSONArray taken = new JSONArray();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject it = items.getJSONObject(i);
                    if (Dose.TAKEN.equals(Js.str(it, "status"))) taken.put(it);
                }
                return taken.length() == 0 ? null : new JSONObject().put(Outbox.bodyKey(type), taken);
            }
            default:
                return new JSONObject().put(Outbox.bodyKey(type), items);
        }
    }
}
