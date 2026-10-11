package com.careloop.patient.data;

import com.careloop.patient.crypto.VaultCipher;
import com.careloop.patient.crypto.VaultException;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

/** Health values and names are stored as JSON encrypted with the vault key. Columns used for queries stay plain. */
final class Sealed {
    private Sealed() {}

    static byte[] seal(JSONObject o) {
        return VaultCipher.encrypt(o.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Null when the blob cannot be read (for example after the key was destroyed). */
    static JSONObject open(byte[] blob) {
        try {
            return new JSONObject(new String(VaultCipher.decrypt(blob), StandardCharsets.UTF_8));
        } catch (VaultException | JSONException e) {
            return null;
        }
    }
}
