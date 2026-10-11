package com.careloop.patient.core.plan;

import com.careloop.patient.core.json.Js;

import org.json.JSONObject;

/** Which condition pack, and which version, applies to the patient. */
public final class ConditionRef {
    public final String packId;
    public final int packVersion;

    public ConditionRef(String packId, int packVersion) {
        this.packId = packId;
        this.packVersion = packVersion;
    }

    public static ConditionRef parse(JSONObject o) {
        return new ConditionRef(Js.str(o, "pack_id"), Js.integer(o, "pack_version", 1));
    }
}
